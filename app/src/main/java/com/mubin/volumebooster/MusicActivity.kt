package com.mubin.volumebooster

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.content.res.ColorStateList
import android.widget.*

class MusicActivity : Activity() {
    private val BG = 0xFF0E141B.toInt()
    private val CARD = 0xFF1B2733.toInt()
    private val ACCENT = 0xFF00E5FF.toInt()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var titleView: TextView
    private lateinit var timeView: TextView
    private lateinit var seek: SeekBar
    private lateinit var playBtn: TextView
    private val names = ArrayList<String>()
    private var dragging = false

    private fun dp(x: Int): Int = (x * resources.displayMetrics.density).toInt()

    private fun fmt(ms: Int): String {
        val s = ms / 1000
        return String.format("%d:%02d", s / 60, s % 60)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!dragging) {
                val d = Player.duration
                seek.max = if (d > 0) d else 1
                seek.progress = Player.position
                timeView.text = fmt(Player.position) + " / " + fmt(d)
            }
            handler.postDelayed(this, 500)
        }
    }

    private fun btn(label: String, size: Float, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = label
        t.textSize = size
        t.setTextColor(ACCENT)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(20), dp(8), dp(20), dp(8))
        t.setOnClickListener { onClick() }
        return t
    }

    private fun ensureService() {
        try { startForegroundService(Intent(this, BoostService::class.java)) } catch (e: Exception) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BG)
        root.setPadding(dp(16), dp(36), dp(16), dp(12))

        val header = LinearLayout(this)
        header.gravity = Gravity.CENTER_VERTICAL
        val back = TextView(this)
        back.text = "←"
        back.textSize = 28f
        back.setTextColor(ACCENT)
        back.setPadding(0, 0, dp(16), 0)
        back.setOnClickListener { finish() }
        header.addView(back)
        val title = TextView(this)
        title.text = "Music"
        title.textSize = 24f
        title.setTextColor(Color.WHITE)
        title.setTypeface(null, Typeface.BOLD)
        header.addView(title)
        root.addView(header)

        adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, names) {
            override fun getView(pos: Int, cv: View?, parent: ViewGroup): View {
                val v = super.getView(pos, cv, parent) as TextView
                v.setTextColor(if (pos == Player.index) ACCENT else Color.WHITE)
                v.textSize = 15f
                return v
            }
        }
        val list = ListView(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ ->
            if (Player.songs.isNotEmpty()) {
                ensureService()
                Player.play(this, pos)
            }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.VERTICAL
        bar.setBackgroundColor(CARD)
        bar.setPadding(dp(12), dp(10), dp(12), dp(10))

        titleView = TextView(this)
        titleView.setTextColor(Color.WHITE)
        titleView.textSize = 15f
        titleView.maxLines = 1
        titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        bar.addView(titleView)

        seek = SeekBar(this)
        seek.progressTintList = ColorStateList.valueOf(ACCENT)
        seek.thumbTintList = ColorStateList.valueOf(ACCENT)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {}
            override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
            override fun onStopTrackingTouch(s: SeekBar?) {
                dragging = false
                Player.seekTo(seek.progress)
            }
        })
        bar.addView(seek)

        timeView = TextView(this)
        timeView.setTextColor(Color.GRAY)
        timeView.textSize = 12f
        timeView.gravity = Gravity.CENTER
        bar.addView(timeView)

        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER
        row.addView(btn("⏮", 30f) { ensureService(); Player.prev(this) })
        playBtn = btn("▶", 36f) { ensureService(); Player.toggle(this) }
        row.addView(playBtn)
        row.addView(btn("⏭", 30f) { ensureService(); Player.next(this) })
        bar.addView(row)

        root.addView(bar)
        setContentView(root)

        if (checkSelfPermission(perm()) == PackageManager.PERMISSION_GRANTED) {
            loadSongs()
        } else {
            requestPermissions(arrayOf(perm()), 2)
        }
    }

    private fun perm(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        if (code == 2) {
            if (r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) loadSongs()
            else Toast.makeText(this, "Allow music access to see your songs", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadSongs() {
        if (Player.songs.isEmpty()) Player.load(this)
        names.clear()
        for (s in Player.songs) names.add(s.title + "\n" + s.artist)
        if (names.isEmpty()) names.add("No songs found")
        adapter.notifyDataSetChanged()
    }

    private fun refresh() {
        val c = Player.current
        titleView.text = if (c != null) c.title + " - " + c.artist else "Tap a song to play"
        playBtn.text = if (Player.isPlaying) "⏸" else "▶"
        adapter.notifyDataSetChanged()
    }

    override fun onResume() {
        super.onResume()
        Player.onChange = { runOnUiThread { refresh() } }
        refresh()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        Player.onChange = null
        handler.removeCallbacks(tick)
    }
}
