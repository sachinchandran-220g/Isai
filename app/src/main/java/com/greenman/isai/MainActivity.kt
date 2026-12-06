package com.greenman.isai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.util.Calendar
import kotlin.math.roundToInt

class MainActivity : Activity(), Player.Listener {

    companion object {
        const val EXTRA_OPEN_PLAYER = "open_player"
        private const val REQ_PERMS = 10
        private const val TAB_HOME = 0
        private const val TAB_SEARCH = 1
        private const val TAB_LIBRARY = 2

        val BG = Color.parseColor("#121212")
        val CARD = Color.parseColor("#2A2A2A")
        val ACCENT = Color.parseColor("#3DDC97")
        val ON_ACCENT = Color.parseColor("#0B2A1D")
        val SUB = Color.parseColor("#B3B3B3")
        val NAV = Color.parseColor("#0E0E0E")
        val MINI = Color.parseColor("#2C4A3B")
        val WHITE = Color.WHITE
    }

    private lateinit var content: FrameLayout
    private lateinit var miniPlayer: LinearLayout
    private lateinit var miniArt: ImageView
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var miniPlay: ImageView
    private lateinit var miniProgressTrack: FrameLayout
    private lateinit var miniProgress: View
    private val navItems = ArrayList<Pair<ImageView, TextView>>()

    // Now playing screen
    private lateinit var np: LinearLayout
    private lateinit var npSource: TextView
    private lateinit var npArt: ImageView
    private lateinit var npTitle: TextView
    private lateinit var npArtist: TextView
    private lateinit var npHeart: ImageView
    private lateinit var npSeek: SeekBar
    private lateinit var npPos: TextView
    private lateinit var npDur: TextView
    private lateinit var npShuffle: ImageView
    private lateinit var npRepeat: ImageView
    private lateinit var npPlay: ImageView
    private var seeking = false
    private var shownSongId = -1L

    private var tab = TAB_HOME
    private var libraryMode = 0
    private var inGroup = false
    private val adapters = ArrayList<BaseAdapter>()
    private val ui = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            tickProgress()
            ui.postDelayed(this, 500)
        }
    }

    // ---------------- Lifecycle ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Player.init(this)
        buildShell()
        if (hasAudioPermission()) loadLibrary() else requestPerms()
        showTab(TAB_HOME)
        refreshPlayerUi()
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true) openPlayer()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) openPlayer()
    }

    override fun onStart() {
        super.onStart()
        Player.addListener(this)
        refreshPlayerUi()
        ui.post(ticker)
    }

    override fun onStop() {
        Player.removeListener(this)
        ui.removeCallbacks(ticker)
        super.onStop()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            np.visibility == View.VISIBLE -> closePlayer()
            inGroup -> showTab(tab)
            tab != TAB_HOME -> showTab(TAB_HOME)
            else -> super.onBackPressed()
        }
    }

    override fun onPlayerChanged() {
        refreshPlayerUi()
    }

    // ---------------- Permissions & data ----------------

    private fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasAudioPermission(): Boolean =
        checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED

    private fun requestPerms() {
        val perms = mutableListOf(audioPermission())
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), REQ_PERMS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMS && hasAudioPermission()) loadLibrary()
    }

    private fun loadLibrary() {
        Thread {
            MusicLibrary.load(applicationContext)
            runOnUiThread { if (!inGroup) showTab(tab) }
        }.start()
    }

    // ---------------- Small UI helpers ----------------

    private fun dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).roundToInt()

    private fun text(s: String, sp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = s
            textSize = sp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun oneLine(tv: TextView): TextView {
        tv.setSingleLine(true)
        tv.ellipsize = TextUtils.TruncateAt.END
        return tv
    }

    private fun rounded(color: Int, radiusDp: Number): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun vcol(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun hrow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h, weight)

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun iconButton(g: Glyph, sizeDp: Int, color: Int, desc: String, padDp: Int = 10, filled: Boolean = false, onClick: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageDrawable(IconDrawable(g, color, filled))
            setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
            layoutParams = lp(dp(sizeDp), dp(sizeDp))
            contentDescription = desc
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun pill(label: String, selected: Boolean, onClick: () -> Unit): TextView =
        text(label, 13f, if (selected) ON_ACCENT else WHITE, selected).apply {
            background = rounded(if (selected) ACCENT else CARD, 17)
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = lp(WRAP, dp(34)).apply { rightMargin = dp(8) }
            setOnClickListener { onClick() }
        }

    private fun shuffleButton(list: List<Song>, from: String): TextView =
        text("Shuffle play", 14f, ON_ACCENT, true).apply {
            background = rounded(ACCENT, 22)
            gravity = Gravity.CENTER
            setPadding(dp(20), 0, dp(20), 0)
            layoutParams = lp(WRAP, dp(44))
            setOnClickListener { if (list.isNotEmpty()) Player.shufflePlay(list, from) }
        }

    private fun artView(sizeDp: Int, radiusDp: Int): ImageView = ImageView(this).apply {
        layoutParams = lp(dp(sizeDp), dp(sizeDp))
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = rounded(CARD, radiusDp)
        clipToOutline = true
    }

    // ---------------- Shell: content, mini player, bottom nav, player ----------------

    private fun buildShell() {
        val root = FrameLayout(this)
        root.setBackgroundColor(BG)

        val main = vcol()
        content = FrameLayout(this)
        main.addView(content, lp(MATCH, 0, 1f))

        // mini player
        miniPlayer = hrow().apply {
            background = rounded(MINI, 8)
            setPadding(dp(8), 0, dp(4), 0)
            visibility = View.GONE
            setOnClickListener { openPlayer() }
        }
        miniArt = artView(42, 4)
        miniPlayer.addView(miniArt)
        val miniText = vcol().apply { setPadding(dp(10), 0, dp(8), 0) }
        miniTitle = oneLine(text("", 13f, WHITE, true))
        miniArtist = oneLine(text("", 12f, Color.parseColor("#C9D8D0")))
        miniText.addView(miniTitle)
        miniText.addView(miniArtist)
        miniPlayer.addView(miniText, lp(0, WRAP, 1f))
        miniPlay = iconButton(Glyph.PLAY, 48, WHITE, "Play or pause", 12) { Player.toggle() }
        miniPlayer.addView(miniPlay)
        main.addView(miniPlayer, lp(MATCH, dp(60)).apply { leftMargin = dp(8); rightMargin = dp(8) })

        miniProgressTrack = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#4A5F54")); visibility = View.GONE }
        miniProgress = View(this).apply { setBackgroundColor(WHITE) }
        miniProgressTrack.addView(miniProgress, FrameLayout.LayoutParams(0, MATCH))
        main.addView(miniProgressTrack, lp(MATCH, dp(2)).apply { leftMargin = dp(16); rightMargin = dp(16) })

        // bottom navigation
        val nav = hrow().apply { setBackgroundColor(NAV) }
        listOf(Triple(Glyph.HOME, "Home", TAB_HOME), Triple(Glyph.SEARCH, "Search", TAB_SEARCH), Triple(Glyph.LIBRARY, "Your library", TAB_LIBRARY))
            .forEach { (g, label, t) ->
                val item = vcol().apply {
                    gravity = Gravity.CENTER
                    setOnClickListener { showTab(t) }
                }
                val icon = ImageView(this).apply { setImageDrawable(IconDrawable(g, SUB)) }
                val tv = text(label, 11f, SUB)
                item.addView(icon, lp(dp(24), dp(24)))
                item.addView(tv, lp(WRAP, WRAP).apply { topMargin = dp(4) })
                nav.addView(item, lp(0, MATCH, 1f))
                navItems.add(icon to tv)
            }
        main.addView(nav, lp(MATCH, dp(68)).apply { topMargin = dp(6) })

        root.addView(main, FrameLayout.LayoutParams(MATCH, MATCH))
        np = buildNowPlaying()
        root.addView(np, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)
    }

    private fun showTab(t: Int) {
        tab = t
        inGroup = false
        adapters.clear()
        val glyphs = listOf(Glyph.HOME, Glyph.SEARCH, Glyph.LIBRARY)
        navItems.forEachIndexed { i, (icon, tv) ->
            val sel = i == t
            icon.setImageDrawable(IconDrawable(glyphs[i], if (sel) WHITE else SUB, sel && i == 0))
            tv.setTextColor(if (sel) WHITE else SUB)
            tv.typeface = if (sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val page = when (t) {
            TAB_SEARCH -> buildSearch()
            TAB_LIBRARY -> buildLibrary()
            else -> buildHome()
        }
        content.removeAllViews()
        content.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ---------------- Home ----------------

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            h < 12 -> "Good morning"
            h < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    private fun emptyState(col: LinearLayout) {
        val msg = if (hasAudioPermission()) "No songs found on this phone yet. Add audio files and reopen the app."
        else "Allow access to the audio files on your phone to get started."
        col.addView(text(msg, 15f, SUB).apply { setPadding(0, dp(16), 0, dp(16)) })
        if (!hasAudioPermission()) col.addView(pill("Allow access", true) { requestPerms() })
    }

    private fun buildHome(): View {
        val scroll = ScrollView(this)
        val col = vcol().apply { setPadding(dp(16), dp(20), dp(16), dp(24)) }
        scroll.addView(col)

        val header = hrow()
        header.addView(text("I", 15f, ON_ACCENT, true).apply {
            gravity = Gravity.CENTER
            background = rounded(ACCENT, 17)
        }, lp(dp(34), dp(34)))
        header.addView(text(greeting(), 22f, WHITE, true).apply { setPadding(dp(12), 0, 0, 0) })
        col.addView(header)

        val songs = MusicLibrary.songs
        if (songs.isEmpty()) {
            emptyState(col)
            return scroll
        }

        // quick tiles
        val tiles = ArrayList<SongGroup>()
        tiles.add(SongGroup("Liked songs", MusicLibrary.liked(this), Palette.colors[1]))
        tiles.add(SongGroup("Recently added", MusicLibrary.recentlyAdded(), Palette.colors[2]))
        val most = MusicLibrary.mostPlayed(this)
        if (most.isNotEmpty()) tiles.add(SongGroup("Most played", most, Palette.colors[5]))
        for (f in MusicLibrary.folders()) {
            if (tiles.size >= 6) break
            tiles.add(f)
        }
        var row: LinearLayout? = null
        tiles.forEachIndexed { i, g ->
            if (i % 2 == 0) {
                row = hrow()
                col.addView(row, lp(MATCH, dp(56)).apply { topMargin = dp(if (i == 0) 20 else 8) })
            }
            val tile = hrow().apply {
                background = rounded(CARD, 6)
                clipToOutline = true
                setOnClickListener { openGroup(g) }
            }
            tile.addView(ImageView(this).apply { setImageDrawable(ArtTile(g.color)) }, lp(dp(56), dp(56)))
            tile.addView(text(g.name, 13f, WHITE, true).apply {
                setPadding(dp(10), 0, dp(8), 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, lp(0, WRAP, 1f))
            row?.addView(tile, lp(0, MATCH, 1f).apply { if (i % 2 == 0) rightMargin = dp(8) })
        }
        if (tiles.size % 2 == 1) row?.addView(View(this), lp(0, MATCH, 1f))

        // mixes
        col.addView(text("Made from your songs", 20f, WHITE, true), lp(WRAP, WRAP).apply { topMargin = dp(28); bottomMargin = dp(12) })
        val mixes = ArrayList<Triple<String, String, List<Song>>>()
        mixes.add(Triple("Shuffle all", "All ${songs.size} songs, mixed up", songs))
        MusicLibrary.artists().filter { it.name != "Unknown artist" && it.songs.size >= 2 }.take(4).forEach {
            mixes.add(Triple("${it.name} mix", "${it.songs.size} songs", it.songs))
        }
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val strip = hrow().apply { gravity = Gravity.TOP }
        hs.addView(strip)
        mixes.forEachIndexed { i, (name, desc, list) ->
            val card = vcol().apply { setOnClickListener { Player.shufflePlay(list, name) } }
            val cover = FrameLayout(this).apply { background = rounded(Palette.colors[(i * 3 + 6) % Palette.colors.size], 6) }
            cover.addView(text(name, 17f, WHITE, true).apply { maxLines = 3; setPadding(dp(10), 0, dp(10), dp(10)) },
                FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
            card.addView(cover, lp(dp(140), dp(140)))
            card.addView(text(desc, 12f, SUB).apply { maxLines = 2 }, lp(dp(140), WRAP).apply { topMargin = dp(8) })
            strip.addView(card, lp(WRAP, WRAP).apply { rightMargin = dp(14) })
        }
        col.addView(hs)
        return scroll
    }

    // ---------------- Search ----------------

    private fun buildSearch(): View {
        val col = vcol().apply { setPadding(dp(16), dp(20), dp(16), 0) }
        col.addView(text("Search", 22f, WHITE, true))
        val box = EditText(this).apply {
            hint = "Songs, artists or albums"
            setHintTextColor(SUB)
            setTextColor(WHITE)
            textSize = 15f
            setSingleLine(true)
            background = rounded(CARD, 8)
            setPadding(dp(14), 0, dp(14), 0)
        }
        col.addView(box, lp(MATCH, dp(48)).apply { topMargin = dp(16); bottomMargin = dp(8) })
        val results = ArrayList<Song>()
        val adapter = SongAdapter(results, "Search")
        val list = songList(adapter)
        col.addView(list, lp(MATCH, 0, 1f))
        box.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                results.clear()
                if (q.isNotEmpty()) {
                    results.addAll(MusicLibrary.songs.filter {
                        it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) ||
                            it.album.lowercase().contains(q) || it.folder.lowercase().contains(q)
                    }.take(200))
                }
                adapter.notifyDataSetChanged()
            }
        })
        return col
    }

    // ---------------- Library ----------------

    private fun buildLibrary(): View {
        val col = vcol().apply { setPadding(dp(16), dp(20), dp(16), 0) }
        col.addView(text("Your library", 22f, WHITE, true))
        if (MusicLibrary.songs.isEmpty()) {
            emptyState(col)
            return col
        }
        val modes = listOf("Songs", "Liked", "Artists", "Albums", "Folders")
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chips = hrow()
        modes.forEachIndexed { i, m -> chips.addView(pill(m, i == libraryMode) { libraryMode = i; showTab(TAB_LIBRARY) }) }
        hs.addView(chips)
        col.addView(hs, lp(MATCH, WRAP).apply { topMargin = dp(16); bottomMargin = dp(12) })

        when (libraryMode) {
            0, 1 -> {
                val songs = if (libraryMode == 0) MusicLibrary.songs else MusicLibrary.liked(this)
                val name = if (libraryMode == 0) "Your library" else "Liked songs"
                val head = hrow()
                val count = if (libraryMode == 0) "${songs.size} songs on this phone" else "${songs.size} liked songs"
                head.addView(text(count, 13f, SUB), lp(0, WRAP, 1f))
                head.addView(shuffleButton(songs, name))
                col.addView(head, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
                if (libraryMode == 1 && songs.isEmpty()) {
                    col.addView(text("Tap the heart next to any song to add it here.", 14f, SUB).apply { setPadding(0, dp(12), 0, 0) })
                } else {
                    col.addView(songList(SongAdapter(songs, name)), lp(MATCH, 0, 1f))
                }
            }
            else -> {
                val groups = when (libraryMode) {
                    2 -> MusicLibrary.artists()
                    3 -> MusicLibrary.albums()
                    else -> MusicLibrary.folders()
                }
                val adapter = GroupAdapter(groups)
                adapters.add(adapter)
                val lv = ListView(this).apply {
                    divider = null
                    this.adapter = adapter
                    setOnItemClickListener { _, _, pos, _ -> openGroup(groups[pos]) }
                }
                col.addView(lv, lp(MATCH, 0, 1f))
            }
        }
        return col
    }

    private fun openGroup(g: SongGroup) {
        inGroup = true
        adapters.clear()
        val col = vcol().apply { setPadding(dp(8), dp(12), dp(16), 0) }
        val top = hrow()
        top.addView(iconButton(Glyph.BACK, 44, WHITE, "Back") { showTab(tab) })
        top.addView(oneLine(text(g.name, 22f, WHITE, true)), lp(0, WRAP, 1f))
        col.addView(top)
        val head = hrow().apply { setPadding(dp(8), dp(8), 0, dp(8)) }
        head.addView(text("${g.songs.size} songs", 13f, SUB), lp(0, WRAP, 1f))
        head.addView(shuffleButton(g.songs, g.name))
        col.addView(head)
        if (g.songs.isEmpty()) {
            col.addView(text("Nothing here yet.", 14f, SUB).apply { setPadding(dp(8), dp(12), 0, 0) })
        } else {
            col.addView(songList(SongAdapter(g.songs, g.name)).apply { setPadding(dp(8), 0, 0, 0) }, lp(MATCH, 0, 1f))
        }
        content.removeAllViews()
        content.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun songList(adapter: SongAdapter): ListView {
        adapters.add(adapter)
        return ListView(this).apply {
            divider = null
            this.adapter = adapter
        }
    }

    // ---------------- List adapters ----------------

    private class SongHolder(val art: ImageView, val title: TextView, val meta: TextView, val heart: ImageView) {
        var position = 0
    }

    private inner class SongAdapter(private val songs: List<Song>, private val from: String) : BaseAdapter() {
        override fun getCount(): Int = songs.size
        override fun getItem(position: Int): Any = songs[position]
        override fun getItemId(position: Int): Long = songs[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row: LinearLayout
            val h: SongHolder
            if (convertView == null) {
                row = hrow().apply { layoutParams = ViewGroup.LayoutParams(MATCH, dp(64)) }
                val art = artView(48, 4)
                val texts = vcol().apply { setPadding(dp(12), 0, dp(8), 0) }
                val title = oneLine(text("", 15f, WHITE))
                val meta = oneLine(text("", 13f, SUB))
                texts.addView(title)
                texts.addView(meta)
                val heart = ImageView(this@MainActivity).apply {
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    contentDescription = "Like"
                }
                row.addView(art)
                row.addView(texts, lp(0, WRAP, 1f))
                row.addView(heart, lp(dp(44), dp(44)))
                h = SongHolder(art, title, meta, heart)
                row.tag = h
                row.setOnClickListener { Player.playList(songs, h.position, from) }
                heart.setOnClickListener {
                    val s = songs[h.position]
                    Liked.toggle(this@MainActivity, s)
                    notifyDataSetChanged()
                    refreshPlayerUi()
                }
            } else {
                row = convertView as LinearLayout
                h = row.tag as SongHolder
            }
            h.position = position
            val s = songs[position]
            h.title.text = s.title
            h.title.setTextColor(if (Player.current?.id == s.id) ACCENT else WHITE)
            h.meta.text = s.meta
            val liked = Liked.isLiked(this@MainActivity, s)
            h.heart.setImageDrawable(IconDrawable(Glyph.HEART, if (liked) ACCENT else SUB, liked))
            ArtLoader.into(h.art, s, 160)
            return row
        }
    }

    private inner class GroupAdapter(private val groups: List<SongGroup>) : BaseAdapter() {
        override fun getCount(): Int = groups.size
        override fun getItem(position: Int): Any = groups[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val g = groups[position]
            val row = hrow().apply { layoutParams = ViewGroup.LayoutParams(MATCH, dp(68)) }
            val art = artView(52, 4)
            art.setImageDrawable(ArtTile(g.color))
            g.songs.firstOrNull()?.let { ArtLoader.into(art, it, 160) }
            val texts = vcol().apply { setPadding(dp(12), 0, 0, 0) }
            texts.addView(oneLine(text(g.name, 15f, WHITE)))
            texts.addView(text("${g.songs.size} songs", 13f, SUB))
            row.addView(art)
            row.addView(texts, lp(0, WRAP, 1f))
            return row
        }
    }

    // ---------------- Now playing ----------------

    private fun buildNowPlaying(): LinearLayout {
        val v = vcol().apply {
            setPadding(dp(20), dp(12), dp(20), dp(24))
            visibility = View.GONE
            isClickable = true
            setBackgroundColor(Color.parseColor("#5A1426"))
        }
        val top = hrow()
        top.addView(iconButton(Glyph.DOWN, 44, WHITE, "Close player") { closePlayer() })
        val mid = vcol().apply { gravity = Gravity.CENTER_HORIZONTAL }
        mid.addView(text("PLAYING FROM", 11f, Color.parseColor("#E6FFFFFF")).apply { letterSpacing = 0.08f })
        npSource = oneLine(text("", 13f, WHITE, true))
        mid.addView(npSource)
        top.addView(mid, lp(0, WRAP, 1f))
        top.addView(View(this), lp(dp(44), dp(44)))
        v.addView(top)

        val side = resources.displayMetrics.widthPixels - dp(40)
        npArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(CARD, 8)
            clipToOutline = true
        }
        v.addView(npArt, lp(side, side).apply { topMargin = dp(28); gravity = Gravity.CENTER_HORIZONTAL })

        val info = hrow()
        val names = vcol()
        npTitle = oneLine(text("", 24f, WHITE, true))
        npArtist = oneLine(text("", 15f, Color.parseColor("#E6FFFFFF")))
        names.addView(npTitle)
        names.addView(npArtist)
        info.addView(names, lp(0, WRAP, 1f))
        npHeart = iconButton(Glyph.HEART, 48, WHITE, "Like", 11) {
            Player.current?.let { Liked.toggle(this, it) }
            refreshPlayerUi()
            adapters.forEach { it.notifyDataSetChanged() }
        }
        info.addView(npHeart)
        v.addView(info, lp(MATCH, WRAP).apply { topMargin = dp(28) })

        npSeek = SeekBar(this).apply {
            progressTintList = ColorStateList.valueOf(WHITE)
            thumbTintList = ColorStateList.valueOf(WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#80FFFFFF"))
            setPadding(0, dp(8), 0, dp(8))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) npPos.text = formatTime(progress.toLong())
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    seeking = true
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    seeking = false
                    Player.seekTo(seekBar?.progress ?: 0)
                }
            })
        }
        v.addView(npSeek, lp(MATCH, WRAP).apply { topMargin = dp(16) })
        val times = hrow()
        npPos = text("0:00", 12f, Color.parseColor("#E6FFFFFF"))
        npDur = text("0:00", 12f, Color.parseColor("#E6FFFFFF"))
        times.addView(npPos, lp(0, WRAP, 1f))
        times.addView(npDur)
        v.addView(times)

        val controls = hrow().apply { gravity = Gravity.CENTER }
        npShuffle = iconButton(Glyph.SHUFFLE, 48, WHITE, "Shuffle", 12) { Player.toggleShuffle() }
        npPlay = ImageView(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(WHITE) }
            setPadding(dp(20), dp(20), dp(20), dp(20))
            contentDescription = "Play or pause"
            setOnClickListener { Player.toggle() }
        }
        npRepeat = iconButton(Glyph.REPEAT, 48, WHITE, "Repeat", 12) { Player.cycleRepeat() }
        controls.addView(npShuffle)
        controls.addView(View(this), lp(0, 1, 1f))
        controls.addView(iconButton(Glyph.PREV, 56, WHITE, "Previous", 12) { Player.previous() })
        controls.addView(View(this), lp(0, 1, 1f))
        controls.addView(npPlay, lp(dp(68), dp(68)))
        controls.addView(View(this), lp(0, 1, 1f))
        controls.addView(iconButton(Glyph.NEXT, 56, WHITE, "Next", 12) { Player.next() })
        controls.addView(View(this), lp(0, 1, 1f))
        controls.addView(npRepeat)
        v.addView(controls, lp(MATCH, WRAP).apply { topMargin = dp(12) })
        return v
    }

    private fun openPlayer() {
        if (Player.current == null) return
        np.visibility = View.VISIBLE
        refreshPlayerUi()
    }

    private fun closePlayer() {
        np.visibility = View.GONE
    }

    private fun darker(c: Int, f: Float): Int =
        Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    private fun refreshPlayerUi() {
        if (!::np.isInitialized) return
        val s = Player.current
        if (s == null) {
            miniPlayer.visibility = View.GONE
            miniProgressTrack.visibility = View.GONE
            np.visibility = View.GONE
            return
        }
        val playing = Player.isPlaying
        miniPlayer.visibility = View.VISIBLE
        miniProgressTrack.visibility = View.VISIBLE
        miniTitle.text = s.title
        miniArtist.text = s.artist
        miniPlayer.background = rounded(darker(s.color, 0.45f), 8)
        miniPlay.setImageDrawable(IconDrawable(if (playing) Glyph.PAUSE else Glyph.PLAY, WHITE))

        np.setBackgroundColor(darker(s.color, 0.4f))
        npSource.text = Player.source
        npTitle.text = s.title
        npArtist.text = s.artist
        val liked = Liked.isLiked(this, s)
        npHeart.setImageDrawable(IconDrawable(Glyph.HEART, if (liked) ACCENT else WHITE, liked))
        npShuffle.setImageDrawable(IconDrawable(Glyph.SHUFFLE, if (Player.shuffle) ACCENT else WHITE))
        npRepeat.setImageDrawable(
            IconDrawable(if (Player.repeatMode == 2) Glyph.REPEAT_ONE else Glyph.REPEAT, if (Player.repeatMode > 0) ACCENT else WHITE)
        )
        npPlay.setImageDrawable(IconDrawable(if (playing) Glyph.PAUSE else Glyph.PLAY, BG))

        if (shownSongId != s.id || Player.currentArt != null) {
            val art = Player.currentArt
            if (art != null) {
                npArt.setImageBitmap(art)
                miniArt.setImageBitmap(art)
            } else if (shownSongId != s.id) {
                npArt.setImageDrawable(ArtTile(s.color))
                miniArt.setImageDrawable(ArtTile(s.color))
            }
            if (shownSongId != s.id) adapters.forEach { it.notifyDataSetChanged() }
            shownSongId = s.id
        }
        tickProgress()
    }

    private fun tickProgress() {
        if (!::np.isInitialized || Player.current == null) return
        val dur = Player.duration().coerceAtLeast(1)
        val pos = Player.position()
        val w = miniProgressTrack.width
        if (w > 0) {
            val lpm = miniProgress.layoutParams
            lpm.width = (w.toLong() * pos / dur).toInt()
            miniProgress.layoutParams = lpm
        }
        if (np.visibility == View.VISIBLE && !seeking) {
            npSeek.max = dur
            npSeek.progress = pos
            npPos.text = formatTime(pos.toLong())
            npDur.text = formatTime(dur.toLong())
        }
    }
}
