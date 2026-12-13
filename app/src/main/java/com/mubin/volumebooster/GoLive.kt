package com.mubin.volumebooster

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class GoLivePanel(private val act: Activity, private val onClose: () -> Unit) : FrameLayout(act) {
    private val ACCENT = 0xFF00E5FF.toInt()
    private val ACCENT2 = 0xFF7C4DFF.toInt()
    private val RED = 0xFFFF4D79.toInt()
    private val CARD = 0xFF182233.toInt()
    private val FIELD = 0xFF22304A.toInt()
    private val GRAY = 0xFF8FA3B5.toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun dp(x: Int): Int = (x * resources.displayMetrics.density).toInt()
    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

    private val fName = EditText(act)
    private val fHost = EditText(act)
    private val fPort = EditText(act)
    private val fMount = EditText(act)
    private val fUser = EditText(act)
    private val fPass = EditText(act)
    private val swTls = Switch(act)
    private val swDuck = Switch(act)
    private val swMon = Switch(act)
    private lateinit var statusV: TextView
    private lateinit var detailV: TextView
    private lateinit var levelBar: ProgressBar
    private lateinit var goBtn: TextView
    private lateinit var micBtn: TextView
    private lateinit var qualBtn: TextView
    private lateinit var playIcon: IconView
    private lateinit var trackV: TextView
    private lateinit var linkV: TextView
    private var kbps = 64
    private var attached = false
    private var lastLive = false
    private var lastMic = true

    private val loop = object : Runnable {
        override fun run() {
            if (!attached) return
            if (isShown) refresh()
            postDelayed(this, 200)
        }
    }

    init {
        build()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        post(loop)
    }

    override fun onDetachedFromWindow() {
        attached = false
        removeCallbacks(loop)
        super.onDetachedFromWindow()
    }

    private fun toast(m: String) {
        Toast.makeText(act, m, Toast.LENGTH_LONG).show()
    }

    // ---------- small helpers ----------
    private fun card(): LinearLayout {
        val c = LinearLayout(act)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(16), dp(14), dp(16), dp(14))
        c.background = grad(CARD, CARD, dp(20).toFloat())
        return c
    }

    private fun title(t: String): TextView {
        val v = TextView(act)
        v.text = t
        v.textSize = 15f
        v.setTextColor(Color.WHITE)
        v.setTypeface(null, Typeface.BOLD)
        return v
    }

    private fun small(t: String): TextView {
        val v = TextView(act)
        v.text = t
        v.textSize = 12f
        v.setTextColor(GRAY)
        return v
    }

    private fun styleChip(t: TextView, active: Boolean) {
        t.setTextColor(if (active) Color.BLACK else Color.WHITE)
        t.background = if (active) grad(ACCENT, ACCENT2, dp(20).toFloat()) else grad(FIELD, FIELD, dp(20).toFloat())
    }

    private fun chip(label: String, on: () -> Unit): TextView {
        val t = TextView(act)
        t.text = label
        t.textSize = 14f
        t.setPadding(dp(16), dp(8), dp(16), dp(8))
        t.setOnClickListener { on() }
        styleChip(t, false)
        return t
    }

    private fun styleField(e: EditText, hint: String) {
        e.hint = hint
        e.setHintTextColor(GRAY)
        e.setTextColor(Color.WHITE)
        e.textSize = 15f
        e.setSingleLine(true)
        e.background = grad(FIELD, FIELD, dp(14).toFloat())
        e.setPadding(dp(14), dp(10), dp(14), dp(10))
    }

    private fun seek(max: Int, progress: Int, onChange: (Int) -> Unit): SeekBar {
        val s = SeekBar(act)
        s.max = max
        s.progress = progress
        s.progressTintList = ColorStateList.valueOf(ACCENT)
        s.thumbTintList = ColorStateList.valueOf(ACCENT)
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                if (fromUser) onChange(v)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        return s
    }

    private fun addTo(parent: LinearLayout, v: View, top: Int) {
        parent.addView(v, lp(MATCH, WRAP).apply { topMargin = dp(top) })
    }

    // ---------- build ----------
    private fun build() {
        background = grad(0xFF1A1040.toInt(), 0xFF0A0F18.toInt(), 0f, GradientDrawable.Orientation.TOP_BOTTOM)
        isClickable = true
        val sv = ScrollView(act)
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(40), dp(20), dp(40))
        sv.addView(col)
        addView(sv, FrameLayout.LayoutParams(MATCH, MATCH))

        val saved = LiveStore.load(act)
        kbps = saved.kbps

        // header
        val top = LinearLayout(act)
        top.gravity = Gravity.CENTER_VERTICAL
        val down = IconView(act, Ic.DOWN, Color.WHITE)
        down.setOnClickListener {
            saveFields()
            onClose()
        }
        top.addView(down, lp(dp(44), dp(44)))
        val tt = TextView(act)
        tt.text = "Go Live"
        tt.textSize = 24f
        tt.setTextColor(Color.WHITE)
        tt.setTypeface(null, Typeface.BOLD)
        top.addView(tt, lp(0, WRAP, 1f))
        col.addView(top)

        // status
        val sc = card()
        statusV = TextView(act)
        statusV.textSize = 30f
        statusV.setTypeface(null, Typeface.BOLD)
        statusV.gravity = Gravity.CENTER
        detailV = TextView(act)
        detailV.textSize = 13f
        detailV.setTextColor(GRAY)
        detailV.gravity = Gravity.CENTER
        levelBar = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal)
        levelBar.isIndeterminate = false
        levelBar.max = 100
        levelBar.progressTintList = ColorStateList.valueOf(ACCENT)
        sc.addView(statusV, lp(MATCH, WRAP))
        sc.addView(detailV, lp(MATCH, WRAP))
        sc.addView(levelBar, lp(MATCH, dp(10)).apply { topMargin = dp(12) })
        sc.addView(small("Mic level"), lp(MATCH, WRAP).apply { topMargin = dp(2) })
        addTo(col, sc, 14)

        // go button
        goBtn = TextView(act)
        goBtn.textSize = 18f
        goBtn.setTextColor(Color.WHITE)
        goBtn.setTypeface(null, Typeface.BOLD)
        goBtn.gravity = Gravity.CENTER
        goBtn.setPadding(0, dp(16), 0, dp(16))
        goBtn.background = grad(0xFFFF4D79.toInt(), 0xFFFF8A4D.toInt(), dp(30).toFloat())
        goBtn.text = "GO LIVE"
        goBtn.setOnClickListener { toggleLive() }
        addTo(col, goBtn, 14)

        // mic and music
        val cc = card()
        cc.addView(title("Talk and play songs"))
        micBtn = chip("Mic ON") { Broadcaster.micOn = !Broadcaster.micOn }
        styleChip(micBtn, true)
        cc.addView(micBtn, lp(WRAP, WRAP).apply { topMargin = dp(10) })
        addTo(cc, small("Mic volume"), 10)
        cc.addView(seek(200, (Broadcaster.micGain * 100).toInt()) { Broadcaster.micGain = it / 100f }, lp(MATCH, WRAP))
        addTo(cc, small("Music volume"), 6)
        cc.addView(seek(100, (Broadcaster.musicGain * 100).toInt()) { Broadcaster.musicGain = it / 100f }, lp(MATCH, WRAP))

        val mrow = LinearLayout(act)
        mrow.gravity = Gravity.CENTER
        val prev = IconView(act, Ic.PREV, Color.WHITE)
        prev.setOnClickListener {
            if (listReady()) Broadcaster.prevTrack()
        }
        playIcon = IconView(act, Ic.PLAY, Color.WHITE)
        playIcon.setOnClickListener {
            if (listReady()) Broadcaster.toggleMusic()
        }
        val next = IconView(act, Ic.NEXT, Color.WHITE)
        next.setOnClickListener {
            if (listReady()) Broadcaster.nextTrack()
        }
        mrow.addView(prev, lp(dp(52), dp(52)))
        mrow.addView(playIcon, lp(dp(60), dp(60)))
        mrow.addView(next, lp(dp(52), dp(52)))
        addTo(cc, mrow, 10)
        trackV = TextView(act)
        trackV.textSize = 14f
        trackV.setTextColor(Color.WHITE)
        trackV.gravity = Gravity.CENTER
        trackV.maxLines = 1
        trackV.ellipsize = android.text.TextUtils.TruncateAt.END
        addTo(cc, trackV, 2)
        val pick = chip("Choose a song") { chooseSong() }
        cc.addView(pick, lp(WRAP, WRAP).apply { topMargin = dp(10); gravity = Gravity.CENTER_HORIZONTAL })

        swDuck.text = "Lower the music when I talk"
        swDuck.setTextColor(Color.WHITE)
        swDuck.isChecked = Broadcaster.duck
        swDuck.setOnCheckedChangeListener { _, on -> Broadcaster.duck = on }
        addTo(cc, swDuck, 12)
        swMon.text = "Hear the music on this phone (use earphones)"
        swMon.setTextColor(Color.WHITE)
        swMon.isChecked = Broadcaster.monitor
        swMon.setOnCheckedChangeListener { _, on -> Broadcaster.monitor = on }
        addTo(cc, swMon, 8)
        addTo(col, cc, 14)

        // server settings
        val srv = card()
        srv.addView(title("Server details"))
        srv.addView(small("Copy these from your Caster.fm dashboard (Streaming Server box). Start the server there first."),
            lp(MATCH, WRAP).apply { topMargin = dp(4) })
        styleField(fName, "Channel name")
        styleField(fHost, "Server address")
        styleField(fPort, "Port")
        styleField(fMount, "Mount point (example: /stream)")
        styleField(fUser, "Username (usually: source)")
        styleField(fPass, "Password")
        fPort.inputType = InputType.TYPE_CLASS_NUMBER
        fPass.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        fName.setText(saved.name)
        fHost.setText(saved.host)
        fPort.setText(saved.port.toString())
        fMount.setText(saved.mount)
        fUser.setText(saved.user)
        fPass.setText(saved.pass)
        addTo(srv, fName, 10)
        addTo(srv, fHost, 8)
        addTo(srv, fPort, 8)
        addTo(srv, fMount, 8)
        addTo(srv, fUser, 8)
        addTo(srv, fPass, 8)
        qualBtn = chip("") {
            kbps = when (kbps) {
                48 -> 64
                64 -> 96
                else -> 48
            }
            qualBtn.text = "Quality: " + kbps + " kbps (tap to change)"
        }
        qualBtn.text = "Quality: " + kbps + " kbps (tap to change)"
        srv.addView(qualBtn, lp(WRAP, WRAP).apply { topMargin = dp(12) })
        swTls.text = "Secure connection (TLS)"
        swTls.setTextColor(Color.WHITE)
        swTls.isChecked = saved.tls
        addTo(srv, swTls, 10)
        addTo(col, srv, 14)

        // listener link
        val lc = card()
        lc.addView(title("Your listen link"))
        linkV = TextView(act)
        linkV.textSize = 13f
        linkV.setTextColor(ACCENT)
        linkV.setTextIsSelectable(true)
        addTo(lc, linkV, 6)
        addTo(lc, small("If the Caster.fm dashboard shows a different listening link, use that one instead."), 4)
        val lrow = LinearLayout(act)
        lrow.addView(chip("Copy") { copyLink() }, lp(WRAP, WRAP).apply { rightMargin = dp(8) })
        lrow.addView(chip("Add to Favorites") { addLinkToFav() }, lp(WRAP, WRAP))
        addTo(lc, lrow, 10)
        addTo(col, lc, 14)

        val note = small("Only play music you own or are allowed to broadcast. Listeners hear you after a delay of 10 to 30 seconds. You cannot hear your own voice on this phone.")
        addTo(col, note, 14)
    }

    // ---------- config ----------
    private fun hostOnly(): String {
        var host = fHost.text.toString().trim()
        host = host.removePrefix("https://").removePrefix("http://")
        val slash = host.indexOf('/')
        if (slash >= 0) host = host.substring(0, slash)
        val colon = host.lastIndexOf(':')
        if (colon > 0 && host.substring(colon + 1).toIntOrNull() != null) host = host.substring(0, colon)
        return host
    }

    private fun portValue(): Int {
        var port = fPort.text.toString().trim().toIntOrNull() ?: 0
        var host = fHost.text.toString().trim().removePrefix("https://").removePrefix("http://")
        val slash = host.indexOf('/')
        if (slash >= 0) host = host.substring(0, slash)
        val colon = host.lastIndexOf(':')
        if (colon > 0) {
            val p2 = host.substring(colon + 1).toIntOrNull()
            if (p2 != null && port == 0) port = p2
        }
        return port
    }

    private fun mountValue(): String {
        var m = fMount.text.toString().trim()
        if (m.isNotEmpty() && !m.startsWith("/")) m = "/" + m
        return m
    }

    private fun currentConfig(): LiveConfig {
        val user = fUser.text.toString().trim().ifEmpty { "source" }
        val name = fName.text.toString().trim().ifEmpty { "My channel" }
        return LiveConfig(name, hostOnly(), portValue(), mountValue(), user, fPass.text.toString(), kbps, swTls.isChecked)
    }

    private fun saveFields() {
        LiveStore.save(act, currentConfig())
    }

    private fun readCfg(): LiveConfig? {
        val c = currentConfig()
        if (c.host.isEmpty()) {
            toast("Enter the server address")
            return null
        }
        if (c.port <= 0 || c.port > 65535) {
            toast("Enter the port number")
            return null
        }
        if (c.mount.isEmpty()) {
            toast("Enter the mount point")
            return null
        }
        if (c.pass.isEmpty()) {
            toast("Enter the password")
            return null
        }
        return c
    }

    private fun listenLink(): String {
        val c = currentConfig()
        if (c.host.isEmpty() || c.mount.isEmpty() || c.port <= 0) return "Fill in the server details to see your link"
        return (if (c.tls) "https://" else "http://") + c.host + ":" + c.port + c.mount
    }

    private fun copyLink() {
        val link = listenLink()
        if (!link.startsWith("http")) {
            toast("Fill in the server details first")
            return
        }
        val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("listen link", link))
        toast("Link copied")
    }

    private fun addLinkToFav() {
        val link = listenLink()
        if (!link.startsWith("http")) {
            toast("Fill in the server details first")
            return
        }
        val id = -(Math.abs(link.hashCode().toLong()) + 1L)
        val st = Song(id, currentConfig().name, "My channel", Uri.parse(link))
        if (!Favs.isFav(act, id)) Favs.toggle(act, st)
        toast("Added to Favorites in the Radio tab")
    }

    // ---------- music ----------
    private fun listReady(): Boolean {
        if (Broadcaster.musicList.isEmpty()) Broadcaster.musicList = Player.songs
        if (Broadcaster.musicList.isEmpty()) {
            toast("No songs found on this phone")
            return false
        }
        return true
    }

    private fun chooseSong() {
        val l = Player.songs
        if (l.isEmpty()) {
            toast("No songs found on this phone")
            return
        }
        Broadcaster.musicList = l
        val names = Array(l.size) { l[it].title }
        AlertDialog.Builder(act).setTitle("Choose a song").setItems(names) { _, i ->
            Broadcaster.playSong(i)
        }.show()
    }

    // ---------- go live ----------
    private fun toggleLive() {
        if (Broadcaster.live) {
            Broadcaster.stop()
            act.stopService(Intent(act, LiveService::class.java))
            return
        }
        val cfg = readCfg() ?: return
        if (!Vis.hasPerm(act)) {
            toast("Allow the microphone, then tap GO LIVE again")
            act.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 4)
            return
        }
        LiveStore.save(act, cfg)
        if (Player.isPlaying) Player.toggle(act)
        if (Broadcaster.musicList.isEmpty()) Broadcaster.musicList = Player.songs
        act.startForegroundService(Intent(act, LiveService::class.java).setAction(LiveService.A_START))
    }

    // ---------- refresh ----------
    fun refresh() {
        val live = Broadcaster.live
        if (live && Broadcaster.connected) {
            val t = ((System.currentTimeMillis() - Broadcaster.startedAt) / 1000).toInt()
            statusV.text = "● LIVE  " + String.format("%d:%02d:%02d", t / 3600, (t % 3600) / 60, t % 60)
            statusV.setTextColor(RED)
        } else if (live) {
            statusV.text = Broadcaster.status
            statusV.setTextColor(ACCENT)
        } else {
            statusV.text = if (Broadcaster.lastError.isEmpty()) "OFFLINE" else "STOPPED"
            statusV.setTextColor(GRAY)
        }
        detailV.text = when {
            !live && Broadcaster.lastError.isNotEmpty() -> Broadcaster.lastError
            live -> Broadcaster.status + "  ·  " + kbps + " kbps"
            else -> "Not broadcasting"
        }
        levelBar.progress = (Broadcaster.micLevel * 100).toInt()
        if (live != lastLive) {
            lastLive = live
            goBtn.text = if (live) "STOP BROADCAST" else "GO LIVE"
            goBtn.background = if (live) grad(0xFF3A4660.toInt(), 0xFF2A3550.toInt(), dp(30).toFloat())
            else grad(0xFFFF4D79.toInt(), 0xFFFF8A4D.toInt(), dp(30).toFloat())
        }
        if (Broadcaster.micOn != lastMic) {
            lastMic = Broadcaster.micOn
            micBtn.text = if (lastMic) "Mic ON" else "Mic OFF"
            styleChip(micBtn, lastMic)
        }
        playIcon.update(if (Broadcaster.musicPlaying) Ic.PAUSE else Ic.PLAY, Color.WHITE)
        trackV.text = if (Broadcaster.trackTitle.isEmpty()) "No song selected" else Broadcaster.trackTitle
        linkV.text = listenLink()
    }
}
