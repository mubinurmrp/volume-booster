package com.mubin.volumebooster

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as XPlayer
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.util.concurrent.Executors

data class Song(val id: Long, val title: String, val artist: String, val uri: Uri)

object Art {
    private val cache = LruCache<String, Bitmap>(60)
    private val pool = Executors.newFixedThreadPool(2)
    private val ui = Handler(Looper.getMainLooper())

    fun load(ctx: Context, s: Song, px: Int, cb: (Bitmap?) -> Unit) {
        if (s.id < 0) { cb(null); return }
        val key = s.id.toString() + "_" + px
        val hit = cache.get(key)
        if (hit != null) { cb(hit); return }
        if (Build.VERSION.SDK_INT < 29) { cb(null); return }
        val app = ctx.applicationContext
        pool.execute {
            val r: Bitmap? = try {
                app.contentResolver.loadThumbnail(s.uri, Size(px, px), null)
            } catch (e: Exception) { null }
            if (r != null) cache.put(key, r)
            ui.post { cb(r) }
        }
    }
}

object Player {
    var songs: List<Song> = emptyList()
    var queue: List<Song> = emptyList()
    var radio: List<Song> = emptyList()
    var radioMode = false
    var streamSong: Song? = null
    var hiddenCount = 0
    var currentId = -1L
    var shuffle = false
    var repeat = 0
    var onChange: (() -> Unit)? = null
    var onState: (() -> Unit)? = null

    private fun notifyChange() {
        onChange?.invoke()
        onState?.invoke()
    }

    private var mp: MediaPlayer? = null
    private var exo: ExoPlayer? = null

    private fun list(): List<Song> =
        if (radioMode) radio else if (queue.isEmpty()) songs else queue

    private fun exoPlaying(): Boolean {
        val e = exo ?: return false
        return try {
            e.playWhenReady &&
                e.playbackState != XPlayer.STATE_IDLE &&
                e.playbackState != XPlayer.STATE_ENDED
        } catch (ex: Exception) { false }
    }

    val audioSession: Int
        get() = try {
            if (radioMode) (exo?.audioSessionId ?: 0) else (mp?.audioSessionId ?: 0)
        } catch (e: Exception) { 0 }

    val index: Int get() = list().indexOfFirst { it.id == currentId }
    val current: Song?
        get() = if (radioMode) streamSong else songs.firstOrNull { it.id == currentId }
    val isPlaying: Boolean
        get() = if (radioMode) exoPlaying()
        else try { mp?.isPlaying == true } catch (e: Exception) { false }
    val position: Int
        get() = if (radioMode) 0
        else try { mp?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    val duration: Int
        get() = if (radioMode) 0
        else try { mp?.duration ?: 0 } catch (e: Exception) { 0 }

    private fun prefs(c: Context) = c.getSharedPreferences("library", Context.MODE_PRIVATE)
    private fun hiddenIds(c: Context): Set<String> = prefs(c).getStringSet("hidden", emptySet()) ?: emptySet()

    fun load(ctx: Context) {
        val hidden = hiddenIds(ctx)
        val list = ArrayList<Song>()
        var hc = 0
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST
        )
        val sel = MediaStore.Audio.Media.IS_MUSIC + " != 0"
        try {
            ctx.contentResolver.query(uri, proj, sel, null, MediaStore.Audio.Media.TITLE + " ASC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    if (hidden.contains(id.toString())) { hc++; continue }
                    val a = c.getString(2)
                    val artist = if (a == null || a == "<unknown>") "Unknown artist" else a
                    list.add(Song(id, c.getString(1) ?: "Unknown", artist,
                        ContentUris.withAppendedId(uri, id)))
                }
            }
        } catch (e: Exception) {}
        songs = list
        hiddenCount = hc
    }

    private fun afterListChange(c: Context, id: Long) {
        if (id == currentId) { stop(); currentId = -1L }
        load(c)
        queue = queue.filter { q -> songs.any { it.id == q.id } }
    }

    fun hide(c: Context, id: Long) {
        val set = HashSet<String>(hiddenIds(c))
        set.add(id.toString())
        prefs(c).edit().putStringSet("hidden", set).apply()
        afterListChange(c, id)
    }

    fun unhideAll(c: Context) {
        prefs(c).edit().remove("hidden").apply()
        load(c)
    }

    fun deleteSong(act: Activity, s: Song, req: Int): Boolean {
        val cr = act.contentResolver
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val pi = MediaStore.createDeleteRequest(cr, listOf(s.uri))
                act.startIntentSenderForResult(pi.intentSender, req, null, 0, 0, 0)
                return false
            }
            val n = cr.delete(s.uri, null, null)
            if (n > 0) { afterListChange(act, s.id); return true }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException) {
                try {
                    act.startIntentSenderForResult(e.userAction.actionIntent.intentSender, req, null, 0, 0, 0)
                    return false
                } catch (x: Exception) {}
            }
        } catch (e: Exception) {}
        Toast.makeText(act, "Could not delete this file", Toast.LENGTH_LONG).show()
        return false
    }

    fun finishDelete(c: Context, s: Song) {
        if (Build.VERSION.SDK_INT == 29) {
            try { c.contentResolver.delete(s.uri, null, null) } catch (e: Exception) {}
        }
        afterListChange(c, s.id)
    }

    fun playLocal(ctx: Context, i: Int) {
        radioMode = false
        queue = emptyList()
        playAt(ctx, i)
    }

    fun playLocalFrom(ctx: Context, l: List<Song>, i: Int) {
        radioMode = false
        queue = l
        playAt(ctx, i)
    }

    fun playStation(ctx: Context, i: Int) {
        radioMode = true
        playAt(ctx, i)
    }

    private fun releaseAll() {
        try { mp?.release() } catch (e: Exception) {}
        mp = null
        try { exo?.release() } catch (e: Exception) {}
        exo = null
    }

    fun playAt(ctx: Context, i: Int) {
        val l = list()
        if (l.isEmpty()) return
        val idx = ((i % l.size) + l.size) % l.size
        val s = l[idx]
        val app = ctx.applicationContext
        releaseAll()
        currentId = s.id
        if (radioMode) {
            streamSong = s
            try {
                val factory = DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setUserAgent("MubinMusicPlayer/1.0")
                    .setConnectTimeoutMs(10000)
                    .setReadTimeoutMs(15000)
                val e = ExoPlayer.Builder(app)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
                    .build()
                e.setAudioAttributes(
                    androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    false
                )
                e.setWakeMode(C.WAKE_MODE_NETWORK)
                e.addListener(object : XPlayer.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        notifyChange()
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        streamFailed(app, error.errorCodeName)
                    }
                })
                e.setMediaItem(MediaItem.fromUri(s.uri))
                e.prepare()
                e.playWhenReady = true
                exo = e
            } catch (ex: Exception) {
                streamFailed(app, ex.javaClass.simpleName)
            }
        } else {
            try {
                val m = MediaPlayer()
                m.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                m.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
                m.setDataSource(app, s.uri)
                m.setOnCompletionListener { onEnd(app) }
                m.prepare()
                m.start()
                mp = m
            } catch (e: Exception) {
                mp = null
            }
        }
        notifyChange()
    }

    private fun streamFailed(app: Context, why: String) {
        try { exo?.release() } catch (e: Exception) {}
        exo = null
        Toast.makeText(app, "Station not available (" + why + ")", Toast.LENGTH_LONG).show()
        notifyChange()
    }

    private fun onEnd(app: Context) {
        val l = list()
        val i = index
        when {
            repeat == 2 -> playAt(app, i)
            shuffle && l.size > 1 -> next(app)
            i >= 0 && i < l.size - 1 -> playAt(app, i + 1)
            repeat == 1 -> playAt(app, 0)
            else -> notifyChange()
        }
    }

    fun toggle(ctx: Context) {
        if (radioMode) {
            val e = exo
            if (e == null) {
                if (list().isNotEmpty()) playAt(ctx, if (index < 0) 0 else index)
                return
            }
            try { e.playWhenReady = !e.playWhenReady } catch (ex: Exception) {}
            notifyChange()
            return
        }
        val m = mp
        if (m == null) {
            if (list().isNotEmpty()) playAt(ctx, if (index < 0) 0 else index)
            return
        }
        try { if (m.isPlaying) m.pause() else m.start() } catch (e: Exception) {}
        notifyChange()
    }

    fun next(ctx: Context) {
        val l = list()
        if (l.isEmpty()) return
        val i = index
        if (shuffle && l.size > 1) {
            var r = i
            while (r == i) r = (Math.random() * l.size).toInt()
            playAt(ctx, r)
        } else playAt(ctx, i + 1)
    }

    fun prev(ctx: Context) {
        if (!radioMode && position > 3000) { seekTo(0); return }
        playAt(ctx, index - 1)
    }

    fun seekTo(ms: Int) {
        if (radioMode) return
        try { mp?.seekTo(ms) } catch (e: Exception) {}
    }

    fun stop() {
        releaseAll()
        notifyChange()
    }
}
