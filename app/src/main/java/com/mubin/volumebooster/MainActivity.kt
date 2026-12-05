package com.mubin.volumebooster

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val BG = 0xFF0E141B.toInt()
    private val CARD = 0xFF1B2733.toInt()
    private val ACCENT = 0xFF00E5FF.toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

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

    private fun dp(x: Int): Int = (x * resources.displayMetrics.density).toInt()
    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        prefs = getSharedPreferences("booster", MODE_PRIVATE)
        AudioEngine.init()
        bandVals = FloatArray(AudioEngine.bandCount)
        maxDb = prefs.getFloat("maxDb", 9f)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        buildUi()
        restoreState()
        startBoost()
        ready = true
        if (!AudioEngine.supported) {
            Toast.makeText(this, "Boost is not supported on this phone", Toast.LENGTH_LONG).show()
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BG)
        root.setPadding(dp(16), dp(36), dp(16), dp(16))

        val header = LinearLayout(this)
        header.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = "Mubin Booster"
        title.textSize = 24f
        title.setTextColor(Color.WHITE)
        title.setTypeface(null, Typeface.BOLD)
        header.addView(title, lp(0, WRAP, 1f))
        val gear = TextView(this)
        gear.text = "⚙"
        gear.textSize = 28f
        gear.setTextColor(ACCENT)
        gear.setOnClickListener { showSettings() }
        val music = TextView(this)
        music.text = "♫"
        music.textSize = 28f
        music.setTextColor(ACCENT)
        music.setPadding(0, 0, dp(16), 0)
        music.setOnClickListener {
            startActivity(android.content.Intent(this, MusicActivity::class.java))
        }
        header.addView(music)
        header.addView(gear)
        root.addView(header)

        val tabs = LinearLayout(this)
        tabVol = tab("Volume") { showTab(0) }
        tabEq = tab("Equalizer") { showTab(1) }
        tabs.addView(tabVol, lp(0, WRAP, 1f))
        tabs.addView(tabEq, lp(0, WRAP, 1f))
        root.addView(tabs)

        val frame = FrameLayout(this)
        volPage = buildVolumePage()
        eqPage = buildEqPage()
        frame.addView(volPage)
        frame.addView(eqPage)
        root.addView(frame, lp(MATCH, 0, 1f))
        setContentView(root)
        showTab(0)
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
        tabVol.setTextColor(if (i == 0) ACCENT else Color.GRAY)
        tabEq.setTextColor(if (i == 1) ACCENT else Color.GRAY)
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

        seek = SeekBar(this)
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
        warn.setTextColor(Color.GRAY)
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
            val s = SeekBar(this)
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

    private fun startBoost() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        try {
            startForegroundService(android.content.Intent(this, BoostService::class.java))
        } catch (ex: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        registerWatchers()
        if (ready) {
            level = prefs.getFloat("level", level)
            syncFromSystem()
            applyLevel(level)
        }
    }

    private var watching = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == "level") {
            val v = sp.getFloat("level", level)
            if (Math.abs(v - level) > 0.002f) runOnUiThread { showLevel(v) }
        }
    }

    private val volReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context?, i: android.content.Intent?) {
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
        val f = android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(volReceiver, f, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(volReceiver, f)
        }
    }

    override fun onPause() {
        super.onPause()
        if (watching) {
            watching = false
            try { prefs.unregisterOnSharedPreferenceChangeListener(prefListener) } catch (ex: Exception) {}
            try { unregisterReceiver(volReceiver) } catch (ex: Exception) {}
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
}
