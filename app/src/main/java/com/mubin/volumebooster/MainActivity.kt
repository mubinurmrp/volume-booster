package com.mubin.volumebooster

import android.app.Activity
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private var enhancer: LoudnessEnhancer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val label = TextView(this)
        label.text = "Volume: 100%"
        label.textSize = 28f
        label.gravity = Gravity.CENTER
        val seek = SeekBar(this)
        seek.max = 100
        val toggle = Switch(this)
        toggle.text = "Boost ON/OFF"

        fun updateBoost() {
            val p = seek.progress
            label.text = "Volume: ${100 + p}%"
            try {
                if (enhancer == null) enhancer = LoudnessEnhancer(0)
                enhancer?.setTargetGain(p * 6)
                enhancer?.enabled = toggle.isChecked
            } catch (e: Exception) {
                Toast.makeText(this, "Not supported on this phone", Toast.LENGTH_LONG).show()
            }
        }

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) = updateBoost()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        toggle.setOnCheckedChangeListener { _, _ -> updateBoost() }

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(60, 120, 60, 60)
        layout.addView(label)
        layout.addView(seek)
        layout.addView(toggle)
        setContentView(layout)
    }

    override fun onDestroy() {
        enhancer?.release()
        super.onDestroy()
    }
}
