package com.mubin.volumebooster

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

class LiveService : Service() {
    companion object {
        const val CH = "live_channel"
        const val A_START = "com.mubin.volumebooster.LIVE_START"
        const val A_STOP = "com.mubin.volumebooster.LIVE_STOP"
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "Live broadcast", NotificationManager.IMPORTANCE_LOW)
        )
        Broadcaster.onStatus = { refresh() }
    }

    override fun onDestroy() {
        Broadcaster.onStatus = null
        Broadcaster.stop()
        super.onDestroy()
    }

    private fun build(): Notification {
        val open = PendingIntent.getActivity(
            this, 10, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 11, Intent(this, LiveService::class.java).setAction(A_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (Broadcaster.connected) "● LIVE on air" else "Going live..."
        return Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(Broadcaster.status)
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Stop",
                    stop
                ).build()
            )
            .build()
    }

    private fun refresh() {
        if (!Broadcaster.live) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        try {
            getSystemService(NotificationManager::class.java).notify(2, build())
        } catch (e: Exception) {
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == A_STOP) {
            Broadcaster.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val n = build()
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(2, n)
        }
        Broadcaster.start(this, LiveStore.load(this))
        return START_NOT_STICKY
    }
}
