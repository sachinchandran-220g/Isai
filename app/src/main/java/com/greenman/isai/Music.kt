package com.greenman.isai

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import java.util.concurrent.Executors

/** One audio file on the phone. */
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val folder: String,
    val dateAdded: Long
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val color: Int get() = Palette.forKey(if (album.isNotBlank()) album else title)
    val meta: String get() = "$artist • ${formatTime(durationMs)}"
}

/** A named group of songs: a folder, artist, album or smart list. */
data class SongGroup(val name: String, val songs: List<Song>, val color: Int)

object Palette {
    val colors = intArrayOf(
        0xFFE11D48.toInt(), 0xFF5B3FD6.toInt(), 0xFF0E7490.toInt(), 0xFF15803D.toInt(),
        0xFFB45309.toInt(), 0xFF7C2D92.toInt(), 0xFF9A3412.toInt(), 0xFF1E40AF.toInt(),
        0xFF166534.toInt(), 0xFFBE185D.toInt()
    )

    fun forKey(key: String): Int = colors[(key.hashCode() and 0x7fffffff) % colors.size]
}

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

/** Reads every audio file Android knows about (Music, Downloads, WhatsApp audio, recordings...). */
object MusicLibrary {
    @Volatile var songs: List<Song> = emptyList()
        private set

    fun load(context: Context): List<Song> {
        val list = ArrayList<Song>()
        val projection = arrayOf("_id", "title", "artist", "album", "duration", "relative_path", "date_added")
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "duration >= ?",
                arrayOf("5000"),
                "title COLLATE NOCASE ASC"
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow("_id")
                val iTitle = c.getColumnIndexOrThrow("title")
                val iArtist = c.getColumnIndexOrThrow("artist")
                val iAlbum = c.getColumnIndexOrThrow("album")
                val iDur = c.getColumnIndexOrThrow("duration")
                val iPath = c.getColumnIndexOrThrow("relative_path")
                val iAdded = c.getColumnIndexOrThrow("date_added")
                while (c.moveToNext()) {
                    val rawArtist = c.getString(iArtist) ?: ""
                    val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "Unknown artist" else rawArtist
                    val path = (c.getString(iPath) ?: "").trimEnd('/')
                    val folder = path.substringAfterLast('/').ifBlank { "Music" }
                    list.add(
                        Song(
                            id = c.getLong(iId),
                            title = c.getString(iTitle) ?: "Unknown",
                            artist = artist,
                            album = c.getString(iAlbum) ?: "",
                            durationMs = c.getLong(iDur),
                            folder = folder,
                            dateAdded = c.getLong(iAdded)
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        songs = list
        return list
    }

    fun recentlyAdded(): List<Song> = songs.sortedByDescending { it.dateAdded }.take(50)

    fun mostPlayed(context: Context): List<Song> {
        val p = context.getSharedPreferences("stats", Context.MODE_PRIVATE)
        return songs.map { it to p.getInt("p_${it.id}", 0) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(50)
            .map { it.first }
    }

    fun liked(context: Context): List<Song> {
        val ids = Liked.ids(context)
        return songs.filter { ids.contains(it.id) }
    }

    fun folders(): List<SongGroup> = group { it.folder }
    fun artists(): List<SongGroup> = group { it.artist }
    fun albums(): List<SongGroup> = group { it.album.ifBlank { "Unknown album" } }

    private fun group(key: (Song) -> String): List<SongGroup> =
        songs.groupBy(key)
            .map { (name, list) -> SongGroup(name, list, Palette.forKey(name)) }
            .sortedByDescending { it.songs.size }

    fun recordPlay(context: Context, song: Song) {
        val p = context.getSharedPreferences("stats", Context.MODE_PRIVATE)
        p.edit().putInt("p_${song.id}", p.getInt("p_${song.id}", 0) + 1).apply()
    }
}

object Liked {
    fun ids(context: Context): Set<Long> =
        (context.getSharedPreferences("liked", Context.MODE_PRIVATE).getStringSet("ids", emptySet()) ?: emptySet())
            .mapNotNull { it.toLongOrNull() }.toSet()

    fun isLiked(context: Context, song: Song): Boolean = ids(context).contains(song.id)

    fun toggle(context: Context, song: Song): Boolean {
        val p = context.getSharedPreferences("liked", Context.MODE_PRIVATE)
        val set = HashSet(p.getStringSet("ids", emptySet()) ?: emptySet())
        val key = song.id.toString()
        val nowLiked = if (set.contains(key)) {
            set.remove(key); false
        } else {
            set.add(key); true
        }
        p.edit().putStringSet("ids", set).apply()
        return nowLiked
    }
}

/** Loads embedded album art in the background, with a small memory cache. */
object ArtLoader {
    private val cache = LruCache<String, Bitmap>(80)
    private val missing = HashSet<String>()
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun loadSync(context: Context, song: Song, sizePx: Int): Bitmap? {
        val key = "${song.id}_$sizePx"
        cache.get(key)?.let { return it }
        synchronized(missing) { if (missing.contains(key)) return null }
        return try {
            val bmp = context.contentResolver.loadThumbnail(song.uri, Size(sizePx, sizePx), null)
            cache.put(key, bmp)
            bmp
        } catch (_: Exception) {
            synchronized(missing) { missing.add(key) }
            null
        }
    }

    fun into(view: ImageView, song: Song, sizePx: Int) {
        view.tag = song.id
        val key = "${song.id}_$sizePx"
        val cached = cache.get(key)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        view.setImageDrawable(ArtTile(song.color))
        val appContext = view.context.applicationContext
        pool.execute {
            val bmp = loadSync(appContext, song, sizePx)
            if (bmp != null) {
                main.post { if (view.tag == song.id) view.setImageBitmap(bmp) }
            }
        }
    }

    fun async(context: Context, song: Song, sizePx: Int, done: (Bitmap?) -> Unit) {
        val appContext = context.applicationContext
        pool.execute {
            val bmp = loadSync(appContext, song, sizePx)
            main.post { done(bmp) }
        }
    }
}
