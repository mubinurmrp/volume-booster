package com.mubin.volumebooster

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val BG1 = 0xFF0A0F18.toInt()
    private val BG2 = 0xFF121B2D.toInt()
    private val CARD = 0xFF182233.toInt()
    private val ACCENT = 0xFF00E5FF.toInt()
    private val ACCENT2 = 0xFF7C4DFF.toInt()
    private val GRAY = 0xFF8FA3B5.toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val REQ_DELETE = 77
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var am: AudioManager
    private lateinit var prefs: SharedPreferences

    private lateinit var knob: KnobView
    private lateinit var seek: SeekBar
    private lateinit var bassKnob: KnobView
    private lateinit var virtKnob: KnobView
    private lateinit var presetBtn: TextView
    private lateinit var eqSwitch: Switch
    private lateinit var tabVol: TextView
    private lateinit var tabEq: TextView
    private lateinit var volPage: View
    private lateinit var eqPage: View
    private val bandSeeks = ArrayList<SeekBar>()
    private var bandVals = FloatArray(5)
    private var level = 0.5f
    private var maxDb = 9f
    private var eqOn = false
    private var presetName = "Choose preset"
    private var ready = false
    private var watching = false

    private lateinit var frame: FrameLayout
    private lateinit var pager: PagerView
    private lateinit var list: ListView
    private lateinit var adapter: SongAdapter
    private lateinit var countView: TextView
    private lateinit var emptyText: TextView
    private lateinit var mini: View
    private lateinit var miniArt: ArtBox
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var miniPlay: IconView
    private lateinit var full: View
    private lateinit var bigArt: ArtBox
    private lateinit var fullTitle: TextView
    private lateinit var fullArtist: TextView
    private lateinit var fullPlay: IconView
    private lateinit var shuffleBtn: IconView
    private lateinit var repeatBtn: IconView
    private lateinit var seekFull: SeekBar
    private lateinit var curTime: TextView
    private lateinit var totTime: TextView
    private val navIcons = ArrayList<IconView>()
    private val navLabels = ArrayList<TextView>()
    private var navSel = -1
    private var dragging = false
    private var shownId = -1L
    private var pendingDelete: Song? = null
    private lateinit var songsHost: View
    private lateinit var radioHost: View
    private lateinit var radioAdapter: StationAdapter
    private lateinit var radioStatus: TextView
    private lateinit var radioInput: EditText
    private lateinit var tabSongs: TextView
    private lateinit var tabRadio: TextView
    private var radioLoaded = false
    private lateinit var tabLists: TextView
    private lateinit var plHost: View
    private lateinit var plAdapter: PlAdapter
    private lateinit var searchInput: EditText
    private lateinit var plBanner: TextView
    private var shown: List<Song> = emptyList()
    private var viewPlaylist: String? = null
    private var radioLang = 0
    private var radioReq = 0
    private val langChips = ArrayList<TextView>()
    private val langNames = arrayOf("Bangla", "English", "Hindi", "Bangla News", "♥ Favorites")
    private val FAV_TAB = 4
    private val langFilters: Array<List<RadioFilter>> = arrayOf(
        listOf(RadioFilter(language = "bengali"), RadioFilter(language = "bangla")),
        listOf(RadioFilter(language = "english")),
        listOf(RadioFilter(language = "hindi")),
        listOf(
            RadioFilter(language = "bengali", tag = "news"),
            RadioFilter(language = "bangla", tag = "news"),
            RadioFilter(country = "BD", tag = "news")
        ),
        emptyList()
    )
    private lateinit var radioRestore: TextView
    private lateinit var favBtn: IconView
    private val HEART_RED = 0xFFFF4D79.toInt()
    private var askedMic = false
    private lateinit var goLive: GoLivePanel
    private lateinit var recBtn: IconView
    private lateinit var recLabel: TextView
    private var volLong = false

    private fun dp(x: Int): Int = (x * resources.displayMetrics.density).toInt()
    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

    private fun fmt(ms: Int): String {
        val s = ms / 1000
        return String.format("%d:%02d", s / 60, s % 60)
    }

    private val tick = object : Runnable {
        override fun run() {
            updateProgress()
            refreshRec()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        prefs = getSharedPreferences("booster", MODE_PRIVATE)
        AudioEngine.init()
        bandVals = FloatArray(AudioEngine.bandCount)
        maxDb = prefs.getFloat("maxDb", 9f)
        window.statusBarColor = BG1
        window.navigationBarColor = BG2
        window.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        buildUi()
        restoreState()
        ready = true
        startBoost()
        Recorder.onDone = { runOnUiThread { if (hasAudioPerm()) loadSongs() } }
        if (hasAudioPerm()) loadSongs()
        val miss = needed().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (miss.isNotEmpty()) requestPermissions(miss.toTypedArray(), 2)
        if (!AudioEngine.supported) {
            Toast.makeText(this, "Boost is not supported on this phone", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- hold volume keys to change songs (while the app is open) ----------
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val vol = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        if (vol && Player.isPlaying) {
            if (event.repeatCount == 0) {
                volLong = false
                event.startTracking()
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val vol = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        if (vol && Player.isPlaying) {
            volLong = true
            ensureService()
            if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) Player.next(this) else Player.prev(this)
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val vol = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        if (vol) {
            if (volLong) {
                volLong = false
                return true
            }
            if (Player.isPlaying) {
                am.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE
                    else AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI
                )
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onDestroy() {
        Recorder.onDone = null
        super.onDestroy()
    }

    private fun refreshRec() {
        if (!::recLabel.isInitialized) return
        if (Recorder.recording) {
            recLabel.visibility = View.VISIBLE
            recLabel.text = "● REC  " + fmt(Recorder.elapsedSec() * 1000) + "  ·  " + Recorder.title + "  (tap to stop)"
            recBtn.update(Ic.REC, HEART_RED)
        } else {
            recLabel.visibility = View.GONE
            recBtn.update(Ic.REC, Color.WHITE)
        }
    }

    // ---------- permissions ----------
    private fun needed(): Array<String> {
        val l = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 33) {
            l.add(Manifest.permission.READ_MEDIA_AUDIO)
            l.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            l.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT < 29) l.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        return l.toTypedArray()
    }

    private fun hasAudioPerm(): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        if (code == 2 && hasAudioPerm()) loadSongs()
    }

    private fun startBoost() {
        try { startForegroundService(Intent(this, BoostService::class.java)) } catch (ex: Exception) {}
    }

    private fun ensureService() = startBoost()

    // ---------- main layout ----------
    private fun buildUi() {
        frame = FrameLayout(this)
        frame.background = grad(BG1, BG2, 0f, GradientDrawable.Orientation.TOP_BOTTOM)

        val main = LinearLayout(this)
        main.orientation = LinearLayout.VERTICAL
        main.setPadding(0, dp(28), 0, 0)

        pager = PagerView(this)
        val sw = resources.displayMetrics.widthPixels
        val strip = LinearLayout(this)
        strip.addView(buildMusicPage(), LinearLayout.LayoutParams(sw, MATCH))
        strip.addView(buildVolumeRoot(), LinearLayout.LayoutParams(sw, MATCH))
        pager.addView(strip, FrameLayout.LayoutParams(WRAP, MATCH))
        pager.onPage = { pos -> setNav(if (pos < 0.5f) 0 else 1) }
        main.addView(pager, lp(MATCH, 0, 1f))
        main.addView(buildNav(), lp(MATCH, WRAP))
        frame.addView(main, FrameLayout.LayoutParams(MATCH, MATCH))

        full = buildFullPlayer()
        full.visibility = View.GONE
        frame.addView(full, FrameLayout.LayoutParams(MATCH, MATCH))
        goLive = GoLivePanel(this) { closeLive() }
        goLive.visibility = View.GONE
        frame.addView(goLive, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(frame)
        setNav(0)
    }

    private fun buildNav(): View {
        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER
        bar.setPadding(dp(16), dp(6), dp(16), dp(8))
        bar.setBackgroundColor(0xFF0D1522.toInt())
        val types = intArrayOf(Ic.NOTE, Ic.SPEAKER)
        val names = arrayOf("Music", "Volume")
        for (i in 0..1) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            item.setPadding(0, dp(4), 0, dp(4))
            val ic = IconView(this, types[i], GRAY)
            val tv = TextView(this)
            tv.text = names[i]
            tv.textSize = 12f
            tv.setTextColor(GRAY)
            item.addView(ic, lp(dp(32), dp(32)))
            item.addView(tv, lp(WRAP, WRAP))
            item.setOnClickListener { pager.go(i) }
            navIcons.add(ic)
            navLabels.add(tv)
            bar.addView(item, lp(0, WRAP, 1f))
        }
        return bar
    }

    private fun setNav(i: Int) {
        if (navIcons.isEmpty() || navSel == i) return
        navSel = i
        for (k in navIcons.indices) {
            val c = if (k == i) ACCENT else GRAY
            navIcons[k].update(navIcons[k].type, c)
            navLabels[k].setTextColor(c)
        }
    }

    // ---------- music: library ----------
    private fun buildMusicPage(): View {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        val head = LinearLayout(this)
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(20), dp(12), dp(8), dp(8))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val t = TextView(this)
        t.text = "Music"
        t.textSize = 30f
        t.setTextColor(Color.WHITE)
        t.setTypeface(null, Typeface.BOLD)
        countView = TextView(this)
        countView.textSize = 13f
        countView.setTextColor(GRAY)
        col.addView(t)
        col.addView(countView)
        head.addView(col, lp(0, WRAP, 1f))
        val liveBtn = TextView(this)
        liveBtn.text = "● Go Live"
        liveBtn.textSize = 13f
        liveBtn.setTextColor(HEART_RED)
        liveBtn.setTypeface(null, Typeface.BOLD)
        liveBtn.setPadding(dp(14), dp(7), dp(14), dp(7))
        liveBtn.background = grad(0x22FF4D79, 0x22FF4D79, dp(18).toFloat())
        liveBtn.setOnClickListener { openLive() }
        head.addView(liveBtn, lp(WRAP, WRAP).apply { rightMargin = dp(6) })
        val more = IconView(this, Ic.MORE, Color.WHITE)
        more.setOnClickListener { showLibraryMenu() }
        head.addView(more, lp(dp(44), dp(44)))
        p.addView(head)
        p.addView(buildSourceTabs())

        val sbox = LinearLayout(this)
        sbox.orientation = LinearLayout.VERTICAL
        songsHost = sbox
        sbox.addView(buildSearchBar())
        plBanner = TextView(this)
        plBanner.setTextColor(ACCENT)
        plBanner.textSize = 13f
        plBanner.setPadding(dp(20), dp(2), dp(20), dp(6))
        plBanner.visibility = View.GONE
        plBanner.setOnClickListener {
            viewPlaylist = null
            applyFilter()
        }
        sbox.addView(plBanner)
        val host = FrameLayout(this)
        list = ListView(this)
        list.divider = null
        list.dividerHeight = 0
        list.setSelector(android.R.color.transparent)
        adapter = SongAdapter()
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ ->
            ensureService()
            Player.playLocalFrom(this, shown, pos)
        }
        list.setOnItemLongClickListener { _, _, pos, _ ->
            val s = shown.getOrNull(pos)
            if (s != null) showOptions(s)
            true
        }
        host.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        emptyText = TextView(this)
        emptyText.text = "No songs found"
        emptyText.setTextColor(GRAY)
        emptyText.textSize = 16f
        host.addView(emptyText, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
        sbox.addView(host, lp(MATCH, 0, 1f))
        p.addView(sbox, lp(MATCH, 0, 1f))
        radioHost = buildRadioPage()
        p.addView(radioHost, lp(MATCH, 0, 1f))
        plHost = buildPlaylistsPage()
        p.addView(plHost, lp(MATCH, 0, 1f))
        showSource(0)

        mini = buildMini()
        p.addView(mini, lp(MATCH, WRAP).apply { setMargins(dp(12), dp(4), dp(12), dp(8)) })
        return p
    }

    private fun buildMini(): View {
        val m = LinearLayout(this)
        m.gravity = Gravity.CENTER_VERTICAL
        m.setPadding(dp(10), dp(8), dp(6), dp(8))
        m.background = grad(0xFF1F2D47.toInt(), 0xFF2A2250.toInt(), dp(20).toFloat())
        m.elevation = dp(6).toFloat()
        miniArt = ArtBox(this, dp(12), dp(20))
        m.addView(miniArt, lp(dp(46), dp(46)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        miniTitle = TextView(this)
        miniTitle.setTextColor(Color.WHITE)
        miniTitle.textSize = 15f
        miniTitle.setTypeface(null, Typeface.BOLD)
        miniTitle.maxLines = 1
        miniTitle.ellipsize = TextUtils.TruncateAt.END
        miniArtist = TextView(this)
        miniArtist.setTextColor(GRAY)
        miniArtist.textSize = 12f
        miniArtist.maxLines = 1
        miniArtist.ellipsize = TextUtils.TruncateAt.END
        col.addView(miniTitle)
        col.addView(miniArtist)
        m.addView(col, lp(0, WRAP, 1f).apply { leftMargin = dp(12); rightMargin = dp(8) })
        m.addView(MiniBars(this), lp(dp(24), dp(24)).apply { rightMargin = dp(6) })
        miniPlay = IconView(this, Ic.PLAY, Color.WHITE)
        miniPlay.setOnClickListener { ensureService(); Player.toggle(this) }
        m.addView(miniPlay, lp(dp(46), dp(46)))
        val nx = IconView(this, Ic.NEXT, Color.WHITE)
        nx.setOnClickListener { ensureService(); Player.next(this) }
        m.addView(nx, lp(dp(42), dp(42)))
        m.setOnClickListener { openFull() }
        m.visibility = View.GONE
        return m
    }

    private inner class Row(c: Context) : LinearLayout(c) {
        val art = ArtBox(c, dp(14), dp(22))
        val t1 = TextView(c)
        val t2 = TextView(c)
        var song: Song? = null
        val more = IconView(c, Ic.MORE, GRAY)

        init {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(9), dp(14), dp(9))
            addView(art, LinearLayout.LayoutParams(dp(54), dp(54)))
            val col = LinearLayout(c)
            col.orientation = LinearLayout.VERTICAL
            t1.textSize = 16f
            t1.maxLines = 1
            t1.ellipsize = TextUtils.TruncateAt.END
            t2.textSize = 13f
            t2.setTextColor(GRAY)
            t2.maxLines = 1
            t2.ellipsize = TextUtils.TruncateAt.END
            col.addView(t1)
            col.addView(t2)
            addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14); rightMargin = dp(6) })
            more.setOnClickListener {
                val s = song
                if (s != null) {
                    if (s.id < 0) toggleFav(s) else showOptions(s)
                }
            }
            addView(more, LinearLayout.LayoutParams(dp(40), dp(40)))
        }

        fun bind(s: Song) {
            song = s
            if (s.id < 0) {
                val fav = Favs.isFav(context, s.id)
                more.update(if (fav) Ic.HEART_FILLED else Ic.HEART, if (fav) HEART_RED else GRAY)
            } else {
                more.update(Ic.MORE, GRAY)
            }
            t1.text = s.title
            t2.text = s.artist
            val cur = s.id == Player.currentId
            t1.setTextColor(if (cur) ACCENT else Color.WHITE)
            val cardColor = if (cur) 0x2600E5FF else 0x14FFFFFF
            background = android.graphics.drawable.InsetDrawable(
                grad(cardColor, cardColor, dp(16).toFloat()), dp(10), dp(3), dp(10), dp(3)
            )
            art.show(null)
            Art.load(context, s, dp(108)) { b -> if (song?.id == s.id) art.show(b) }
        }
    }

    private inner class SongAdapter : BaseAdapter() {
        override fun getCount(): Int = shown.size
        override fun getItem(p: Int): Any = shown[p]
        override fun getItemId(p: Int): Long = shown[p].id
        override fun getView(pos: Int, cv: View?, parent: ViewGroup?): View {
            val row = (cv as? Row) ?: Row(this@MainActivity)
            row.bind(shown[pos])
            return row
        }
    }

    // ---------- music: full player ----------
    private fun cell(v: View, size: Int): FrameLayout {
        val c = FrameLayout(this)
        c.addView(v, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
        return c
    }

    private fun buildFullPlayer(): View {
        val f = LinearLayout(this)
        f.orientation = LinearLayout.VERTICAL
        f.background = grad(0xFF22164F.toInt(), 0xFF0A0F18.toInt(), 0f, GradientDrawable.Orientation.TOP_BOTTOM)
        f.setPadding(dp(24), dp(40), dp(24), dp(20))
        f.isClickable = true

        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        val down = IconView(this, Ic.DOWN, Color.WHITE)
        down.setOnClickListener { closeFull() }
        top.addView(down, lp(dp(44), dp(44)))
        val now = TextView(this)
        now.text = "NOW PLAYING"
        now.textSize = 12f
        now.setTextColor(GRAY)
        now.gravity = Gravity.CENTER
        now.letterSpacing = 0.15f
        top.addView(now, lp(0, WRAP, 1f))
        favBtn = IconView(this, Ic.HEART, Color.WHITE)
        favBtn.visibility = View.GONE
        favBtn.setOnClickListener {
            val cs = Player.current
            if (cs != null && cs.id < 0) toggleFav(cs)
        }
        top.addView(favBtn, lp(dp(44), dp(44)))
        recBtn = IconView(this, Ic.REC, Color.WHITE)
        recBtn.visibility = View.GONE
        recBtn.setOnClickListener {
            val cs = Player.current
            if (Recorder.recording) {
                Recorder.stop()
            } else if (cs != null && cs.id < 0) {
                ensureService()
                Recorder.start(this, cs)
            }
        }
        top.addView(recBtn, lp(dp(44), dp(44)))
        val more = IconView(this, Ic.MORE, Color.WHITE)
        more.setOnClickListener { val s = Player.current; if (s != null) showOptions(s) }
        top.addView(more, lp(dp(44), dp(44)))
        f.addView(top)

        f.addView(View(this), lp(MATCH, 0, 1f))
        val side = minOf(
            resources.displayMetrics.widthPixels - dp(48),
            dp(330),
            (resources.displayMetrics.heightPixels * 0.40f).toInt()
        )
        val dia = (side * 0.62f).toInt()
        val wrap = FrameLayout(this)
        wrap.clipChildren = false
        val glowV = GlowView(this)
        wrap.addView(glowV, FrameLayout.LayoutParams(MATCH, MATCH))
        bigArt = ArtBox(this, dia / 2, dp(80))
        bigArt.elevation = dp(12).toFloat()
        wrap.addView(bigArt, FrameLayout.LayoutParams(dia, dia, Gravity.CENTER))
        glowV.art = bigArt
        f.addView(wrap, lp(side, side).apply { gravity = Gravity.CENTER_HORIZONTAL })
        f.addView(SpectrumView(this), lp(MATCH, dp(56)).apply { topMargin = dp(8) })
        f.addView(View(this), lp(MATCH, 0, 1f))

        fullTitle = TextView(this)
        fullTitle.textSize = 24f
        fullTitle.setTextColor(Color.WHITE)
        fullTitle.setTypeface(null, Typeface.BOLD)
        fullTitle.maxLines = 1
        fullTitle.ellipsize = TextUtils.TruncateAt.END
        fullArtist = TextView(this)
        fullArtist.textSize = 16f
        fullArtist.setTextColor(GRAY)
        fullArtist.maxLines = 1
        fullArtist.ellipsize = TextUtils.TruncateAt.END
        f.addView(fullTitle, lp(MATCH, WRAP))
        f.addView(fullArtist, lp(MATCH, WRAP))
        recLabel = TextView(this)
        recLabel.setTextColor(HEART_RED)
        recLabel.textSize = 13f
        recLabel.visibility = View.GONE
        recLabel.maxLines = 1
        recLabel.ellipsize = TextUtils.TruncateAt.END
        recLabel.setPadding(0, dp(6), 0, 0)
        recLabel.setOnClickListener { Recorder.stop() }
        f.addView(recLabel, lp(MATCH, WRAP))

        seekFull = TouchSeek(this)
        tint(seekFull)
        seekFull.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                if (fromUser) curTime.text = fmt(v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
            override fun onStopTrackingTouch(s: SeekBar?) {
                dragging = false
                Player.seekTo(seekFull.progress)
            }
        })
        f.addView(seekFull, lp(MATCH, WRAP).apply { topMargin = dp(14) })

        val times = LinearLayout(this)
        curTime = TextView(this)
        curTime.setTextColor(GRAY)
        curTime.textSize = 12f
        curTime.text = "0:00"
        totTime = TextView(this)
        totTime.setTextColor(GRAY)
        totTime.textSize = 12f
        totTime.gravity = Gravity.END
        totTime.text = "0:00"
        times.addView(curTime, lp(0, WRAP, 1f))
        times.addView(totTime, lp(0, WRAP, 1f))
        times.setPadding(dp(4), 0, dp(4), 0)
        f.addView(times, lp(MATCH, WRAP))

        val controls = LinearLayout(this)
        controls.gravity = Gravity.CENTER_VERTICAL
        shuffleBtn = IconView(this, Ic.SHUFFLE, GRAY)
        shuffleBtn.setOnClickListener { Player.shuffle = !Player.shuffle; refreshMusic() }
        val prev = IconView(this, Ic.PREV, Color.WHITE)
        prev.setOnClickListener { ensureService(); Player.prev(this) }
        val circle = FrameLayout(this)
        val gd = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ACCENT, ACCENT2))
        gd.shape = GradientDrawable.OVAL
        circle.background = gd
        circle.elevation = dp(8).toFloat()
        fullPlay = IconView(this, Ic.PLAY, Color.WHITE)
        circle.addView(fullPlay, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
        circle.setOnClickListener { ensureService(); Player.toggle(this) }
        val next = IconView(this, Ic.NEXT, Color.WHITE)
        next.setOnClickListener { ensureService(); Player.next(this) }
        repeatBtn = IconView(this, Ic.REPEAT, GRAY)
        repeatBtn.setOnClickListener { Player.repeat = (Player.repeat + 1) % 3; refreshMusic() }
        controls.addView(cell(shuffleBtn, dp(48)), lp(0, dp(80), 1f))
        controls.addView(cell(prev, dp(56)), lp(0, dp(80), 1f))
        controls.addView(cell(circle, dp(72)), lp(0, dp(80), 1f))
        controls.addView(cell(next, dp(56)), lp(0, dp(80), 1f))
        controls.addView(cell(repeatBtn, dp(48)), lp(0, dp(80), 1f))
        f.addView(controls, lp(MATCH, WRAP).apply { topMargin = dp(8) })
        return f
    }

    private fun openLive() {
        goLive.animate().cancel()
        goLive.visibility = View.VISIBLE
        goLive.translationY = frame.height.toFloat()
        goLive.animate().translationY(0f).setDuration(260).start()
        goLive.refresh()
    }

    private fun closeLive() {
        goLive.animate().translationY(frame.height.toFloat()).setDuration(220)
            .withEndAction { goLive.visibility = View.GONE }.start()
    }

    private fun openFull() {
        if (Player.current == null) return
        if (!Vis.hasPerm(this) && !askedMic) {
            askedMic = true
            Toast.makeText(
                this,
                "Allow this permission for live music effects. Nothing is recorded.",
                Toast.LENGTH_LONG
            ).show()
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
        }
        full.animate().cancel()
        full.visibility = View.VISIBLE
        full.translationY = frame.height.toFloat()
        full.animate().translationY(0f).setDuration(260).start()
        updateProgress()
    }

    private fun closeFull() {
        full.animate().translationY(frame.height.toFloat()).setDuration(220)
            .withEndAction { full.visibility = View.GONE }.start()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when {
            goLive.visibility == View.VISIBLE -> closeLive()
            full.visibility == View.VISIBLE -> closeFull()
            pager.page == 1 -> pager.go(0)
            else -> super.onBackPressed()
        }
    }

    private fun updateProgress() {
        if (!ready || dragging || full.visibility != View.VISIBLE) return
        val d = Player.duration
        val pos = Player.position
        seekFull.max = if (d > 0) d else 1
        seekFull.progress = pos
        curTime.text = fmt(pos)
        totTime.text = fmt(d)
    }

    private fun refreshMusic() {
        val c = Player.current
        val playing = Player.isPlaying
        if (c == null) {
            mini.visibility = View.GONE
            shownId = -1L
        } else {
            mini.visibility = View.VISIBLE
            miniTitle.text = c.title
            miniArtist.text = c.artist
            fullTitle.text = c.title
            fullArtist.text = c.artist
            if (c.id < 0) {
                val fv = Favs.isFav(this, c.id)
                favBtn.visibility = View.VISIBLE
                favBtn.update(if (fv) Ic.HEART_FILLED else Ic.HEART, if (fv) HEART_RED else Color.WHITE)
                recBtn.visibility = View.VISIBLE
            } else {
                favBtn.visibility = View.GONE
                recBtn.visibility = View.GONE
            }
            val ic = if (playing) Ic.PAUSE else Ic.PLAY
            miniPlay.update(ic, Color.WHITE)
            fullPlay.update(ic, Color.WHITE)
            if (shownId != c.id) {
                shownId = c.id
                miniArt.show(null)
                bigArt.show(null)
                Art.load(this, c, dp(110)) { b -> if (shownId == c.id) miniArt.show(b) }
                Art.load(this, c, dp(700)) { b -> if (shownId == c.id) bigArt.show(b) }
            }
        }
        shuffleBtn.update(Ic.SHUFFLE, if (Player.shuffle) ACCENT else GRAY)
        repeatBtn.update(if (Player.repeat == 2) Ic.REPEAT1 else Ic.REPEAT,
            if (Player.repeat == 0) GRAY else ACCENT)
        adapter.notifyDataSetChanged()
        if (::radioAdapter.isInitialized) radioAdapter.notifyDataSetChanged()
    }

    private fun refreshList() {
        applyFilter()
    }

    private fun loadSongs() {
        Player.load(this)
        refreshList()
        refreshMusic()
    }

    private fun afterListChange() {
        if (Player.currentId == -1L && full.visibility == View.VISIBLE) closeFull()
        refreshList()
        refreshMusic()
    }

    // ---------- radio, playlists, search ----------
    private fun chip(label: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = label
        t.textSize = 14f
        t.setPadding(dp(18), dp(8), dp(18), dp(8))
        t.setOnClickListener { onClick() }
        return t
    }

    private fun styleChip(t: TextView, on: Boolean) {
        t.setTextColor(if (on) Color.BLACK else Color.WHITE)
        t.background = if (on) grad(ACCENT, ACCENT2, dp(20).toFloat()) else grad(CARD, CARD, dp(20).toFloat())
    }

    private fun buildSourceTabs(): View {
        val row = LinearLayout(this)
        row.setPadding(dp(16), dp(4), dp(16), dp(8))
        tabSongs = chip("Songs") { showSource(0) }
        tabRadio = chip("Radio") { showSource(1) }
        tabLists = chip("Playlists") { showSource(2) }
        row.addView(tabSongs, lp(WRAP, WRAP).apply { rightMargin = dp(8) })
        row.addView(tabRadio, lp(WRAP, WRAP).apply { rightMargin = dp(8) })
        row.addView(tabLists, lp(WRAP, WRAP))
        return row
    }

    private fun showSource(i: Int) {
        songsHost.visibility = if (i == 0) View.VISIBLE else View.GONE
        radioHost.visibility = if (i == 1) View.VISIBLE else View.GONE
        plHost.visibility = if (i == 2) View.VISIBLE else View.GONE
        styleChip(tabSongs, i == 0)
        styleChip(tabRadio, i == 1)
        styleChip(tabLists, i == 2)
        if (i == 1 && !radioLoaded) {
            radioLoaded = true
            selectLang(0)
        }
        if (i == 2) refreshPlaylists()
    }

    private fun buildSearchBar(): View {
        val w = LinearLayout(this)
        w.setPadding(dp(16), 0, dp(16), dp(6))
        searchInput = EditText(this)
        searchInput.hint = "Search songs"
        searchInput.setHintTextColor(GRAY)
        searchInput.setTextColor(Color.WHITE)
        searchInput.textSize = 15f
        searchInput.setSingleLine(true)
        searchInput.background = grad(CARD, CARD, dp(22).toFloat())
        searchInput.setPadding(dp(16), dp(10), dp(16), dp(10))
        searchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { applyFilter() }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        })
        w.addView(searchInput, lp(MATCH, WRAP))
        return w
    }

    private fun applyFilter() {
        val q = searchInput.text.toString().trim().lowercase()
        val pl = viewPlaylist
        var base: List<Song> = Player.songs
        if (pl != null) {
            val ids = Playlists.ids(this, pl)
            base = ids.mapNotNull { id -> Player.songs.firstOrNull { it.id == id } }
        }
        shown = if (q.isEmpty()) base else base.filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
        }
        countView.text = (if (pl != null) pl + " · " else "") + shown.size.toString() + " songs"
        emptyText.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        if (pl != null) {
            plBanner.visibility = View.VISIBLE
            plBanner.text = "Playlist: " + pl + "   (tap to show all songs)"
        } else {
            plBanner.visibility = View.GONE
        }
        adapter.notifyDataSetChanged()
    }

    private fun buildRadioPage(): View {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL

        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(16), 0, dp(16), dp(6))
        radioInput = EditText(this)
        radioInput.hint = "Search stations"
        radioInput.setHintTextColor(GRAY)
        radioInput.setTextColor(Color.WHITE)
        radioInput.textSize = 15f
        radioInput.setSingleLine(true)
        radioInput.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        radioInput.background = grad(CARD, CARD, dp(22).toFloat())
        radioInput.setPadding(dp(16), dp(10), dp(16), dp(10))
        radioInput.setOnEditorActionListener { _, _, _ ->
            searchRadio()
            true
        }
        bar.addView(radioInput, lp(0, WRAP, 1f))
        val go = chip("Go") { searchRadio() }
        styleChip(go, true)
        bar.addView(go, lp(WRAP, WRAP).apply { leftMargin = dp(8) })
        p.addView(bar)

        val quick1 = LinearLayout(this)
        quick1.setPadding(dp(16), 0, dp(16), dp(4))
        val quick2 = LinearLayout(this)
        quick2.setPadding(dp(16), 0, dp(16), dp(6))
        for (k in langNames.indices) {
            val c = chip(langNames[k]) { selectLang(k) }
            c.textSize = 13f
            c.setPadding(dp(14), dp(6), dp(14), dp(6))
            langChips.add(c)
            val target = if (k < 3) quick1 else quick2
            target.addView(c, lp(WRAP, WRAP).apply { rightMargin = dp(6) })
        }
        val addLink = chip("+ Add link") { askStation() }
        addLink.textSize = 13f
        addLink.setPadding(dp(14), dp(6), dp(14), dp(6))
        styleChip(addLink, false)
        quick2.addView(addLink, lp(WRAP, WRAP))
        p.addView(quick1)
        p.addView(quick2)
        styleLangs()

        val srow = LinearLayout(this)
        srow.gravity = Gravity.CENTER_VERTICAL
        radioStatus = TextView(this)
        radioStatus.setTextColor(GRAY)
        radioStatus.textSize = 13f
        radioStatus.setPadding(dp(20), dp(4), dp(8), dp(4))
        srow.addView(radioStatus, lp(0, WRAP, 1f))
        radioRestore = TextView(this)
        radioRestore.setTextColor(ACCENT)
        radioRestore.textSize = 12f
        radioRestore.setPadding(dp(8), dp(4), dp(20), dp(4))
        radioRestore.setOnClickListener { confirmRestore() }
        srow.addView(radioRestore, lp(WRAP, WRAP))
        p.addView(srow)
        updateRestore()

        val rl = ListView(this)
        rl.divider = null
        rl.dividerHeight = 0
        rl.setSelector(android.R.color.transparent)
        radioAdapter = StationAdapter()
        rl.adapter = radioAdapter
        rl.setOnItemClickListener { _, _, pos, _ ->
            ensureService()
            Player.playStation(this, pos)
        }
        rl.setOnItemLongClickListener { _, _, pos, _ ->
            val st = Player.radio.getOrNull(pos)
            if (st != null) showStationMenu(st)
            true
        }
        p.addView(rl, lp(MATCH, 0, 1f))
        return p
    }

    private fun styleLangs() {
        for (k in langChips.indices) styleChip(langChips[k], k == radioLang)
    }

    private fun selectLang(i: Int) {
        radioLang = i
        styleLangs()
        searchRadio()
    }

    private fun searchRadio() {
        radioReq++
        if (radioLang == FAV_TAB) {
            showFavs()
            return
        }
        val req = radioReq
        radioStatus.text = "Searching..."
        Radio.search(radioInput.text.toString().trim(), langFilters[radioLang]) { found, err ->
            runOnUiThread {
                if (req == radioReq) {
                    if (err != null) {
                        radioStatus.text = "Could not load stations. Check your internet."
                    } else {
                        val vis = found.filter { !Hidden.has(this, it.id) }
                        Player.radio = vis
                        radioAdapter.notifyDataSetChanged()
                        radioStatus.text = if (vis.isEmpty()) "No stations found" else vis.size.toString() + " stations"
                        updateRestore()
                    }
                }
            }
        }
    }

    private fun showFavs() {
        val q = radioInput.text.toString().trim().lowercase()
        val f = Favs.load(this).filter { q.isEmpty() || it.title.lowercase().contains(q) }
        Player.radio = f
        radioAdapter.notifyDataSetChanged()
        radioStatus.text = if (f.isEmpty()) "No favorites yet. Tap the star on a station." else f.size.toString() + " favorites"
    }

    private inner class StationAdapter : BaseAdapter() {
        override fun getCount(): Int = Player.radio.size
        override fun getItem(p: Int): Any = Player.radio[p]
        override fun getItemId(p: Int): Long = Player.radio[p].id
        override fun getView(pos: Int, cv: View?, parent: ViewGroup?): View {
            val row = (cv as? Row) ?: Row(this@MainActivity)
            row.bind(Player.radio[pos])
            return row
        }
    }

    private fun buildPlaylistsPage(): View {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        val top = LinearLayout(this)
        top.setPadding(dp(16), 0, dp(16), dp(8))
        val add = chip("+ New playlist") {
            askName("New playlist") { n ->
                if (Playlists.create(this, n)) refreshPlaylists()
                else Toast.makeText(this, "Name is empty or already exists", Toast.LENGTH_SHORT).show()
            }
        }
        styleChip(add, true)
        top.addView(add, lp(WRAP, WRAP))
        p.addView(top)

        val pl = ListView(this)
        pl.divider = null
        pl.dividerHeight = 0
        pl.setSelector(android.R.color.transparent)
        plAdapter = PlAdapter()
        pl.adapter = plAdapter
        pl.setOnItemClickListener { _, _, pos, _ ->
            viewPlaylist = plAdapter.names[pos]
            searchInput.setText("")
            applyFilter()
            showSource(0)
        }
        pl.setOnItemLongClickListener { _, _, pos, _ ->
            confirmDeletePlaylist(plAdapter.names[pos])
            true
        }
        p.addView(pl, lp(MATCH, 0, 1f))

        val hint = TextView(this)
        hint.text = "Tap a playlist to open it. Long-press to delete it."
        hint.setTextColor(GRAY)
        hint.textSize = 12f
        hint.setPadding(dp(20), dp(6), dp(20), dp(10))
        p.addView(hint)
        return p
    }

    private fun refreshPlaylists() {
        plAdapter.names = Playlists.names(this)
        plAdapter.notifyDataSetChanged()
    }

    private inner class PlAdapter : BaseAdapter() {
        var names: List<String> = emptyList()
        override fun getCount(): Int = names.size
        override fun getItem(p: Int): Any = names[p]
        override fun getItemId(p: Int): Long = p.toLong()
        override fun getView(pos: Int, cv: View?, parent: ViewGroup?): View {
            val tv = (cv as? TextView) ?: TextView(this@MainActivity)
            val n = names[pos]
            tv.text = n + "  ·  " + Playlists.ids(this@MainActivity, n).size.toString() + " songs"
            tv.textSize = 17f
            tv.setTextColor(Color.WHITE)
            tv.setPadding(dp(20), dp(16), dp(20), dp(16))
            return tv
        }
    }

    private fun confirmDeletePlaylist(name: String) {
        AlertDialog.Builder(this)
            .setTitle("Delete playlist?")
            .setMessage("\"" + name + "\" will be deleted. The songs stay on your phone.")
            .setPositiveButton("Delete") { _, _ ->
                Playlists.delete(this, name)
                if (viewPlaylist == name) {
                    viewPlaylist = null
                    applyFilter()
                }
                refreshPlaylists()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askName(title: String, cb: (String) -> Unit) {
        val input = EditText(this)
        input.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("OK") { _, _ -> cb(input.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddToPlaylist(s: Song) {
        val names = Playlists.names(this)
        val labels = ArrayList<String>(names)
        labels.add("+ New playlist")
        AlertDialog.Builder(this).setTitle("Add to playlist").setItems(labels.toTypedArray()) { _, i ->
            if (i == names.size) {
                askName("New playlist") { n ->
                    if (Playlists.create(this, n)) {
                        Playlists.add(this, n.trim(), s.id)
                        Toast.makeText(this, "Added to " + n.trim(), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Name is empty or already exists", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                val ok = Playlists.add(this, names[i], s.id)
                Toast.makeText(
                    this,
                    if (ok) "Added to " + names[i] else "Already in " + names[i],
                    Toast.LENGTH_SHORT
                ).show()
            }
        }.show()
    }

    // ---------- remove / delete ----------
    private fun showLibraryMenu() {
        val items = arrayOf("Show hidden songs (" + Player.hiddenCount + ")", "Refresh list")
        AlertDialog.Builder(this).setItems(items) { _, i ->
            if (i == 0) Player.unhideAll(this) else Player.load(this)
            refreshList()
            refreshMusic()
        }.show()
    }

    private fun askStation() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        val nameIn = EditText(this)
        nameIn.hint = "Channel name"
        nameIn.setSingleLine(true)
        val urlIn = EditText(this)
        urlIn.hint = "Stream link (starts with http)"
        urlIn.setSingleLine(true)
        box.addView(nameIn)
        box.addView(urlIn)
        AlertDialog.Builder(this)
            .setTitle("Add channel by link")
            .setView(box)
            .setPositiveButton("Add") { _, _ ->
                val u = urlIn.text.toString().trim()
                val n = nameIn.text.toString().trim()
                if (!u.startsWith("http", true) || n.isEmpty()) {
                    Toast.makeText(this, "Enter a name and a link starting with http", Toast.LENGTH_LONG).show()
                } else {
                    val id = -(Math.abs(u.hashCode().toLong()) + 1L)
                    val st = Song(id, n, "My channel", android.net.Uri.parse(u))
                    if (!Favs.isFav(this, id)) Favs.toggle(this, st)
                    Toast.makeText(this, "Added to Favorites", Toast.LENGTH_SHORT).show()
                    if (radioLang == FAV_TAB) showFavs()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toggleFav(s: Song) {
        val now = Favs.toggle(this, s)
        Toast.makeText(
            this,
            if (now) "Added to favorites" else "Removed from favorites",
            Toast.LENGTH_SHORT
        ).show()
        if (::radioAdapter.isInitialized) {
            if (radioLang == FAV_TAB) showFavs() else radioAdapter.notifyDataSetChanged()
        }
        refreshMusic()
    }

    private fun showStationMenu(s: Song) {
        val fav = Favs.isFav(this, s.id)
        val items = arrayOf(
            if (fav) "Remove from favorites" else "Add to favorites",
            "Remove this channel from my lists"
        )
        AlertDialog.Builder(this).setTitle(s.title).setItems(items) { _, i ->
            if (i == 0) toggleFav(s) else confirmRemoveStation(s)
        }.show()
    }

    private fun confirmRemoveStation(s: Song) {
        AlertDialog.Builder(this)
            .setTitle("Remove channel?")
            .setMessage("\"" + s.title + "\" will no longer appear in your lists. You can restore removed channels anytime from the Radio tab.")
            .setPositiveButton("Remove") { _, _ ->
                Hidden.hide(this, s.id)
                if (Favs.isFav(this, s.id)) Favs.toggle(this, s)
                Player.radio = Player.radio.filter { it.id != s.id }
                if (::radioAdapter.isInitialized) radioAdapter.notifyDataSetChanged()
                if (radioLang == FAV_TAB) showFavs()
                updateRestore()
                refreshMusic()
                Toast.makeText(this, "Channel removed", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateRestore() {
        val n = Hidden.count(this)
        radioRestore.visibility = if (n > 0) View.VISIBLE else View.GONE
        radioRestore.text = "Restore removed (" + n.toString() + ")"
    }

    private fun confirmRestore() {
        AlertDialog.Builder(this)
            .setTitle("Restore removed channels?")
            .setMessage("All channels you removed will appear in the lists again.")
            .setPositiveButton("Restore") { _, _ ->
                Hidden.clear(this)
                updateRestore()
                searchRadio()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showOptions(s: Song) {
        if (s.id < 0) {
            showStationMenu(s)
            return
        }
        val items = ArrayList<String>()
        items.add("Add to playlist")
        val pl = viewPlaylist
        if (pl != null) items.add("Remove from playlist")
        items.add("Remove from app (file stays on phone)")
        items.add("Delete permanently from phone")
        AlertDialog.Builder(this).setTitle(s.title).setItems(items.toTypedArray()) { _, i ->
            when (items[i]) {
                "Add to playlist" -> showAddToPlaylist(s)
                "Remove from playlist" -> {
                    if (pl != null) {
                        Playlists.remove(this, pl, s.id)
                        applyFilter()
                    }
                }
                "Delete permanently from phone" -> confirmDelete(s)
                else -> {
                    Player.hide(this, s.id)
                    afterListChange()
                    Toast.makeText(this, "Removed from app", Toast.LENGTH_SHORT).show()
                }
            }
        }.show()
    }

    private fun confirmDelete(s: Song) {
        AlertDialog.Builder(this)
            .setTitle("Delete permanently?")
            .setMessage("\"" + s.title + "\" will be erased from your phone. This cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                pendingDelete = s
                if (Player.deleteSong(this, s, REQ_DELETE)) {
                    pendingDelete = null
                    afterListChange()
                    Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == REQ_DELETE) {
            val s = pendingDelete
            pendingDelete = null
            if (s != null && res == RESULT_OK) {
                Player.finishDelete(this, s)
                afterListChange()
                Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---------- volume + equalizer ----------
    private fun buildVolumeRoot(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(12), dp(16), dp(8))

        val header = LinearLayout(this)
        header.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = "Mubin Booster"
        title.textSize = 24f
        title.setTextColor(Color.WHITE)
        title.setTypeface(null, Typeface.BOLD)
        header.addView(title, lp(0, WRAP, 1f))
        val gear = IconView(this, Ic.GEAR, ACCENT)
        gear.setOnClickListener { showSettings() }
        header.addView(gear, lp(dp(44), dp(44)))
        root.addView(header)

        val tabs = LinearLayout(this)
        tabVol = tab("Volume") { showTab(0) }
        tabEq = tab("Equalizer") { showTab(1) }
        tabs.addView(tabVol, lp(0, WRAP, 1f))
        tabs.addView(tabEq, lp(0, WRAP, 1f))
        root.addView(tabs)

        val fr = FrameLayout(this)
        volPage = buildVolumePage()
        eqPage = buildEqPage()
        fr.addView(volPage)
        fr.addView(eqPage)
        root.addView(fr, lp(MATCH, 0, 1f))
        showTab(0)
        return root
    }

    private fun tab(label: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = label
        t.textSize = 18f
        t.gravity = Gravity.CENTER
        t.setPadding(0, dp(14), 0, dp(14))
        t.setOnClickListener { onClick() }
        return t
    }

    private fun showTab(i: Int) {
        volPage.visibility = if (i == 0) View.VISIBLE else View.GONE
        eqPage.visibility = if (i == 1) View.VISIBLE else View.GONE
        tabVol.setTextColor(if (i == 0) ACCENT else GRAY)
        tabEq.setTextColor(if (i == 1) ACCENT else GRAY)
    }

    private fun pill(label: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = label
        t.setTextColor(Color.WHITE)
        t.textSize = 15f
        t.gravity = Gravity.CENTER
        t.setPadding(dp(8), dp(14), dp(8), dp(14))
        val g = GradientDrawable()
        g.cornerRadius = dp(28).toFloat()
        g.setColor(CARD)
        t.background = g
        t.setOnClickListener { onClick() }
        return t
    }

    private fun tint(s: SeekBar) {
        s.progressTintList = ColorStateList.valueOf(ACCENT)
        s.thumbTintList = ColorStateList.valueOf(ACCENT)
    }

    private fun buildVolumePage(): View {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        p.gravity = Gravity.CENTER_HORIZONTAL

        knob = KnobView(this)
        knob.onChange = { v -> applyLevel(v) }
        p.addView(knob, lp(dp(260), dp(260)).apply { topMargin = dp(16) })

        seek = TouchSeek(this)
        seek.max = 1000
        tint(seek)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                if (fromUser) applyLevel(v / 1000f)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        p.addView(seek, lp(MATCH, WRAP).apply { topMargin = dp(12) })

        val labels = listOf("Mute" to 0, "30%" to 30, "60%" to 60, "100%" to 100,
            "125%" to 125, "150%" to 150, "175%" to 175, "Max" to -1)
        for (r in 0..1) {
            val row = LinearLayout(this)
            for (k in 0..3) {
                val item = labels[r * 4 + k]
                val pct = item.second
                val b = pill(item.first) { applyLevel(if (pct < 0) 1f else vForPct(pct)) }
                row.addView(b, lp(0, WRAP, 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
            }
            p.addView(row, lp(MATCH, WRAP))
        }

        val warn = TextView(this)
        warn.text = "Loud sound can damage your hearing and speaker"
        warn.setTextColor(GRAY)
        warn.textSize = 12f
        warn.gravity = Gravity.CENTER
        p.addView(warn, lp(MATCH, WRAP).apply { topMargin = dp(12) })
        return p
    }

    private fun col(label: String, k: KnobView): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.addView(k, lp(dp(130), dp(130)))
        val t = TextView(this)
        t.text = label
        t.setTextColor(Color.LTGRAY)
        t.textSize = 14f
        t.gravity = Gravity.CENTER
        c.addView(t)
        return c
    }

    private fun bandLabel(hz: Int): String =
        if (hz >= 1000) String.format("%.1f kHz", hz / 1000.0) else "$hz Hz"

    private fun buildEqPage(): View {
        val sv = ScrollView(this)
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        sv.addView(p)

        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        presetBtn = pill("$presetName  ▼") { showPresets() }
        top.addView(presetBtn, lp(0, WRAP, 1f))
        eqSwitch = Switch(this)
        eqSwitch.setOnCheckedChangeListener { _, on ->
            eqOn = on
            AudioEngine.setEqEnabled(on)
            if (on) applyBands()
            save()
        }
        top.addView(eqSwitch, lp(WRAP, WRAP).apply { leftMargin = dp(12) })
        p.addView(top, lp(MATCH, WRAP).apply { topMargin = dp(12) })

        bassKnob = KnobView(this)
        bassKnob.onChange = { v ->
            bassKnob.centerText = "${(v * 100).roundToInt()}%"
            AudioEngine.setBass((v * 1000).toInt())
            save()
        }
        virtKnob = KnobView(this)
        virtKnob.onChange = { v ->
            virtKnob.centerText = "${(v * 100).roundToInt()}%"
            AudioEngine.setVirt((v * 1000).toInt())
            save()
        }
        val knobs = LinearLayout(this)
        knobs.addView(col("Bass Boost", bassKnob), lp(0, WRAP, 1f))
        knobs.addView(col("Virtualizer", virtKnob), lp(0, WRAP, 1f))
        p.addView(knobs, lp(MATCH, WRAP).apply { topMargin = dp(16) })

        for (i in 0 until AudioEngine.bandCount) {
            val t = TextView(this)
            t.text = bandLabel(AudioEngine.freqs[i])
            t.setTextColor(Color.LTGRAY)
            t.textSize = 13f
            p.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(10) })
            val s = TouchSeek(this)
            s.max = 200
            s.progress = 100
            tint(s)
            s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    bandVals[i] = (v - 100) / 100f
                    if (!eqOn) eqSwitch.isChecked = true
                    AudioEngine.setBand(i, bandVals[i])
                    save()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            bandSeeks.add(s)
            p.addView(s, lp(MATCH, WRAP))
        }
        return sv
    }

    private fun vForPct(pct: Int): Float {
        if (pct <= 100) return pct / 100f * 0.5f
        val db = 20 * log10(pct / 100.0)
        return (0.5 + db / maxDb * 0.5).toFloat().coerceAtMost(1f)
    }

    private fun applyLevel(v: Float) {
        level = v.coerceIn(0f, 1f)
        val sysFrac: Float
        val db: Float
        if (level <= 0.5f) {
            sysFrac = level / 0.5f
            db = 0f
        } else {
            sysFrac = 1f
            db = (level - 0.5f) / 0.5f * maxDb
        }
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, (sysFrac * max).roundToInt(), 0)
        } catch (ex: Exception) {}
        AudioEngine.setBoostDb(db)
        val pct = if (db > 0f) (100 * 10.0.pow(db / 20.0)).roundToInt() else (sysFrac * 100).roundToInt()
        knob.value = level
        knob.centerText = "$pct%"
        knob.subText = if (db > 0f) String.format("+%.1f dB", db) else "System"
        seek.progress = (level * 1000).toInt()
        save()
    }

    private fun applyBands() {
        for (i in bandVals.indices) AudioEngine.setBand(i, bandVals[i])
    }

    private fun refreshEqUi() {
        for (i in bandSeeks.indices) bandSeeks[i].progress = (100 + bandVals[i] * 100).roundToInt()
        bassKnob.centerText = "${(bassKnob.value * 100).roundToInt()}%"
        virtKnob.centerText = "${(virtKnob.value * 100).roundToInt()}%"
        presetBtn.text = "$presetName  ▼"
        eqSwitch.isChecked = eqOn
        AudioEngine.setEqEnabled(eqOn)
        applyBands()
        AudioEngine.setBass((bassKnob.value * 1000).toInt())
        AudioEngine.setVirt((virtKnob.value * 1000).toInt())
    }

    private fun showPresets() {
        val names = Presets.all.map { it.name }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Presets").setItems(names) { _, i ->
            val pr = Presets.all[i]
            bandVals = Presets.resample(pr.bands, bandVals.size)
            bassKnob.value = pr.bass / 1000f
            virtKnob.value = pr.virt / 1000f
            presetName = pr.name
            eqOn = true
            refreshEqUi()
            save()
        }.show()
    }

    private fun showSettings() {
        val mem = prefs.getBoolean("memory", true)
        val items = arrayOf(
            "Maximum boost: ${maxDb.toInt()} dB",
            "Booster memory: " + (if (mem) "ON" else "OFF")
        )
        AlertDialog.Builder(this).setTitle("Settings").setItems(items) { _, i ->
            if (i == 0) {
                val opts = arrayOf("6 dB (safe)", "9 dB", "12 dB (very loud)")
                val vals = floatArrayOf(6f, 9f, 12f)
                AlertDialog.Builder(this).setTitle("Maximum boost").setItems(opts) { _, j ->
                    maxDb = vals[j]
                    prefs.edit().putFloat("maxDb", maxDb).apply()
                    applyLevel(level)
                }.show()
            } else {
                prefs.edit().putBoolean("memory", !mem).apply()
            }
        }.show()
    }

    private fun save() {
        if (!ready) return
        prefs.edit()
            .putFloat("level", level)
            .putBoolean("eqOn", eqOn)
            .putFloat("bass", bassKnob.value)
            .putFloat("virt", virtKnob.value)
            .putString("bands", bandVals.joinToString(","))
            .putString("preset", presetName)
            .apply()
    }

    private fun restoreState() {
        val memory = prefs.getBoolean("memory", true)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        level = if (memory && prefs.contains("level")) prefs.getFloat("level", 0.5f) else cur * 0.5f
        if (memory) {
            eqOn = prefs.getBoolean("eqOn", false)
            val b = prefs.getString("bands", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }
            if (b != null && b.size == bandVals.size) bandVals = b.toFloatArray()
            bassKnob.value = prefs.getFloat("bass", 0f)
            virtKnob.value = prefs.getFloat("virt", 0f)
            presetName = prefs.getString("preset", "Choose preset") ?: "Choose preset"
        }
        applyLevel(level)
        refreshEqUi()
    }

    // ---------- realtime volume sync ----------
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == "level") {
            val v = sp.getFloat("level", level)
            if (Math.abs(v - level) > 0.002f) runOnUiThread { showLevel(v) }
        }
    }

    private val volReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (!ready) return
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val expected = ((if (level <= 0.5f) level / 0.5f else 1f) * max).roundToInt()
            if (cur == expected) return
            var v = level
            if (cur < max) v = cur.toFloat() / max * 0.5f
            else if (level < 0.5f) v = 0.5f
            showLevel(v)
        }
    }

    private fun registerWatchers() {
        if (watching) return
        watching = true
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        val f = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(volReceiver, f, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(volReceiver, f)
        }
    }

    private fun syncFromSystem() {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (cur < max) level = cur.toFloat() / max * 0.5f
        else if (level < 0.5f) level = 0.5f
    }

    private fun showLevel(v: Float) {
        level = v.coerceIn(0f, 1f)
        val db = if (level > 0.5f) (level - 0.5f) / 0.5f * maxDb else 0f
        AudioEngine.setBoostDb(db)
        val sysFrac = if (level <= 0.5f) level / 0.5f else 1f
        val pct = if (db > 0f) (100 * 10.0.pow(db / 20.0)).roundToInt() else (sysFrac * 100).roundToInt()
        knob.value = level
        knob.centerText = "$pct%"
        knob.subText = if (db > 0f) String.format("+%.1f dB", db) else "System"
        seek.progress = (level * 1000).toInt()
        save()
    }

    override fun onResume() {
        super.onResume()
        registerWatchers()
        Player.onChange = { runOnUiThread { refreshMusic() } }
        handler.post(tick)
        if (ready) {
            level = prefs.getFloat("level", level)
            syncFromSystem()
            applyLevel(level)
            refreshMusic()
        }
    }

    override fun onPause() {
        super.onPause()
        Vis.release()
        Player.onChange = null
        handler.removeCallbacks(tick)
        if (watching) {
            watching = false
            try { prefs.unregisterOnSharedPreferenceChangeListener(prefListener) } catch (ex: Exception) {}
            try { unregisterReceiver(volReceiver) } catch (ex: Exception) {}
        }
    }
}
