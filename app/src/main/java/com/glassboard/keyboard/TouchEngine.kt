package com.glassboard.keyboard

import android.os.Handler
import kotlin.math.abs

/**
 * Low-latency, pointer-aware touch engine.
 *
 * Touch-down commits taps immediately. Each Android pointer owns independent state,
 * while visual pressed state is reference-counted per physical key. Gesture paths,
 * long presses, repeat actions and spacebar cursor movement are isolated per pointer.
 */
class TouchEngine(
    private val handler: Handler,
    private val keys: () -> List<Key>,
    private val sink: Sink
) {
    class Key(
        val token: String,
        val letter: Char?,
        val cx: Float,
        val cy: Float,
        val hw: Float,
        val hh: Float,
        val longable: Boolean,
        val tag: Any? = null
    )

    interface Sink {
        fun pressed(key: Key, down: Boolean)
        fun commit(token: String)
        fun preview(key: Key)
        fun dismissPreview()
        fun longPress(key: Key, letterCommitted: Boolean): Boolean
        fun cursorStep(dir: Int)
        fun glide(path: String)
        fun variantMove(x: Float, y: Float) {}
        fun variantRelease() {}
    }

    var longPressMs: Long = 400L
    var slopPx: Float = 24f
    var stepPx: Float = 9f

    private companion object {
        const val REPEAT_DELAY = 450L
        const val REPEAT_STEP = 55L
        const val WORD_REPEAT_STEP = 170L
        const val GLIDE_MIN = 3
        const val BACKSPACE_CHAR_REPEATS = 7
    }

    private inner class Pointer(val id: Int, val key: Key, x: Float, y: Float) {
        val startX = x
        val startY = y
        var lastX = x
        var swiped = false
        var longFired = false
        var spaceMoved = false
        var committedLetter = false
        var repeatCount = 0
        val path = StringBuilder()
        val longRun = Runnable { if (pointers[id] === this) fireLong(this) }
        val repeatRun = object : Runnable {
            override fun run() {
                if (pointers[id] !== this@Pointer) return
                repeatCount++
                sink.commit(if (repeatCount <= BACKSPACE_CHAR_REPEATS) "BACK" else "BACK_WORD")
                handler.postDelayed(
                    this,
                    if (repeatCount <= BACKSPACE_CHAR_REPEATS) REPEAT_STEP else WORD_REPEAT_STEP
                )
            }
        }
    }

    private val pointers = HashMap<Int, Pointer>()
    private val pressedCounts = HashMap<Any, Int>()
    private var multiPointerSession = false

    fun down(id: Int, x: Float, y: Float) {
        // Android may reuse a pointer id; retire stale state before accepting the new contact.
        if (pointers.containsKey(id)) up(id)
        if (pointers.isNotEmpty()) {
            multiPointerSession = true
            sink.dismissPreview()
        } else {
            multiPointerSession = false
        }

        // Geometry-only hit testing keeps the critical touch-down path deterministic and cheap.
        val key = resolve(x, y) ?: return
        val p = Pointer(id, key, x, y)
        pointers[id] = p
        press(key, true)

        when {
            key.letter != null -> {
                p.committedLetter = true
                p.path.append(key.letter)
                sink.commit(key.token)
                if (pointers.size == 1) sink.preview(key)
                handler.postDelayed(p.longRun, longPressMs)
            }
            key.token == "BACK" -> {
                sink.commit("BACK")
                handler.postDelayed(p.repeatRun, REPEAT_DELAY)
            }
            key.longable -> handler.postDelayed(p.longRun, longPressMs)
        }
    }

    fun move(id: Int, x: Float, y: Float) {
        val p = pointers[id] ?: return

        if (p.longFired) {
            sink.variantMove(x, y)
            return
        }

        if (p.committedLetter && !multiPointerSession) {
            val letter = resolve(x, y)?.letter
            if (letter != null && letter != p.path.lastOrNull()) p.path.append(letter)
        }

        if (p.key.token == "SPACE") {
            val dx = x - p.lastX
            if (abs(dx) >= stepPx) {
                p.spaceMoved = true
                handler.removeCallbacks(p.longRun)
                val steps = (abs(dx) / stepPx).toInt().coerceAtLeast(1)
                val dir = if (dx > 0f) 1 else -1
                repeat(steps.coerceAtMost(8)) { sink.cursorStep(dir) }
                p.lastX += dir * stepPx * steps
            }
        }

        if (!p.swiped && (abs(x - p.startX) > slopPx || abs(y - p.startY) > slopPx)) {
            p.swiped = true
            handler.removeCallbacks(p.longRun)
            sink.dismissPreview()
        }
    }

    fun up(id: Int) {
        val p = pointers.remove(id) ?: return
        handler.removeCallbacks(p.longRun)
        handler.removeCallbacks(p.repeatRun)
        press(p.key, false)

        // A long-press action owns the release; never emit a second tap.
        if (p.longFired) {
            sink.variantRelease()
            if (pointers.isEmpty()) multiPointerSession = false
            return
        }

        if (pointers.isEmpty()) sink.dismissPreview()
        val token = p.key.token
        when {
            p.committedLetter && p.swiped && !multiPointerSession &&
                p.path.length >= GLIDE_MIN -> sink.glide(p.path.toString())
            token == "SPACE" -> if (!p.spaceMoved) sink.commit("SPACE")
            token == "BACK" || p.committedLetter -> Unit
            else -> sink.commit(token)
        }
        if (pointers.isEmpty()) multiPointerSession = false
    }

    fun cancelAll() {
        val active = pointers.values.toList()
        active.forEach {
            handler.removeCallbacks(it.longRun)
            handler.removeCallbacks(it.repeatRun)
            press(it.key, false)
        }
        pointers.clear()
        multiPointerSession = false
        sink.dismissPreview()
    }

    private fun press(key: Key, down: Boolean) {
        // Tags are the actual key Views, so simultaneous contacts on one key do not
        // visually release it until the final finger leaves.
        val identity = key.tag ?: key.token
        val count = pressedCounts[identity] ?: 0
        if (down) {
            pressedCounts[identity] = count + 1
            if (count == 0) sink.pressed(key, true)
        } else if (count <= 1) {
            pressedCounts.remove(identity)
            if (count == 1) sink.pressed(key, false)
        } else {
            pressedCounts[identity] = count - 1
        }
    }

    private fun fireLong(p: Pointer) {
        if (pointers[p.id] !== p || p.swiped) return
        sink.dismissPreview()
        p.longFired = sink.longPress(p.key, p.committedLetter)
    }

    /** Normalised geometric hit testing; no dictionary or editor work on touch-down. */
    private fun resolve(x: Float, y: Float): Key? {
        val all = keys()
        if (all.isEmpty()) return null
        var best: Key? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (k in all) {
            val dx = ((x - k.cx) / maxOf(k.hw, 1f)).toDouble()
            val dy = ((y - k.cy) / maxOf(k.hh, 1f)).toDouble()
            val score = -0.5 * (dx * dx + dy * dy)
            if (score > bestScore) {
                bestScore = score
                best = k
            }
        }
        return best
    }
}
