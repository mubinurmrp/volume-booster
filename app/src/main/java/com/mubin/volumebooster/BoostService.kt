package com.mubin.volumebooster

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import kotlin.math.roundToInt

class BoostService : Service() {
    companion object {
        const val CH = "boost_channel"
        const val A_UP = "com.mubin.volumebooster.UP"
        const val A_DOWN = "com.mubin.volumebooster.DOWN"
        const val A_STOP = "com.mubin.volumebooster.STOP"
        const val A_PLAY = "com.mubin.volumebooster.PLAY"
        const val A_NEXT = "com.mubin.volumebooster.NEXT"
        const val A_PREV = "com.mubin.volumebooster.PREV"
    }

    private var session: MediaSession? = null
    private var art: Bitmap? = null
    private var artId = -2L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AudioEngine.init()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "Music and booster", NotificationManager.IMPORTANCE_LOW)
        )
        val s = MediaSession(this, "MubinPlayer")
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                ensureLibrary()
                if (!Player.isPlaying) Player.toggle(this@BoostService)
            }
            override fun onPause() {
                if (Player.isPlaying) Player.toggle(this@BoostService)
            }
            override fun onSkipToNext() {
                ensureLibrary()
                Player.next(this@BoostService)
            }
            override fun onSkipToPrevious() {
                ensureLibrary()
                Player.prev(this@BoostService)
            }
            override fun onSeekTo(pos: Long) {
                Player.seekTo(pos.toInt())
            }
            override fun onStop() {
                Player.stop()
            }
        })
        s.isActive = true
        session = s
        Player.onState = { refreshNotification() }
    }

    override fun onDestroy() {
        Player.onState = null
        try { session?.release() } catch (ex: Exception) {}
        session = null
        super.onDestroy()
    }

    private fun action(code: Int, act: String, label: String, icon: Int): Notification.Action {
        val i = Intent(this, BoostService::class.java).setAction(act)
        val pi = PendingIntent.getService(
            this, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, pi).build()
    }

    private fun ensureLibrary() {
        if (Player.songs.isNotEmpty()) return
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) Player.load(this)
    }

    private fun updateSession() {
        val s = session ?: return
        val c = Player.current
        val md = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, c?.title ?: "Music Player By Mubin")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, c?.artist ?: "")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, Player.duration.toLong())
            .apply {
                val a = art
                if (a != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, a)
            }
            .build()
        s.setMetadata(md)
        val state = when {
            c == null -> PlaybackState.STATE_STOPPED
            Player.isPlaying -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_STOP
        val speed = if (state == PlaybackState.STATE_PLAYING) 1f else 0f
        s.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, Player.position.toLong(), speed)
                .build()
        )
    }

    private fun buildNotification(): Notification {
        val cur = Player.current
        val curId = cur?.id ?: -1L
        if (curId != artId) {
            art = null
            artId = curId
            if (cur != null && curId >= 0) {
                Art.load(this, cur, 512) { b ->
                    if (artId == cur.id && b != null) {
                        art = b
                        refreshNotification()
                    }
                }
            }
        }
        updateSession()
        val c = Player.current
        val playing = Player.isPlaying
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val playIcon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        return Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(c?.title ?: "Music Player By Mubin")
            .setContentText(
                if (Recorder.recording) "● Recording: " + Recorder.title
                else (c?.artist ?: "Booster is running in background")
            )
            .setContentIntent(open)
            .setLargeIcon(art)
            .setOngoing(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action(1, A_PREV, "Previous", android.R.drawable.ic_media_previous))
            .addAction(action(2, A_PLAY, if (playing) "Pause" else "Play", playIcon))
            .addAction(action(3, A_NEXT, "Next", android.R.drawable.ic_media_next))
            .addAction(action(4, A_DOWN, "Vol -", R.drawable.ic_vol_down))
            .addAction(action(5, A_UP, "Vol +", R.drawable.ic_vol_up))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun refreshNotification() {
        try {
            getSystemService(NotificationManager::class.java).notify(1, buildNotification())
        } catch (ex: Exception) {}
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

        when (act) {
            A_PLAY -> { ensureLibrary(); Player.toggle(this) }
            A_NEXT -> { ensureLibrary(); Player.next(this) }
            A_PREV -> { ensureLibrary(); Player.prev(this) }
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

        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(1, n)
        }
        return START_STICKY
    }
}
