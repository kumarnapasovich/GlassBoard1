package com.glassboard.keyboard

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.min

/**
 * Vector icons for special keys, drawn on a 24x24 grid so they stay sharp at any size.
 * [variant] matters for SHIFT: 0 off (outline), 1 on (filled), 2 caps lock (filled + bar).
 */
class KeyIcon(
    private val kind: Kind,
    color: Int,
    private val variant: Int = 0,
    private val sizePx: Int = 48
) : Drawable() {

    enum class Kind { SHIFT, BACK, SEARCH, SEND, GO, RETURN, DONE, GLOBE, EMOJI }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.15f
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = min(b.width(), b.height()).toFloat()
        if (s <= 0f) return
        val u = s / 24f
        canvas.save()
        canvas.translate(b.left + (b.width() - s) / 2f, b.top + (b.height() - s) / 2f)
        canvas.scale(u, u)
        when (kind) {
            Kind.SHIFT -> {
                val arrow = Path().apply {
                    moveTo(12f, 3f); lineTo(3f, 12f); lineTo(8f, 12f); lineTo(8f, 20f)
                    lineTo(16f, 20f); lineTo(16f, 12f); lineTo(21f, 12f); close()
                }
                if (variant == 0) {
                    canvas.drawPath(arrow, paint)
                } else {
                    paint.style = Paint.Style.FILL
                    canvas.drawPath(arrow, paint)
                    paint.style = Paint.Style.STROKE
                }
                if (variant == 2) canvas.drawLine(6f, 22.5f, 18f, 22.5f, paint)
            }
            Kind.BACK -> {
                canvas.drawPath(Path().apply {
                    moveTo(9f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(9f, 19f); lineTo(3f, 12f); close()
                }, paint)
                canvas.drawLine(13f, 9.5f, 17f, 14.5f, paint)
                canvas.drawLine(17f, 9.5f, 13f, 14.5f, paint)
            }
            Kind.SEARCH -> {
                canvas.drawCircle(10.5f, 10.5f, 6.5f, paint)
                paint.strokeWidth = 2.6f
                canvas.drawLine(15.5f, 15.5f, 20.5f, 20.5f, paint)
                paint.strokeWidth = 2.15f
            }
            Kind.SEND -> {
                paint.style = Paint.Style.FILL
                canvas.drawPath(Path().apply {
                    moveTo(3f, 11.5f); lineTo(21f, 3f); lineTo(13f, 21f); lineTo(11f, 13.5f); close()
                }, paint)
                paint.style = Paint.Style.STROKE
            }
            Kind.GO -> {
                canvas.drawLine(4f, 12f, 19f, 12f, paint)
                canvas.drawPath(Path().apply { moveTo(13f, 6f); lineTo(19f, 12f); lineTo(13f, 18f) }, paint)
            }
            Kind.RETURN -> {
                canvas.drawPath(Path().apply { moveTo(20f, 5f); lineTo(20f, 12f); lineTo(5f, 12f) }, paint)
                canvas.drawPath(Path().apply { moveTo(9f, 8f); lineTo(5f, 12f); lineTo(9f, 16f) }, paint)
            }
            Kind.DONE -> {
                canvas.drawPath(Path().apply { moveTo(4f, 12.5f); lineTo(10f, 18f); lineTo(20f, 6f) }, paint)
            }
            Kind.GLOBE -> {
                canvas.drawCircle(12f, 12f, 9f, paint)
                canvas.drawOval(RectF(7.5f, 3f, 16.5f, 21f), paint)
                canvas.drawLine(3f, 12f, 21f, 12f, paint)
            }
            Kind.EMOJI -> {
                canvas.drawCircle(12f, 12f, 9f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(9f, 10f, 1.2f, paint)
                canvas.drawCircle(15f, 10f, 1.2f, paint)
                paint.style = Paint.Style.STROKE
                canvas.drawPath(Path().apply {
                    moveTo(8f, 14f); quadTo(12f, 18f, 16f, 14f)
                }, paint)
            }
        }
        canvas.restore()
    }

    override fun getIntrinsicWidth(): Int = sizePx
    override fun getIntrinsicHeight(): Int = sizePx
    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
