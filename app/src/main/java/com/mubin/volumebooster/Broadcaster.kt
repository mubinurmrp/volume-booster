package com.mubin.volumebooster

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Base64
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class LiveConfig(
    val name: String,
    val host: String,
    val port: Int,
    val mount: String,
    val user: String,
    val pass: String,
    val kbps: Int,
    val tls: Boolean
)

class SourceRejected(msg: String) : Exception(msg)

object LiveStore {
    private fun prefs(c: Context) = c.getSharedPreferences("live", Context.MODE_PRIVATE)

    fun load(c: Context): LiveConfig {
        val p = prefs(c)
        return LiveConfig(
            p.getString("name", "Mubexa FM") ?: "Mubexa FM",
            p.getString("host", "") ?: "",
            p.getInt("port", 8000),
            p.getString("mount", "") ?: "",
            p.getString("user", "source") ?: "source",
            p.getString("pass", "") ?: "",
            p.getInt("kbps", 64),
            p.getBoolean("tls", false)
        )
    }

    fun save(c: Context, cfg: LiveConfig) {
        prefs(c).edit()
            .putString("name", cfg.name)
            .putString("host", cfg.host)
            .putInt("port", cfg.port)
            .putString("mount", cfg.mount)
            .putString("user", cfg.user)
            .putString("pass", cfg.pass)
            .putInt("kbps", cfg.kbps)
            .putBoolean("tls", cfg.tls)
            .apply()
    }
}

object Broadcaster {
    const val RATE = 44100
    const val FRAME = 1024

    @Volatile var live = false
    @Volatile var connected = false
    @Volatile var status = "Offline"
    @Volatile var lastError = ""
    @Volatile var micLevel = 0f
    @Volatile var micOn = true
    @Volatile var micGain = 1.0f
    @Volatile var musicGain = 0.6f
    @Volatile var duck = true
    @Volatile var monitor = true
    @Volatile var musicPlaying = false
    @Volatile var trackTitle = ""
    @Volatile var startedAt = 0L
    @Volatile var musicList: List<Song> = emptyList()
    @Volatile var musicIndex = 0

    var onStatus: (() -> Unit)? = null
    private val ui = Handler(Looper.getMainLooper())

    @Volatile private var stopFlag = false
    @Volatile private var skipFlag = false
    @Volatile private var session = 0
    private val threads = ArrayList<Thread>()
    private val packets = LinkedBlockingQueue<ByteArray>(300)
    private val musicQ = ArrayBlockingQueue<ShortArray>(48)

    private fun running(my: Int): Boolean = !stopFlag && my == session

    private fun updateStatus(s: String) {
        status = s
        ui.post { onStatus?.invoke() }
    }

    private fun nap(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (e: InterruptedException) {
        }
    }

    // ---------- control ----------
    fun start(ctx: Context, cfg: LiveConfig) {
        if (live) return
        val app = ctx.applicationContext
        session++
        val my = session
        stopFlag = false
        skipFlag = false
        connected = false
        lastError = ""
        startedAt = 0L
        micLevel = 0f
        packets.clear()
        musicQ.clear()
        live = true
        updateStatus("Starting...")
        val t1 = Thread { sendLoop(cfg, my) }
        val t2 = Thread { mixLoop(cfg, my) }
        val t3 = Thread { feedLoop(app, my) }
        threads.clear()
        threads.add(t1)
        threads.add(t2)
        threads.add(t3)
        for (t in threads) t.start()
    }

    fun stop() {
        stopInternal("")
    }

    private fun stopInternal(err: String) {
        stopFlag = true
        session++
        for (t in threads) {
            try { t.interrupt() } catch (e: Exception) {}
        }
        threads.clear()
        val wasLive = live
        live = false
        connected = false
        micLevel = 0f
        if (err.isNotEmpty()) {
            lastError = err
            updateStatus("Stopped: " + err)
        } else if (wasLive) {
            updateStatus("Offline")
        }
    }

    fun playSong(i: Int) {
        musicIndex = i
        musicPlaying = true
        skipFlag = true
        musicQ.clear()
    }

    fun nextTrack() {
        musicIndex += 1
        musicPlaying = true
        skipFlag = true
        musicQ.clear()
    }

    fun prevTrack() {
        musicIndex -= 1
        musicPlaying = true
        skipFlag = true
        musicQ.clear()
    }

    fun toggleMusic() {
        if (trackTitle.isEmpty() && musicList.isNotEmpty() && !musicPlaying) {
            playSong(musicIndex)
        } else {
            musicPlaying = !musicPlaying
        }
    }

    // ---------- network ----------
    private fun readLine(inp: InputStream): String {
        val sb = StringBuilder()
        while (sb.length < 300) {
            val b = inp.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun connectSocket(cfg: LiveConfig): Socket {
        val plain = Socket()
        plain.connect(InetSocketAddress(cfg.host, cfg.port), 8000)
        plain.tcpNoDelay = true
        if (!cfg.tls) return plain
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val ssl = factory.createSocket(plain, cfg.host, cfg.port, true) as SSLSocket
        ssl.startHandshake()
        return ssl
    }

    private fun openSource(cfg: LiveConfig): Socket {
        var lastLine = ""
        for (method in arrayOf("PUT", "SOURCE")) {
            val s = connectSocket(cfg)
            try {
                val auth = Base64.encodeToString((cfg.user + ":" + cfg.pass).toByteArray(), Base64.NO_WRAP)
                val sb = StringBuilder()
                if (method == "PUT") sb.append("PUT ").append(cfg.mount).append(" HTTP/1.1\r\n")
                else sb.append("SOURCE ").append(cfg.mount).append(" HTTP/1.0\r\n")
                sb.append("Host: ").append(cfg.host).append(":").append(cfg.port).append("\r\n")
                sb.append("Authorization: Basic ").append(auth).append("\r\n")
                sb.append("User-Agent: MubinLive/1.0\r\n")
                sb.append("Content-Type: audio/aac\r\n")
                sb.append("ice-name: ").append(cfg.name).append("\r\n")
                sb.append("ice-public: 0\r\n")
                sb.append("ice-audio-info: ice-samplerate=44100;ice-bitrate=").append(cfg.kbps)
                    .append(";ice-channels=1\r\n")
                sb.append("\r\n")
                val out = s.getOutputStream()
                out.write(sb.toString().toByteArray())
                out.flush()
                s.soTimeout = 6000
                var line = ""
                var timedOut = false
                try {
                    line = readLine(s.getInputStream())
                } catch (e: java.net.SocketTimeoutException) {
                    timedOut = true
                }
                s.soTimeout = 0
                if (timedOut && method == "PUT") return s
                lastLine = line
                val parts = line.split(" ")
                val code = if (parts.size >= 2) parts[1].toIntOrNull() ?: 0 else 0
                if (code == 200 || code == 100) return s
                if (code == 401 || code == 403) {
                    s.close()
                    throw SourceRejected("Server refused the login (" + code + "). Check username, password and mount point.")
                }
                s.close()
            } catch (e: SourceRejected) {
                throw e
            } catch (e: Exception) {
                try { s.close() } catch (x: Exception) {}
                if (method == "SOURCE") throw e
            }
        }
        throw SourceRejected("Server did not accept the stream" + (if (lastLine.isEmpty()) "" else " (" + lastLine + ")"))
    }

    private fun sendLoop(cfg: LiveConfig, my: Int) {
        var sock: Socket? = null
        var out: OutputStream? = null
        var attempts = 0
        try {
            while (running(my)) {
                try {
                    if (out == null) {
                        updateStatus("Connecting...")
                        val s = openSource(cfg)
                        sock = s
                        out = s.getOutputStream()
                        attempts = 0
                        packets.clear()
                        if (startedAt == 0L) startedAt = System.currentTimeMillis()
                        connected = true
                        updateStatus("LIVE")
                    }
                    val p = packets.poll(500, TimeUnit.MILLISECONDS)
                    val o = out
                    if (p != null && o != null) o.write(p)
                } catch (e: InterruptedException) {
                    break
                } catch (e: SourceRejected) {
                    failFrom(my, e.message ?: "Server refused")
                    break
                } catch (e: Exception) {
                    try { sock?.close() } catch (x: Exception) {}
                    sock = null
                    out = null
                    connected = false
                    if (!running(my)) break
                    attempts++
                    if (attempts > 8) {
                        failFrom(my, "Connection lost: " + (e.message ?: "network error"))
                        break
                    }
                    updateStatus("Reconnecting (" + attempts + ")...")
                    nap(2500)
                }
            }
        } finally {
            try { sock?.close() } catch (x: Exception) {}
        }
    }

    private fun failFrom(my: Int, msg: String) {
        if (my != session) return
        stopInternal(msg)
    }

    // ---------- audio ----------
    private fun createEncoder(kbps: Int): MediaCodec {
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1)
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        f.setInteger(MediaFormat.KEY_BIT_RATE, kbps * 1000)
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME * 2 * 4)
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        c.start()
        return c
    }

    private fun adts(frame: ByteArray, len: Int) {
        // MPEG-4 AAC-LC, 44100 Hz (index 4), mono (1 channel)
        frame[0] = 0xFF.toByte()
        frame[1] = 0xF1.toByte()
        frame[2] = (((2 - 1) shl 6) or (4 shl 2) or (1 shr 2)).toByte()
        frame[3] = (((1 and 3) shl 6) or (len shr 11)).toByte()
        frame[4] = ((len shr 3) and 0xFF).toByte()
        frame[5] = (((len and 7) shl 5) or 0x1F).toByte()
        frame[6] = 0xFC.toByte()
    }

    private fun drain(enc: MediaCodec, info: MediaCodec.BufferInfo) {
        while (true) {
            val oi = enc.dequeueOutputBuffer(info, 0)
            if (oi < 0) break
            val ob = enc.getOutputBuffer(oi)
            if (ob != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                val frame = ByteArray(info.size + 7)
                adts(frame, info.size + 7)
                ob.position(info.offset)
                ob.limit(info.offset + info.size)
                ob.get(frame, 7, info.size)
                if (!packets.offer(frame)) {
                    packets.poll()
                    packets.offer(frame)
                }
            }
            enc.releaseOutputBuffer(oi, false)
        }
    }

    private fun mixLoop(cfg: LiveConfig, my: Int) {
        var rec: AudioRecord? = null
        var enc: MediaCodec? = null
        var track: AudioTrack? = null
        try {
            val minBuf = AudioRecord.getMinBufferSize(
                RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val r = AudioRecord(
                MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, max(minBuf, FRAME * 2 * 8)
            )
            rec = r
            if (r.state != AudioRecord.STATE_INITIALIZED) throw Exception("Microphone is not available")
            val e = createEncoder(cfg.kbps)
            enc = e
            val tmin = AudioTrack.getMinBufferSize(
                RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(max(tmin, FRAME * 2 * 6))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = t
            t.play()
            r.startRecording()

            val info = MediaCodec.BufferInfo()
            val mic = ShortArray(FRAME)
            val mixed = ShortArray(FRAME)
            val mon = ShortArray(FRAME)
            val bytes = ByteArray(FRAME * 2)
            var duckGain = 1f
            var ptsUs = 0L

            while (running(my)) {
                var got = 0
                while (got < FRAME && running(my)) {
                    val n = r.read(mic, got, FRAME - got)
                    if (n < 0) throw Exception("Microphone error " + n)
                    got += n
                }
                if (!running(my)) break

                val mus: ShortArray? = if (musicPlaying) musicQ.poll() else null

                var sum = 0.0
                for (i in 0 until FRAME) {
                    val v = mic[i].toDouble()
                    sum += v * v
                }
                val rms = sqrt(sum / FRAME).toFloat()
                micLevel = if (micOn) min(1f, rms / 6000f) else 0f
                val talking = micOn && rms > 700f
                val target = if (duck && talking) 0.25f else 1f
                duckGain += (target - duckGain) * 0.15f
                val mg = if (micOn) micGain else 0f
                val sg = musicGain

                for (i in 0 until FRAME) {
                    val m = mic[i] * mg
                    val s = if (mus != null) mus[i] * sg else 0f
                    var v = m + s * duckGain
                    if (v > 32767f) v = 32767f else if (v < -32768f) v = -32768f
                    mixed[i] = v.toInt().toShort()
                    if (mus != null) {
                        var q = s
                        if (q > 32767f) q = 32767f else if (q < -32768f) q = -32768f
                        mon[i] = q.toInt().toShort()
                    }
                }
                if (monitor && mus != null) t.write(mon, 0, FRAME)

                for (i in 0 until FRAME) {
                    val v = mixed[i].toInt()
                    bytes[2 * i] = (v and 0xFF).toByte()
                    bytes[2 * i + 1] = (v shr 8).toByte()
                }
                var fed = false
                while (!fed && running(my)) {
                    val ii = e.dequeueInputBuffer(10000)
                    if (ii >= 0) {
                        val ib = e.getInputBuffer(ii)
                        if (ib != null) {
                            ib.clear()
                            ib.put(bytes)
                            e.queueInputBuffer(ii, 0, bytes.size, ptsUs, 0)
                            ptsUs += FRAME * 1000000L / RATE
                        }
                        fed = true
                    }
                    drain(e, info)
                }
                drain(e, info)
            }
        } catch (ex: Exception) {
            if (!(ex is InterruptedException)) failFrom(my, ex.message ?: "Audio error")
        } finally {
            try { rec?.stop() } catch (x: Exception) {}
            try { rec?.release() } catch (x: Exception) {}
            try { track?.stop() } catch (x: Exception) {}
            try { track?.release() } catch (x: Exception) {}
            try { enc?.stop() } catch (x: Exception) {}
            try { enc?.release() } catch (x: Exception) {}
        }
    }

    // ---------- music from the phone ----------
    private fun pushChunk(chunk: ShortArray, my: Int) {
        while (running(my) && !skipFlag) {
            if (musicQ.offer(chunk, 200, TimeUnit.MILLISECONDS)) return
        }
    }

    private fun feedLoop(ctx: Context, my: Int) {
        try {
            while (running(my)) {
                val list = musicList
                if (list.isEmpty() || !musicPlaying) {
                    nap(150)
                    continue
                }
                val idx = ((musicIndex % list.size) + list.size) % list.size
                musicIndex = idx
                val s = list[idx]
                trackTitle = s.title
                skipFlag = false
                decodeTrack(ctx, s, my)
                if (!running(my)) break
                if (!skipFlag) musicIndex = idx + 1
            }
        } catch (e: Exception) {
        }
    }

    private fun decodeTrack(ctx: Context, s: Song, my: Int) {
        var ex: MediaExtractor? = null
        var codec: MediaCodec? = null
        try {
            val x = MediaExtractor()
            ex = x
            x.setDataSource(ctx, s.uri, null)
            var trackIdx = -1
            var fmt: MediaFormat? = null
            for (i in 0 until x.trackCount) {
                val f = x.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    trackIdx = i
                    fmt = f
                    break
                }
            }
            if (trackIdx < 0 || fmt == null) return
            x.selectTrack(trackIdx)
            val mimeType = fmt.getString(MediaFormat.KEY_MIME) ?: return
            val c = MediaCodec.createDecoderByType(mimeType)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            var srcRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else RATE
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var isFloat = false
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var phase = 0.0
            var last = 0f
            val acc = ShortArray(FRAME)
            var accN = 0

            while (!outDone && running(my) && !skipFlag) {
                if (!inDone) {
                    val ii = c.dequeueInputBuffer(5000)
                    if (ii >= 0) {
                        val buf = c.getInputBuffer(ii)
                        val n = if (buf != null) x.readSampleData(buf, 0) else -1
                        if (n < 0) {
                            c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            c.queueInputBuffer(ii, 0, n, x.sampleTime, 0)
                            x.advance()
                        }
                    }
                }
                val oi = c.dequeueOutputBuffer(info, 5000)
                if (oi >= 0) {
                    if (info.size > 0) {
                        val ob = c.getOutputBuffer(oi)
                        if (ob != null && ch > 0) {
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            ob.order(ByteOrder.nativeOrder())
                            val mono: FloatArray
                            if (isFloat) {
                                val fb = ob.asFloatBuffer()
                                val frames = fb.remaining() / ch
                                mono = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var sum = 0f
                                    for (k in 0 until ch) sum += fb.get(f * ch + k)
                                    mono[f] = sum / ch * 32768f
                                }
                            } else {
                                val sb = ob.asShortBuffer()
                                val frames = sb.remaining() / ch
                                mono = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var sum = 0
                                    for (k in 0 until ch) sum += sb.get(f * ch + k).toInt()
                                    mono[f] = sum.toFloat() / ch
                                }
                            }
                            val n = mono.size
                            val step = srcRate.toDouble() / RATE
                            while (n > 0 && phase < n - 1) {
                                val i = Math.floor(phase).toInt()
                                val fr = (phase - i).toFloat()
                                val a = if (i < 0) last else mono[i]
                                val b = mono[i + 1]
                                var v = a + (b - a) * fr
                                if (v > 32767f) v = 32767f else if (v < -32768f) v = -32768f
                                acc[accN] = v.toInt().toShort()
                                accN++
                                if (accN == FRAME) {
                                    pushChunk(acc.copyOf(), my)
                                    accN = 0
                                }
                                phase += step
                            }
                            if (n > 0) {
                                phase -= n
                                last = mono[n - 1]
                            }
                        }
                    }
                    c.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = c.outputFormat
                    if (nf.containsKey(MediaFormat.KEY_SAMPLE_RATE)) srcRate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (nf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = nf.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        nf.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
            }
        } catch (e: Exception) {
        } finally {
            try { codec?.stop() } catch (x: Exception) {}
            try { codec?.release() } catch (x: Exception) {}
            try { ex?.release() } catch (x: Exception) {}
        }
    }
}
