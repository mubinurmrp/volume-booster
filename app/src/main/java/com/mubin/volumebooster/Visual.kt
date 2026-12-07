package com.mubin.volumebooster

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.audiofx.Visualizer
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private fun lerpColor(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt()
    val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt()
    val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
    return Color.rgb(r, g, bl)
}

private fun withAlpha(color: Int, a: Int): Int {
    return (color and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)
}

object Vis {
    const val N = 32
    val bars = FloatArray(N)
    var beat = 0f
    private var viz: Visualizer? = null
    private var session = -1
    private var failAt = 0L
    private var lastPump = 0L

    fun hasPerm(c: Context): Boolean =
        c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun pump(c: Context) {
        val now = SystemClock.uptimeMillis()
        if (now - lastPump < 8) return
        lastPump = now
        if (Player.isPlaying && hasPerm(c)) attach(Player.audioSession) else release()
        for (i in 0 until N) bars[i] = bars[i] * 0.93f
        beat *= 0.9f
    }

    private fun attach(id: Int) {
        if (id <= 0) {
            release()
            return
        }
        if (viz != null && session == id) return
        val now = SystemClock.uptimeMillis()
        if (now - failAt < 3000) return
        release()
        try {
            val v = Visualizer(id)
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = range[1]
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vis: Visualizer?, wf: ByteArray?, rate: Int) {}
                override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, rate: Int) {
                    if (fft != null) process(fft)
                }
            }, Visualizer.getMaxCaptureRate(), false, true)
            v.enabled = true
            viz = v
            session = id
        } catch (e: Exception) {
            viz = null
            session = -1
            failAt = now
        }
    }

    fun release() {
        try {
            viz?.enabled = false
            viz?.release()
        } catch (e: Exception) {
        }
        viz = null
        session = -1
    }

    private fun process(fft: ByteArray) {
        val n = fft.size / 2
        val bins = n - 1
        if (bins < 8) return
        for (b in 0 until N) {
            val lo = bins.toFloat().pow(b.toFloat() / N).toInt().coerceAtLeast(1)
            val hi = bins.toFloat().pow((b + 1).toFloat() / N).toInt()
                .coerceAtLeast(lo + 1).coerceAtMost(bins + 1)
            var m = 0f
            for (k in lo until hi) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                m = max(m, sqrt(re * re + im * im))
            }
            var lv = sqrt((m / 110f).coerceIn(0f, 1f))
            lv *= (0.75f + 0.5f * b / N)
            lv = lv.coerceAtMost(1f)
            if (lv > bars[b]) bars[b] = lv
        }
        val e = (bars[0] + bars[1] + bars[2] + bars[3]) / 4f
        if (e > beat) beat = e
    }
}

abstract class LiveView(ctx: Context) : View(ctx) {
    private var on = false
    private val loop = object : Runnable {
        override fun run() {
            if (!on) return
            if (isShown && windowVisibility == View.VISIBLE) {
                Vis.pump(context)
                onFrame()
                invalidate()
                postOnAnimation(this)
            } else {
                postDelayed(this, 300)
            }
        }
    }

    protected open fun onFrame() {}

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        on = true
        postOnAnimation(loop)
    }

    override fun onDetachedFromWindow() {
        on = false
        removeCallbacks(loop)
        super.onDetachedFromWindow()
    }
}

class GlowView(ctx: Context) : LiveView(ctx) {
    var art: View? = null
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val c1 = 0xFF00E5FF.toInt()
    private val c2 = 0xFF7C4DFF.toInt()

    init {
        bar.strokeCap = Paint.Cap.ROUND
    }

    override fun onFrame() {
        val a = art ?: return
        if (Player.isPlaying) a.rotation = (a.rotation + 0.35f) % 360f
        val s = 1f + 0.035f * Vis.beat
        a.scaleX = s
        a.scaleY = s
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val half = min(w, h) / 2f
        val beat = Vis.beat

        glow.shader = RadialGradient(
            cx, cy, half,
            intArrayOf(
                withAlpha(c1, (40 + 120 * beat).toInt()),
                withAlpha(c2, (15 + 50 * beat).toInt()),
                0
            ),
            floatArrayOf(0.5f, 0.75f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, half, glow)

        val r0 = half * 0.69f
        bar.strokeWidth = half * 0.04f
        for (j in 0 until 64) {
            val idx = if (j < 32) j else 63 - j
            val v = Vis.bars[idx]
            val len = half * 0.03f + half * 0.29f * v
            val ang = Math.toRadians(-90.0 + j * 360.0 / 64.0)
            val ca = cos(ang).toFloat()
            val sa = sin(ang).toFloat()
            bar.color = lerpColor(c1, c2, idx / 31f)
            bar.alpha = (140 + 115 * v).toInt().coerceIn(0, 255)
            c.drawLine(cx + ca * r0, cy + sa * r0, cx + ca * (r0 + len), cy + sa * (r0 + len), bar)
        }
    }
}

class SpectrumView(ctx: Context) : LiveView(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        p.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(0xFF00E5FF.toInt(), 0xFF7C4DFF.toInt(), 0xFFFF4D79.toInt()),
            null, Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val n = Vis.N
        val slot = w / n
        val bw = slot * 0.62f
        val cy = h / 2f
        for (i in 0 until n) {
            val v = Vis.bars[i]
            val bh = h * 0.08f + h * 0.92f * v
            val x = i * slot + (slot - bw) / 2f
            rect.set(x, cy - bh / 2f, x + bw, cy + bh / 2f)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, p)
        }
    }
}

class MiniBars(ctx: Context) : LiveView(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val idx = intArrayOf(1, 5, 11, 20)

    init {
        p.color = 0xFF00E5FF.toInt()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val bw = w / 6.4f
        val gap = bw * 0.8f
        for (k in 0 until 4) {
            val v = if (Player.isPlaying) Vis.bars[idx[k]] else 0f
            val bh = h * 0.18f + h * 0.72f * v
            val x = k * (bw + gap)
            rect.set(x, h - bh, x + bw, h)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, p)
        }
    }
}
