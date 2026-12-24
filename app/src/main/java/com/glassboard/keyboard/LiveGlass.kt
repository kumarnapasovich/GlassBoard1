package com.glassboard.keyboard

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

/**
 * Live Liquid Glass panel. The captured backdrop is refracted through a rounded lens;
 * layered Fresnel edges, soft internal reflections and a slow moving highlight add depth.
 */
class LiveGlassDrawable(look: Look, private val snap: Bitmap) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val backdrop = BitmapShader(snap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val shader = RuntimeShader(SRC)
    private val shimmer = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 7200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            shader.setFloatUniform("phase", it.animatedValue as Float)
            invalidateSelf()
        }
    }

    init {
        shader.setFloatUniform("radius", look.dpF(28))
        shader.setFloatUniform("thick", look.dpF(30))
        shader.setFloatUniform("refr", 0.82f)
        shader.setFloatUniform("base", if (look.dark) 0.88f else 1.0f)
        val c = look.edgeColor
        shader.setFloatUniform(
            "edgeColor",
            Color.red(c) / 255f,
            Color.green(c) / 255f,
            Color.blue(c) / 255f,
            1f
        )
        shader.setFloatUniform("phase", 0f)
        shader.setInputShader("background", backdrop)
        shimmer.start()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty || snap.isRecycled) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        shader.setFloatUniform("size", w, h)
        matrix.setScale(w / snap.width, h / snap.height)
        backdrop.setLocalMatrix(matrix)
        paint.shader = shader
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.drawRect(0f, 0f, w, h, paint)
        canvas.restore()
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (visible && !shimmer.isStarted) shimmer.start()
        if (!visible && shimmer.isStarted) shimmer.cancel()
        return changed
    }

    override fun setCallback(cb: Callback?) {
        if (cb == null && shimmer.isStarted) shimmer.cancel()
        super.setCallback(cb)
        if (cb != null && isVisible && !shimmer.isStarted) shimmer.start()
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private const val SRC = """
            uniform shader background;
            uniform float2 size;
            uniform float radius;
            uniform float thick;
            uniform float refr;
            uniform float base;
            uniform float4 edgeColor;
            uniform float phase;

            float sdRoundBox(float2 p, float2 b, float r) {
                float2 q = abs(p) - b + float2(r, r);
                return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;
            }

            float sdf(float2 p) {
                return sdRoundBox(p - size * 0.5, size * 0.5, radius);
            }

            half4 main(float2 coord) {
                float d = sdf(coord);
                float inside = smoothstep(0.8, -0.8, d);
                if (inside <= 0.0) return half4(0.0);

                float2 gx = float2(
                    sdf(coord + float2(1.0, 0.0)) - sdf(coord - float2(1.0, 0.0)),
                    sdf(coord + float2(0.0, 1.0)) - sdf(coord - float2(0.0, 1.0))
                );
                float2 g = normalize(gx + float2(1e-5));
                float t = clamp(-d / max(thick, 1.0), 0.0, 1.0);
                float bend = sqrt(max(0.0, 1.0 - (1.0 - t) * (1.0 - t)));
                float2 sp = coord;
                if (d < 0.0) sp -= g * (1.0 - bend) * thick * refr;

                half3 acc = background.eval(sp).rgb * 0.28;
                acc += background.eval(sp + float2(2.0, 0.0)).rgb * 0.12;
                acc += background.eval(sp + float2(-2.0, 0.0)).rgb * 0.12;
                acc += background.eval(sp + float2(0.0, 2.0)).rgb * 0.12;
                acc += background.eval(sp + float2(0.0, -2.0)).rgb * 0.12;
                acc += background.eval(sp + float2(1.4, 1.4)).rgb * 0.12;
                acc += background.eval(sp + float2(-1.4, -1.4)).rgb * 0.12;
                half3 glass = acc * half(base);

                float fresnel = pow(1.0 - clamp(abs(dot(g, normalize(float2(-0.45, 0.9)))), 0.0, 1.0), 2.0);
                float rim = exp(-abs(d) * 0.42);
                float2 lightDir = normalize(float2(-0.55, 0.84));
                float facing = max(dot(g, lightDir), 0.0);
                float sweepX = fract(phase + 0.12) * (size.x + size.y) - size.y * 0.25;
                float sweep = exp(-pow((coord.x + coord.y * 0.34 - sweepX) / max(size.x * 0.16, 1.0), 2.0));
                float upperSheen = exp(-pow((coord.y - size.y * 0.08) / max(size.y * 0.12, 1.0), 2.0));
                float reflection = facing * (1.0 - t) * 0.22 + sweep * 0.10 + upperSheen * 0.055;
                half3 rimColor = half3(edgeColor.rgb) * half(rim * (0.18 + fresnel * 0.42));
                half3 lit = glass + rimColor + half3(1.0) * half(reflection);
                float shade = 1.0 - (1.0 - t) * 0.055;
                return half4(lit * half(shade) * half(inside), half(inside));
            }
        """
    }
}
