package com.glassboard.keyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.LinearLayout
import android.widget.TextView

class GlassKeyboardService : InputMethodService() {

    private lateinit var root: LinearLayout
    private val repeatHandler = Handler(Looper.getMainLooper())

    private var lang = 0
    private var shifted = false
    private var symbols = false

    /** Accent variants shown above the keys after a long-press on a Polish letter. */
    private var accentChoices: List<String>? = null

    private val deleteRepeater = object : Runnable {
        override fun run() {
            deleteOne()
            repeatHandler.postDelayed(this, 55L)
        }
    }

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(8), dp(6), dp(10))
            background = panelBackground()
        }
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        symbols = false
        accentChoices = null
        // Auto-capitalise the first letter when the field asks for sentence capitalisation.
        shifted = info?.let {
            (it.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT &&
                (it.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
        } ?: false
        render()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        repeatHandler.removeCallbacks(deleteRepeater)
        super.onFinishInputView(finishingInput)
    }

    // ---------- rendering ----------

    private fun render() {
        root.removeAllViews()

        root.addView(TextView(this).apply {
            text = "GLASSBOARD  ·  ${Layouts.LANGUAGES[lang].first}"
            textSize = 10f
            letterSpacing = 0.18f
            setTextColor(c(0xBBFFFFFF))
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(22)))

        accentChoices?.let { root.addView(accentRow(it)) }

        val rows = if (symbols) Layouts.SYMBOLS else Layouts.LETTERS[lang]
        rows.forEach { root.addView(keyRow(it)) }
        root.addView(keyRow(listOf(if (symbols) "ABC" else "123", ",", "GLOBE", "SPACE", ".", "ENTER")))
    }

    private fun keyRow(keys: List<String>): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        keys.forEach { k ->
            addView(
                keyView(k),
                LinearLayout.LayoutParams(0, dp(50), weightOf(k)).apply {
                    setMargins(dp(3), dp(4), dp(3), dp(4))
                }
            )
        }
    }

    private fun accentRow(choices: List<String>): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        choices.forEach { variant ->
            addView(
                TextView(this@GlassKeyboardService).apply {
                    text = variant
                    textSize = 20f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    background = keyDrawable(special = true)
                    setOnClickListener {
                        tap()
                        currentInputConnection?.commitText(variant, 1)
                        afterCommit()
                    }
                },
                LinearLayout.LayoutParams(dp(52), dp(40)).apply { setMargins(dp(4), dp(2), dp(4), dp(4)) }
            )
        }
    }

    private fun keyView(k: String): View = TextView(this).apply {
        text = labelFor(k)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        isSingleLine = true
        textSize = when (k) {
            "SPACE" -> 12f
            "SHIFT", "BACK", "123", "ABC", "ENTER", "GLOBE" -> 16f
            else -> 20f
        }
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        background = keyDrawable(special = k in Layouts.SPECIAL)

        if (k == "BACK") {
            // Deletes on touch and keeps deleting while held.
            setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        tap()
                        deleteOne()
                        repeatHandler.postDelayed(deleteRepeater, 450L)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        repeatHandler.removeCallbacks(deleteRepeater)
                }
                true
            }
        } else {
            setOnClickListener { onKey(k) }
        }

        if (k == "GLOBE") {
            // Tap: cycle GlassBoard languages. Long-press: jump to the next system keyboard.
            setOnLongClickListener {
                tap()
                switchToNextInputMethod(false)
                true
            }
        }

        if (!symbols && lang == Layouts.PL_INDEX && Layouts.ACCENTS.containsKey(k)) {
            setOnLongClickListener {
                tap()
                val base = Layouts.ACCENTS.getValue(k)
                accentChoices = if (shifted) base.map { it.uppercase() } else base
                render()
                true
            }
        }
    }

    private fun labelFor(k: String): String = when (k) {
        "SHIFT" -> "⇧"
        "BACK" -> "⌫"
        "GLOBE" -> "🌐"
        "SPACE" -> Layouts.LANGUAGES[lang].second
        "ENTER" -> enterLabel()
        else -> if (shifted && k.length == 1) k.uppercase() else k
    }

    private fun weightOf(k: String): Float = when (k) {
        "SPACE" -> 4f
        "SHIFT", "BACK", "123", "ABC", "ENTER" -> 1.5f
        "GLOBE" -> 1.2f
        else -> 1f
    }

    // ---------- input handling ----------

    private fun onKey(k: String) {
        tap()
        val ic = currentInputConnection
        when (k) {
            "SHIFT" -> {
                shifted = !shifted
                render()
            }
            "123" -> {
                symbols = true
                render()
            }
            "ABC" -> {
                symbols = false
                render()
            }
            "GLOBE" -> {
                lang = (lang + 1) % Layouts.LANGUAGES.size
                shifted = false
                render()
            }
            "SPACE" -> {
                ic?.commitText(" ", 1)
                afterCommit()
            }
            "ENTER" -> {
                performEnter(ic)
                afterCommit()
            }
            else -> {
                ic?.commitText(if (shifted) k.uppercase() else k, 1)
                afterCommit()
            }
        }
    }

    /** Clears one-shot state (shift, accent row) after text is typed, redrawing only if needed. */
    private fun afterCommit() {
        val changed = shifted || accentChoices != null
        shifted = false
        accentChoices = null
        if (changed) render()
    }

    private fun deleteOne() {
        currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0)
    }

    private fun performEnter(ic: InputConnection?) {
        val info = currentInputEditorInfo
        val imeOptions = info?.imeOptions ?: 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val hasAction = action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        if (!noEnterAction && hasAction) {
            ic?.performEditorAction(action)
        } else {
            ic?.commitText("\n", 1)
        }
    }

    private fun enterLabel(): String {
        val imeOptions = currentInputEditorInfo?.imeOptions ?: 0
        return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> "Go"
            EditorInfo.IME_ACTION_SEARCH -> "🔍"
            EditorInfo.IME_ACTION_SEND -> "➤"
            EditorInfo.IME_ACTION_NEXT -> "→"
            EditorInfo.IME_ACTION_DONE -> "✓"
            else -> "↵"
        }
    }

    // ---------- feedback ----------

    private fun tap() {
        try {
            val vibrator = getSystemService(Vibrator::class.java) ?: return
            vibrator.vibrate(VibrationEffect.createOneShot(10, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
            // Haptics are optional; typing must keep working without them.
        }
    }

    // ---------- glass styling ----------

    /** Panel: deep translucent blue-grey, lit from the top, with a thin highlight edge. */
    private fun panelBackground() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(c(0xD9334263), c(0xF00D1424))
    ).apply {
        cornerRadii = floatArrayOf(
            dp(26).toFloat(), dp(26).toFloat(),
            dp(26).toFloat(), dp(26).toFloat(),
            0f, 0f, 0f, 0f
        )
        setStroke(dp(1), c(0x47FFFFFF))
    }

    /** Keys: frosted glass; special keys are tinted blue; pressed keys brighten. */
    private fun keyDrawable(special: Boolean): StateListDrawable {
        val normal = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (special) intArrayOf(c(0x66A8C7FF), c(0x3A4A6FA8))
            else intArrayOf(c(0x42FFFFFF), c(0x1AFFFFFF))
        ).apply {
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), c(0x59FFFFFF))
        }
        val pressed = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(c(0x99FFFFFF), c(0x55FFFFFF))
        ).apply {
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), c(0x80FFFFFF))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    private fun c(argb: Long): Int = argb.toInt()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
