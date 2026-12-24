package com.glassboard.keyboard

import android.graphics.BitmapShader
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Glass panel drawn by an AGSL lens over the last screen snapshot behind the keys (Android 13+).
 * The lens bends and blurs the snapshot near the edges and adds a coloured rim.
 */
class LiveGlassDrawable(look: Look, private val snap: Bitmap) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val backdrop = BitmapShader(snap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val shader = RuntimeShader(SRC)

    init {
        shader.setFloatUniform("radius", look.dpF(28))
        shader.setFloatUniform("thick", look.dpF(30))
        shader.setFloatUniform("refr", 0.9f)
        shader.setFloatUniform("base", if (look.dark) 0.8f else 1.0f)
        val c = look.edgeColor
        shader.setFloatUniform("edgeColor", Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f, 1f)
        shader.setInputShader("background", backdrop)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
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

            float sdRoundBox(float2 p, float2 b, float r) {
                float2 q = abs(p) - b + float2(r, r);
                return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;
            }

            float sdf(float2 p) {
                return sdRoundBox(p - size * 0.5, size * 0.5, radius);
            }

            half4 main(float2 coord) {
                float d = sdf(coord);
                float inside = smoothstep(0.7, -0.7, d);
                if (inside <= 0.0) {
                    return half4(0.0);
                }
                float2 g = normalize(float2(sdf(coord + float2(1.0, 0.0)) - sdf(coord - float2(1.0, 0.0)),
                                            sdf(coord + float2(0.0, 1.0)) - sdf(coord - float2(0.0, 1.0)))
                                     + float2(1e-5));
                float t = clamp(-d / max(thick, 1.0), 0.0, 1.0);
                float h = sqrt(1.0 - (1.0 - t) * (1.0 - t));
                float2 sp = coord;
                if (d < 0.0) {
                    sp = coord - g * (1.0 - h) * thick * refr;
                }
                half3 acc = background.eval(sp).rgb;
                for (int i = 0; i < 4; i++) {
                    float a = float(i) * 1.570796;
                    acc += background.eval(sp + float2(cos(a), sin(a)) * 2.5).rgb;
                }
                half3 glass = acc / 5.0 * half(base);
                float edge = smoothstep(2.5, 0.0, abs(d));
                float2 L = normalize(float2(-0.5, 0.85));
                float hl = max(dot(g, L), 0.0) * (1.0 - t);
                half3 lit = glass + half3(edgeColor.rgb) * half(edge) * 0.9 + half(hl) * 0.25;
                return half4(lit * half(inside), half(inside));
            }
        """
    }
}
