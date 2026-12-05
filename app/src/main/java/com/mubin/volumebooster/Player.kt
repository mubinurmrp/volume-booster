package com.mubin.volumebooster

import android.content.ContentUris
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import android.provider.MediaStore

data class Song(val id: Long, val title: String, val artist: String, val uri: Uri)

object Player {
    var songs: List<Song> = emptyList()
    var index = -1
    private var mp: MediaPlayer? = null
    var onChange: (() -> Unit)? = null

    val isPlaying: Boolean
        get() = try { mp?.isPlaying == true } catch (e: Exception) { false }
    val current: Song?
        get() = songs.getOrNull(index)
    val position: Int
        get() = try { mp?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    val duration: Int
        get() = try { mp?.duration ?: 0 } catch (e: Exception) { 0 }

    fun load(ctx: Context) {
        val list = ArrayList<Song>()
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
                    list.add(Song(id, c.getString(1) ?: "Unknown", c.getString(2) ?: "Unknown",
                        ContentUris.withAppendedId(uri, id)))
                }
            }
        } catch (e: Exception) {}
        songs = list
    }

    fun play(ctx: Context, i: Int) {
        if (songs.isEmpty()) return
        index = ((i % songs.size) + songs.size) % songs.size
        val app = ctx.applicationContext
        try {
            mp?.release()
            val m = MediaPlayer()
            m.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            m.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
            m.setDataSource(app, songs[index].uri)
            m.setOnCompletionListener { play(app, index + 1) }
            m.prepare()
            m.start()
            mp = m
        } catch (e: Exception) {
            mp = null
        }
        onChange?.invoke()
    }

    fun toggle(ctx: Context) {
        val m = mp
        if (m == null) {
            if (songs.isNotEmpty()) play(ctx, if (index < 0) 0 else index)
            return
        }
        try {
            if (m.isPlaying) m.pause() else m.start()
        } catch (e: Exception) {}
        onChange?.invoke()
    }

    fun next(ctx: Context) { play(ctx, index + 1) }
    fun prev(ctx: Context) { play(ctx, index - 1) }

    fun seekTo(ms: Int) {
        try { mp?.seekTo(ms) } catch (e: Exception) {}
    }

    fun stop() {
        try { mp?.release() } catch (e: Exception) {}
        mp = null
        onChange?.invoke()
    }
}
