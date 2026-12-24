package com.glassboard.keyboard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.Executors

/** Shared adaptive sample. Only brightness and an average colour are retained, never the screenshot. */
object ScreenProbe {
    @Volatile var connected = false
    @Volatile var active = false
    @Volatile var sampleTop = -1
    @Volatile var dark: Boolean? = null
    @Volatile var luminance = -1.0
    @Volatile var tint = 0

    /** Hysteresis prevents the keyboard theme from flickering around the midpoint. */
    fun update(lum: Double) {
        if (lum < 0) return
        luminance = lum
        dark = when (dark) {
            null -> lum < 128
            true -> lum <= 150
            false -> lum < 106
        }
    }
}

/**
 * Samples the area behind the keyboard for adaptive colours only.
 * Glass rendering itself does not depend on screenshots or this service.
 */
class ScreenProbeService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val tick = object : Runnable {
        override fun run() {
            if (ScreenProbe.active) capture()
            handler.postDelayed(this, 800L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ScreenProbe.connected = true
        handler.post(tick)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(tick)
        ScreenProbe.connected = false
        ScreenProbe.dark = null
        ScreenProbe.tint = 0
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        ScreenProbe.active = false
        ScreenProbe.connected = false
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun capture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val top = ScreenProbe.sampleTop
        if (top <= 0) return
        takeScreenshot(Display.DEFAULT_DISPLAY, executor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                try {
                    val hardware = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace) ?: return
                    val soft = try {
                        hardware.copy(Bitmap.Config.ARGB_8888, false)
                    } finally {
                        hardware.recycle()
                    }
                    if (soft != null) {
                        try {
                            ScreenProbe.update(sample(soft, top))
                        } finally {
                            soft.recycle()
                        }
                    }
                } finally {
                    result.hardwareBuffer.close()
                }
            }

            override fun onFailure(errorCode: Int) = Unit
        })
    }

    /** Reads sparse pixels from the strip directly above the keyboard. */
    private fun sample(bmp: Bitmap, top: Int): Double {
        val y0 = (top - 300).coerceIn(0, bmp.height - 1)
        val y1 = (top - 8).coerceIn(y0, bmp.height - 1)
        var sum = 0.0
        var n = 0
        var rs = 0.0
        var gs = 0.0
        var bs = 0.0
        var y = y0
        while (y <= y1) {
            var x = 0
            while (x < bmp.width) {
                val px = bmp.getPixel(x, y)
                sum += Style.luminance(px)
                rs += Color.red(px)
                gs += Color.green(px)
                bs += Color.blue(px)
                n++
                x += 12
            }
            y += 12
        }
        if (n == 0) return -1.0
        ScreenProbe.tint = Color.rgb((rs / n).toInt(), (gs / n).toInt(), (bs / n).toInt())
        return sum / n
    }
}
