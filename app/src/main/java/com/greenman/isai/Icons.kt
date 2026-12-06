package com.greenman.isai

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import kotlin.math.min

enum class Glyph { PLAY, PAUSE, NEXT, PREV, SHUFFLE, REPEAT, REPEAT_ONE, HEART, NOTE, HOME, SEARCH, LIBRARY, DOWN, BACK }

/** Simple line icons drawn on a 24×24 grid, so the app needs no image files. */
class IconDrawable(private val glyph: Glyph, color: Int, private val filled: Boolean = false) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = min(b.width(), b.height()) / 24f
        canvas.save()
        canvas.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
        canvas.scale(s, s)
        Icons.draw(glyph, canvas, paint, filled)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Placeholder album art: a coloured square with a music note. */
class ArtTile(private val bg: Int) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFFFFFFFF.toInt()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        fill.color = bg
        canvas.drawRect(b, fill)
        val size = min(b.width(), b.height()) * 0.42f
        val s = size / 24f
        canvas.save()
        canvas.translate(b.exactCenterX() - size / 2f, b.exactCenterY() - size / 2f)
        canvas.scale(s, s)
        Icons.draw(Glyph.NOTE, canvas, icon, false)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

object Icons {
    fun draw(g: Glyph, c: Canvas, p: Paint, filled: Boolean) {
        p.strokeWidth = 2f
        when (g) {
            Glyph.PLAY -> fillPath(c, p, path(7f, 4f, 7f, 20f, 20f, 12f, close = true))
            Glyph.PAUSE -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(6f, 4f, 10f, 20f, 1f, 1f, p)
                c.drawRoundRect(14f, 4f, 18f, 20f, 1f, 1f, p)
            }
            Glyph.NEXT -> {
                fillPath(c, p, path(4f, 5f, 4f, 19f, 14f, 12f, close = true))
                c.drawRect(15f, 5f, 17f, 19f, p)
            }
            Glyph.PREV -> {
                fillPath(c, p, path(20f, 5f, 20f, 19f, 10f, 12f, close = true))
                c.drawRect(7f, 5f, 9f, 19f, p)
            }
            Glyph.SHUFFLE -> {
                stroke(c, p, path(3f, 7f, 8f, 7f, 16f, 17f, 21f, 17f))
                stroke(c, p, path(3f, 17f, 8f, 17f, 16f, 7f, 21f, 7f))
                stroke(c, p, path(18f, 4f, 21f, 7f, 18f, 10f))
                stroke(c, p, path(18f, 14f, 21f, 17f, 18f, 20f))
            }
            Glyph.REPEAT, Glyph.REPEAT_ONE -> {
                stroke(c, p, path(4f, 13f, 4f, 7f, 19f, 7f))
                stroke(c, p, path(16f, 4f, 19f, 7f, 16f, 10f))
                stroke(c, p, path(20f, 11f, 20f, 17f, 5f, 17f))
                stroke(c, p, path(8f, 14f, 5f, 17f, 8f, 20f))
                if (g == Glyph.REPEAT_ONE) {
                    p.style = Paint.Style.FILL
                    p.textSize = 7f
                    p.textAlign = Paint.Align.CENTER
                    p.isFakeBoldText = true
                    c.drawText("1", 12f, 14.5f, p)
                }
            }
            Glyph.HEART -> {
                val h = Path()
                h.moveTo(12f, 20.5f)
                h.cubicTo(5f, 16f, 2f, 12f, 3.5f, 8.2f)
                h.cubicTo(5f, 4.5f, 9.5f, 4f, 12f, 7.5f)
                h.cubicTo(14.5f, 4f, 19f, 4.5f, 20.5f, 8.2f)
                h.cubicTo(22f, 12f, 19f, 16f, 12f, 20.5f)
                h.close()
                if (filled) fillPath(c, p, h) else stroke(c, p, h)
            }
            Glyph.NOTE -> {
                stroke(c, p, path(9f, 18f, 9f, 5f, 21f, 3f, 21f, 16f))
                p.style = Paint.Style.STROKE
                c.drawCircle(6f, 18f, 3f, p)
                c.drawCircle(18f, 16f, 3f, p)
            }
            Glyph.HOME -> {
                val h = path(3f, 10.5f, 12f, 3f, 21f, 10.5f, 21f, 21f, 15f, 21f, 15f, 15f, 9f, 15f, 9f, 21f, 3f, 21f, close = true)
                if (filled) fillPath(c, p, h) else stroke(c, p, h)
            }
            Glyph.SEARCH -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = if (filled) 2.6f else 2f
                c.drawCircle(11f, 11f, 7f, p)
                c.drawLine(16f, 16f, 20f, 20f, p)
            }
            Glyph.LIBRARY -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = if (filled) 2.6f else 2f
                c.drawLine(5f, 4f, 5f, 20f, p)
                c.drawLine(10f, 4f, 10f, 20f, p)
                c.drawLine(15f, 4f, 20f, 20f, p)
            }
            Glyph.DOWN -> stroke(c, p, path(6f, 9f, 12f, 15f, 18f, 9f))
            Glyph.BACK -> stroke(c, p, path(15f, 6f, 9f, 12f, 15f, 18f))
        }
    }

    private fun path(vararg pts: Float, close: Boolean = false): Path {
        val p = Path()
        p.moveTo(pts[0], pts[1])
        var i = 2
        while (i + 1 < pts.size) {
            p.lineTo(pts[i], pts[i + 1])
            i += 2
        }
        if (close) p.close()
        return p
    }

    private fun stroke(c: Canvas, p: Paint, path: Path) {
        p.style = Paint.Style.STROKE
        c.drawPath(path, p)
    }

    private fun fillPath(c: Canvas, p: Paint, path: Path) {
        p.style = Paint.Style.FILL
        c.drawPath(path, p)
    }
}
