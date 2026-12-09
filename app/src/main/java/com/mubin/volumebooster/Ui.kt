package com.mubin.volumebooster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.SeekBar

object Ic {
    const val PLAY = 0
    const val PAUSE = 1
    const val NEXT = 2
    const val PREV = 3
    const val SHUFFLE = 4
    const val REPEAT = 5
    const val REPEAT1 = 6
    const val MORE = 7
    const val SPEAKER = 8
    const val NOTE = 9
    const val EQ = 10
    const val GEAR = 11
    const val DOWN = 12
    const val STAR = 13
    const val STAR_FILLED = 14
    const val HEART = 15
    const val HEART_FILLED = 16
    const val REC = 17
}

fun grad(c1: Int, c2: Int, r: Float = 0f,
         o: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR): GradientDrawable {
    val g = GradientDrawable(o, intArrayOf(c1, c2))
    g.cornerRadius = r
    return g
}

fun roundClip(v: View, r: Int) {
    v.outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, r.toFloat())
        }
    }
    v.clipToOutline = true
}

class IconView(ctx: Context, var type: Int, var color: Int = Color.WHITE) : View(ctx) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        fill.style = Paint.Style.FILL
        line.style = Paint.Style.STROKE
        line.strokeWidth = 2f
        line.strokeCap = Paint.Cap.ROUND
        line.strokeJoin = Paint.Join.ROUND
    }

    fun update(t: Int, c: Int) {
        type = t
        color = c
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        fill.color = color
        line.color = color
        val s = minOf(width, height) * 0.75f / 24f
        c.save()
        c.translate((width - 24f * s) / 2f, (height - 24f * s) / 2f)
        c.scale(s, s)
        val p = Path()
        when (type) {
            Ic.PLAY -> {
                p.moveTo(8f, 5f); p.lineTo(19f, 12f); p.lineTo(8f, 19f); p.close()
                c.drawPath(p, fill)
            }
            Ic.PAUSE -> {
                c.drawRoundRect(6f, 5f, 10f, 19f, 1.5f, 1.5f, fill)
                c.drawRoundRect(14f, 5f, 18f, 19f, 1.5f, 1.5f, fill)
            }
            Ic.NEXT -> {
                p.moveTo(6f, 5f); p.lineTo(16f, 12f); p.lineTo(6f, 19f); p.close()
                c.drawPath(p, fill)
                c.drawRoundRect(16.5f, 5f, 19f, 19f, 1f, 1f, fill)
            }
            Ic.PREV -> {
                p.moveTo(18f, 5f); p.lineTo(8f, 12f); p.lineTo(18f, 19f); p.close()
                c.drawPath(p, fill)
                c.drawRoundRect(5f, 5f, 7.5f, 19f, 1f, 1f, fill)
            }
            Ic.SHUFFLE -> {
                p.moveTo(3f, 17f); p.cubicTo(10f, 17f, 11f, 7f, 18f, 7f)
                p.moveTo(3f, 7f); p.cubicTo(10f, 7f, 11f, 17f, 18f, 17f)
                p.moveTo(16f, 4.5f); p.lineTo(19.5f, 7f); p.lineTo(16f, 9.5f)
                p.moveTo(16f, 14.5f); p.lineTo(19.5f, 17f); p.lineTo(16f, 19.5f)
                c.drawPath(p, line)
            }
            Ic.REPEAT, Ic.REPEAT1 -> {
                p.moveTo(4f, 12f); p.lineTo(4f, 10f); p.quadTo(4f, 8f, 6f, 8f); p.lineTo(19f, 8f)
                p.moveTo(16f, 5f); p.lineTo(19.5f, 8f); p.lineTo(16f, 11f)
                p.moveTo(20f, 12f); p.lineTo(20f, 14f); p.quadTo(20f, 16f, 18f, 16f); p.lineTo(5f, 16f)
                p.moveTo(8f, 13f); p.lineTo(4.5f, 16f); p.lineTo(8f, 19f)
                c.drawPath(p, line)
                if (type == Ic.REPEAT1) {
                    fill.textSize = 8f
                    fill.textAlign = Paint.Align.CENTER
                    fill.isFakeBoldText = true
                    c.drawText("1", 12f, 14.8f, fill)
                }
            }
            Ic.MORE -> {
                c.drawCircle(12f, 5f, 1.9f, fill)
                c.drawCircle(12f, 12f, 1.9f, fill)
                c.drawCircle(12f, 19f, 1.9f, fill)
            }
            Ic.SPEAKER -> {
                p.moveTo(3f, 9f); p.lineTo(7f, 9f); p.lineTo(12f, 5f)
                p.lineTo(12f, 19f); p.lineTo(7f, 15f); p.lineTo(3f, 15f); p.close()
                c.drawPath(p, fill)
                c.drawArc(RectF(8f, 8f, 16f, 16f), -50f, 100f, false, line)
                c.drawArc(RectF(4f, 4f, 20f, 20f), -50f, 100f, false, line)
            }
            Ic.NOTE -> {
                c.drawCircle(8f, 17f, 3.2f, fill)
                p.moveTo(11.2f, 17f); p.lineTo(11.2f, 5f)
                c.drawPath(p, line)
                val q = Path()
                q.moveTo(11.2f, 5f); q.lineTo(18f, 7.5f); q.lineTo(18f, 10.5f); q.lineTo(11.2f, 8f); q.close()
                c.drawPath(q, fill)
            }
            Ic.EQ -> {
                c.drawLine(6f, 4f, 6f, 20f, line)
                c.drawLine(12f, 4f, 12f, 20f, line)
                c.drawLine(18f, 4f, 18f, 20f, line)
                c.drawCircle(6f, 15f, 2.4f, fill)
                c.drawCircle(12f, 9f, 2.4f, fill)
                c.drawCircle(18f, 13f, 2.4f, fill)
            }
            Ic.GEAR -> {
                c.drawCircle(12f, 12f, 5.5f, line)
                c.drawCircle(12f, 12f, 2f, line)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val x1 = (12 + 7.8 * Math.cos(a)).toFloat()
                    val y1 = (12 + 7.8 * Math.sin(a)).toFloat()
                    val x2 = (12 + 10.5 * Math.cos(a)).toFloat()
                    val y2 = (12 + 10.5 * Math.sin(a)).toFloat()
                    c.drawLine(x1, y1, x2, y2, line)
                }
            }
            Ic.STAR, Ic.STAR_FILLED -> {
                val sp = Path()
                for (k in 0 until 10) {
                    val r = if (k % 2 == 0) 10f else 4.3f
                    val a = Math.toRadians(-90.0 + k * 36.0)
                    val x = (12 + r * Math.cos(a)).toFloat()
                    val y = (12.8 + r * Math.sin(a)).toFloat()
                    if (k == 0) sp.moveTo(x, y) else sp.lineTo(x, y)
                }
                sp.close()
                if (type == Ic.STAR_FILLED) c.drawPath(sp, fill) else c.drawPath(sp, line)
            }
            Ic.HEART, Ic.HEART_FILLED -> {
                val hp = Path()
                hp.moveTo(12f, 21f)
                hp.cubicTo(4f, 14.5f, 2f, 11f, 2f, 7.8f)
                hp.cubicTo(2f, 5f, 4.2f, 3f, 6.8f, 3f)
                hp.cubicTo(9f, 3f, 11f, 4.3f, 12f, 6.3f)
                hp.cubicTo(13f, 4.3f, 15f, 3f, 17.2f, 3f)
                hp.cubicTo(19.8f, 3f, 22f, 5f, 22f, 7.8f)
                hp.cubicTo(22f, 11f, 20f, 14.5f, 12f, 21f)
                hp.close()
                if (type == Ic.HEART_FILLED) c.drawPath(hp, fill) else c.drawPath(hp, line)
            }
            Ic.REC -> {
                c.drawCircle(12f, 12f, 9f, line)
                c.drawCircle(12f, 12f, 4.8f, fill)
            }
            Ic.DOWN -> {
                p.moveTo(6f, 9f); p.lineTo(12f, 15f); p.lineTo(18f, 9f)
                c.drawPath(p, line)
            }
        }
        c.restore()
    }
}

class ArtBox(ctx: Context, radius: Int, iconPx: Int) : FrameLayout(ctx) {
    private val img = ImageView(ctx)
    private val ph = IconView(ctx, Ic.NOTE, 0x80FFFFFF.toInt())

    init {
        background = grad(0xFF2A3F66.toInt(), 0xFF5B3E96.toInt())
        roundClip(this, radius)
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(img, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(ph, FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER))
    }

    fun show(b: Bitmap?) {
        if (b != null) {
            img.setImageBitmap(b)
            ph.visibility = View.GONE
        } else {
            img.setImageDrawable(null)
            ph.visibility = View.VISIBLE
        }
    }
}

class TouchSeek(ctx: Context) : SeekBar(ctx) {
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                parent?.requestDisallowInterceptTouchEvent(false)
        }
        return super.onTouchEvent(e)
    }
}

class PagerView(ctx: Context) : HorizontalScrollView(ctx) {
    var onPage: ((Float) -> Unit)? = null
    var page = 0
    private var flung = false

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    fun go(p: Int) {
        page = p
        smoothScrollTo(p * width, 0)
    }

    override fun fling(velocityX: Int) {
        flung = true
        go(if (velocityX > 0) 1 else 0)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) flung = false
        val r = super.onTouchEvent(e)
        if ((e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) && !flung) {
            go(if (scrollX > width / 2) 1 else 0)
        }
        return r
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (width > 0) onPage?.invoke(l.toFloat() / width)
    }
}
