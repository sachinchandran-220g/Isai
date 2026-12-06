package com.greenman.isai

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.PowerManager

/** The music engine: queue, playback, shuffle/repeat and lock-screen media session. */
object Player {
    interface Listener {
        fun onPlayerChanged()
    }

    private val listeners = LinkedHashSet<Listener>()
    private lateinit var app: Context
    private var mp: MediaPlayer? = null
    private var prepared = false
    private var focusRequest: AudioFocusRequest? = null

    var session: MediaSession? = null
        private set
    var queue: List<Song> = emptyList()
        private set
    var index = -1
        private set
    var source = ""
        private set
    var shuffle = false
        private set
    /** 0 = off, 1 = repeat all, 2 = repeat one */
    var repeatMode = 0
        private set
    var currentArt: Bitmap? = null
        private set

    val current: Song? get() = queue.getOrNull(index)
    val isPlaying: Boolean get() = prepared && (mp?.isPlaying == true)

    private val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val s = MediaSession(app, "Isai")
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = resume()
            override fun onPause() = pause()
            override fun onSkipToNext() = next()
            override fun onSkipToPrevious() = previous()
            override fun onSeekTo(pos: Long) = seekTo(pos.toInt())
            override fun onStop() = pause()
        })
        s.isActive = true
        session = s
    }

    fun addListener(l: Listener) {
        listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    fun position(): Int = if (prepared) (mp?.currentPosition ?: 0) else 0
    fun duration(): Int = if (prepared) (mp?.duration ?: 0) else (current?.durationMs?.toInt() ?: 0)

    // ---- Starting playback ----

    fun playList(list: List<Song>, start: Int, from: String) {
        if (list.isEmpty()) return
        source = from
        if (shuffle) {
            val first = list[start.coerceIn(0, list.size - 1)]
            queue = listOf(first) + list.filter { it.id != first.id }.shuffled()
            index = 0
        } else {
            queue = list
            index = start.coerceIn(0, list.size - 1)
        }
        startCurrent()
    }

    fun shufflePlay(list: List<Song>, from: String) {
        if (list.isEmpty()) return
        shuffle = true
        source = from
        queue = list.shuffled()
        index = 0
        startCurrent()
    }

    private fun startCurrent() {
        val song = current ?: return
        mp?.release()
        mp = null
        prepared = false
        currentArt = null

        val p = MediaPlayer()
        p.setAudioAttributes(attrs)
        p.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
        try {
            p.setDataSource(app, song.uri)
        } catch (e: Exception) {
            p.release()
            changed()
            return
        }
        p.setOnPreparedListener {
            prepared = true
            if (requestFocus()) it.start()
            MusicLibrary.recordPlay(app, song)
            changed()
        }
        p.setOnCompletionListener { onComplete() }
        p.setOnErrorListener { _, _, _ ->
            prepared = false
            if (queue.size > 1) next() else changed()
            true
        }
        mp = p
        p.prepareAsync()

        ArtLoader.async(app, song, 512) { bmp ->
            if (current?.id == song.id) {
                currentArt = bmp
                changed()
            }
        }
        PlayerService.ensureRunning(app)
        changed()
    }

    private fun onComplete() {
        when {
            repeatMode == 2 -> {
                mp?.seekTo(0)
                mp?.start()
            }
            index < queue.size - 1 -> {
                index++
                startCurrent()
            }
            repeatMode == 1 -> {
                index = 0
                startCurrent()
            }
            else -> {
                mp?.seekTo(0)
                changed()
            }
        }
    }

    // ---- Controls ----

    fun toggle() {
        if (isPlaying) pause() else resume()
    }

    fun pause() {
        if (prepared && mp?.isPlaying == true) mp?.pause()
        changed()
    }

    fun resume() {
        if (current == null) return
        if (!prepared) {
            startCurrent()
            return
        }
        if (requestFocus()) mp?.start()
        PlayerService.ensureRunning(app)
        changed()
    }

    fun next() {
        if (queue.isEmpty()) return
        index = if (index < queue.size - 1) index + 1 else 0
        startCurrent()
    }

    fun previous() {
        if (queue.isEmpty()) return
        if (position() > 3000) {
            seekTo(0)
            return
        }
        index = if (index > 0) index - 1 else queue.size - 1
        startCurrent()
    }

    fun seekTo(ms: Int) {
        if (prepared) mp?.seekTo(ms)
        changed()
    }

    fun toggleShuffle() {
        shuffle = !shuffle
        val cur = current
        if (shuffle && cur != null) {
            queue = listOf(cur) + queue.filter { it.id != cur.id }.shuffled()
            index = 0
        }
        changed()
    }

    fun cycleRepeat() {
        repeatMode = (repeatMode + 1) % 3
        changed()
    }

    fun stop() {
        mp?.release()
        mp = null
        prepared = false
        changed()
    }

    // ---- Audio focus (pause for calls, other apps) ----

    private fun requestFocus(): Boolean {
        val am = app.getSystemService(AudioManager::class.java) ?: return true
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause()
            }
            .build()
            .also { focusRequest = it }
        return am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    // ---- Media session (lock screen, Bluetooth, headphones) ----

    private fun updateSession() {
        val s = session ?: return
        val song = current
        if (song != null) {
            val meta = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, song.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, song.durationMs)
            currentArt?.let { meta.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
            s.setMetadata(meta.build())
        }
        val state = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        s.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_SEEK_TO
                )
                .setState(state, position().toLong(), 1f)
                .build()
        )
    }

    private fun changed() {
        updateSession()
        listeners.toList().forEach { it.onPlayerChanged() }
    }
}
