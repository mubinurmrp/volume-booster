package com.mubin.volumebooster

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class KnobView(context: Context) : View(context) {
    var value: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var centerText: String = ""
        set(v) { field = v; invalidate() }
    var subText: String = ""
        set(v) { field = v; invalidate() }
    var onChange: ((Float) -> Unit)? = null

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0xFF263238.toInt()
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0xFF00E5FF.toInt()
    }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B2733.toInt() }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF00E5FF.toInt() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF90A4AE.toInt(); textAlign = Paint.Align.CENTER
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val size = minOf(w, h)
        val cx = w / 2
        val cy = h / 2
        val sw = size * 0.07f
        track.strokeWidth = sw
        arc.strokeWidth = sw
        val r = size / 2 - sw
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rect, 135f, 270f, false, track)
        c.drawArc(rect, 135f, 270f * value, false, arc)
        c.drawCircle(cx, cy, r - sw * 1.2f, body)
        val ang = Math.toRadians((135 + 270 * value).toDouble())
        val dr = r - sw * 2.6f
        c.drawCircle(cx + (dr * cos(ang)).toFloat(), cy + (dr * sin(ang)).toFloat(), sw * 0.4f, dot)
        text.textSize = size * 0.17f
        sub.textSize = size * 0.08f
        c.drawText(centerText, cx, cy + text.textSize / 3, text)
        c.drawText(subText, cx, cy + text.textSize / 3 + sub.textSize * 1.6f, sub)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                update(e)
            }
            MotionEvent.ACTION_MOVE -> update(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }

    private fun update(e: MotionEvent) {
        val dx = e.x - width / 2f
        val dy = e.y - height / 2f
        var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (deg < 0) deg += 360f
        var rel = deg - 135f
        if (rel < 0) rel += 360f
        val v = when {
            rel <= 270f -> rel / 270f
            rel < 315f -> 1f
            else -> 0f
        }
        value = v
        onChange?.invoke(v)
    }
}
