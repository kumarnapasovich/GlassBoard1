package com.glassboard.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Static liquid-glass panel. Real-time screen capture was removed: it mirrored the whole
 * display (including the keyboard) at ~1 FPS and felt broken.
 *
 * The actual blur of content behind the IME comes from Window.setBackgroundBlurRadius
 * (Android 12+). This drawable only paints the glass material on top: soft fill, rim light,
 * top sheen, and a coloured edge glow from the adaptive tint.
 */
class LiquidGlassDrawable(private val look: Look) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val r = look.dpF(28)

        rect.set(0f, 0f, w, h)
        path.reset()
        path.addRoundRect(rect, floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)

        // Soft vertical glass fill
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            look.panelTop, look.panelBottom,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, fillPaint)

        // Top sheen (highlight)
        val sheenAlpha = (look.highlight.coerceIn(0, 100) * 0.55f).toInt().coerceIn(20, 90)
        sheenPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.55f,
            Color.argb(sheenAlpha, 255, 255, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, sheenPaint)

        // Soft coloured edge glow (uses adaptive tint when available)
        val edge = look.edgeColor
        glowPaint.shader = LinearGradient(
            0f, h, 0f, h * 0.35f,
            Style.withAlpha(edge, 0x50),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, glowPaint)

        // Crisp rim
        rimPaint.color = Style.withAlpha(edge, if (look.dark) 0x88 else 0x66)
        canvas.drawPath(path, rimPaint)

        // Subtle radial highlight in the upper centre
        val hl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.5f, h * 0.15f, w * 0.55f,
                Color.argb(if (look.dark) 0x28 else 0x35, 255, 255, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(path, hl)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
