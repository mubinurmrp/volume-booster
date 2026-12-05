package com.mubin.volumebooster

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import kotlin.math.roundToInt

class BoostService : Service() {
    companion object {
        const val CH = "boost_channel"
        const val A_UP = "com.mubin.volumebooster.UP"
        const val A_DOWN = "com.mubin.volumebooster.DOWN"
        const val A_STOP = "com.mubin.volumebooster.STOP"
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AudioEngine.init()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "Booster", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun action(code: Int, act: String, label: String, icon: Int): Notification.Action {
        val i = Intent(this, BoostService::class.java).setAction(act)
        val pi = PendingIntent.getService(
            this, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, pi).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("booster", MODE_PRIVATE)
        val maxDb = prefs.getFloat("maxDb", 9f)
        var level = prefs.getFloat("level", 0.5f)
        val act = intent?.action

        if (act == A_STOP) {
            Player.stop()
            level = level.coerceAtMost(0.5f)
            prefs.edit().putFloat("level", level).apply()
            AudioEngine.setBoostDb(0f)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val amS = getSystemService(AUDIO_SERVICE) as AudioManager
            val maxS = amS.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val curS = amS.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (curS < maxS) level = curS.toFloat() / maxS * 0.5f
            else if (level < 0.5f) level = 0.5f
        } catch (ex: Exception) {}
        var changed = false
        if (act == A_UP) { level += 0.05f; changed = true }
        if (act == A_DOWN) { level -= 0.05f; changed = true }
        level = level.coerceIn(0f, 1f)

        val db = if (level > 0.5f) (level - 0.5f) / 0.5f * maxDb else 0f
        AudioEngine.setBoostDb(db)

        if (changed) {
            prefs.edit().putFloat("level", level).apply()
            try {
                val am = getSystemService(AUDIO_SERVICE) as AudioManager
                val sys = if (level <= 0.5f) level / 0.5f else 1f
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (sys * max).roundToInt(), 0)
            } catch (ex: Exception) {}
        }

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CH)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("Mubin Booster")
            .setContentText("Booster is running in background")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(action(1, A_DOWN, "Vol -", android.R.drawable.ic_media_previous))
            .addAction(action(2, A_UP, "Vol +", android.R.drawable.ic_media_next))
            .addAction(action(3, A_STOP, "Off", android.R.drawable.ic_menu_close_clear_cancel))
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(1, n)
        }
        return START_STICKY
    }
}
