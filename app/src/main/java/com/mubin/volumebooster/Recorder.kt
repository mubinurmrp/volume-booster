package com.mubin.volumebooster

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Recorder {
    @Volatile
    var recording = false
        private set

    @Volatile
    var title = ""
        private set

    @Volatile
    private var startedAt = 0L

    @Volatile
    private var stopFlag = false

    var onDone: (() -> Unit)? = null
    private val ui = Handler(Looper.getMainLooper())

    fun elapsedSec(): Int =
        if (recording) ((System.currentTimeMillis() - startedAt) / 1000).toInt() else 0

    private fun toast(app: Context, msg: String) {
        ui.post { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
    }

    fun start(ctx: Context, s: Song) {
        if (recording) return
        val app = ctx.applicationContext
        val url = s.uri.toString()
        if (url.contains(".m3u8", true)) {
            toast(app, "Recording is not supported for this stream type")
            return
        }
        recording = true
        stopFlag = false
        title = s.title
        startedAt = System.currentTimeMillis()
        Player.onState?.invoke()
        Toast.makeText(app, "Recording started", Toast.LENGTH_SHORT).show()
        Thread { capture(app, s) }.start()
    }

    fun stop() {
        stopFlag = true
    }

    private fun safeName(t: String): String {
        val n = t.replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_')
        return if (n.isEmpty()) "radio" else n.take(40)
    }

    private fun capture(app: Context, s: Song) {
        var conn: HttpURLConnection? = null
        var input: InputStream? = null
        var out: OutputStream? = null
        var uri: Uri? = null
        var file: File? = null
        var total = 0L
        var err = ""
        var wl: PowerManager.WakeLock? = null
        try {
            val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mubin:recording")
            wl.acquire(4L * 60L * 60L * 1000L)

            var u = s.uri.toString()
            var hops = 0
            while (true) {
                val c = URL(u).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false
                c.connectTimeout = 10000
                c.readTimeout = 15000
                c.setRequestProperty("User-Agent", "MubinMusicPlayer/1.0")
                val code = c.responseCode
                if (code in 300..399 && hops < 6) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc == null) throw Exception("bad redirect")
                    u = URL(URL(u), loc).toString()
                    hops++
                    continue
                }
                if (code != 200) {
                    c.disconnect()
                    throw Exception("server answered " + code)
                }
                conn = c
                break
            }
            val cc = conn ?: throw Exception("no connection")
            val type = (cc.contentType ?: "").lowercase()
            if (type.contains("mpegurl") || type.contains("scpls")) throw Exception("playlist link")
            val ext: String
            val mime: String
            when {
                type.contains("aac") -> {
                    ext = "aac"
                    mime = "audio/aac"
                }
                type.contains("ogg") || type.contains("opus") -> {
                    ext = "ogg"
                    mime = "audio/ogg"
                }
                else -> {
                    ext = "mp3"
                    mime = "audio/mpeg"
                }
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val name = safeName(s.title) + "_" + stamp + "." + ext
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues()
                cv.put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                cv.put(MediaStore.Audio.Media.MIME_TYPE, mime)
                cv.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Radio Recordings")
                cv.put(MediaStore.Audio.Media.TITLE, s.title + " (recording)")
                cv.put(MediaStore.Audio.Media.ARTIST, "Radio recording")
                cv.put(MediaStore.Audio.Media.IS_MUSIC, 1)
                cv.put(MediaStore.Audio.Media.IS_PENDING, 1)
                uri = app.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv)
                val target = uri
                if (target != null) out = app.contentResolver.openOutputStream(target)
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    "Radio Recordings"
                )
                dir.mkdirs()
                val f = File(dir, name)
                file = f
                out = FileOutputStream(f)
            }
            val sink = out ?: throw Exception("cannot create file")
            input = cc.inputStream
            val buf = ByteArray(16 * 1024)
            val limit = 600L * 1024L * 1024L
            while (!stopFlag) {
                val n = input.read(buf)
                if (n < 0) break
                sink.write(buf, 0, n)
                total += n.toLong()
                if (total > limit) break
            }
        } catch (e: Exception) {
            err = e.message ?: "error"
        } finally {
            try { input?.close() } catch (e: Exception) {}
            try { out?.close() } catch (e: Exception) {}
            try { conn?.disconnect() } catch (e: Exception) {}
            try { if (wl != null && wl.isHeld) wl.release() } catch (e: Exception) {}
            val ok = total > 20L * 1024L
            val u2 = uri
            val f2 = file
            try {
                if (u2 != null) {
                    if (ok) {
                        val cv2 = ContentValues()
                        cv2.put(MediaStore.Audio.Media.IS_PENDING, 0)
                        app.contentResolver.update(u2, cv2, null, null)
                    } else {
                        app.contentResolver.delete(u2, null, null)
                    }
                } else if (f2 != null) {
                    if (ok) MediaScannerConnection.scanFile(app, arrayOf(f2.absolutePath), null, null)
                    else f2.delete()
                }
            } catch (e: Exception) {
            }
            recording = false
            val mb = String.format(Locale.US, "%.1f", total / 1048576.0)
            ui.post {
                Player.onState?.invoke()
                onDone?.invoke()
            }
            if (ok) toast(app, "Recording saved (" + mb + " MB) in Music / Radio Recordings")
            else toast(app, "Recording failed" + (if (err.isEmpty()) "" else ": " + err))
        }
    }
}
