package com.mubin.volumebooster

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class KeyService : AccessibilityService() {
    private val h = Handler(Looper.getMainLooper())
    private var tracking = false
    private var fired = false
    private var key = 0

    private val longRun = Runnable {
        if (tracking) {
            fired = true
            buzz()
            if (key == KeyEvent.KEYCODE_VOLUME_UP) Player.next(this) else Player.prev(this)
        }
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        h.removeCallbacks(longRun)
        tracking = false
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val k = event.keyCode
        if (k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN) return false

        if (event.action == KeyEvent.ACTION_DOWN) {
            if (tracking && event.repeatCount > 0) return true
            h.removeCallbacks(longRun)
            tracking = false
            if (!Player.isPlaying) return false
            tracking = true
            fired = false
            key = k
            h.postDelayed(longRun, 600)
            return true
        }

        if (event.action == KeyEvent.ACTION_UP) {
            if (!tracking || k != key) return false
            tracking = false
            h.removeCallbacks(longRun)
            if (!fired) {
                try {
                    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    am.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        if (k == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                } catch (e: Exception) {
                }
            }
            return true
        }
        return false
    }
}
