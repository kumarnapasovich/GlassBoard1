package com.glassboard.keyboard

import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.TransitionDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

class GlassKeyboardService : InputMethodService() {

    private enum class Mode { LETTERS, SYMBOLS, MORE_SYMBOLS, EMOJI, SEARCH }

    private lateinit var root: LinearLayout
    private lateinit var suggestBar: LinearLayout
    private lateinit var keysBox: LinearLayout
    private lateinit var fadeView: View
    private lateinit var look: Look
    private lateinit var factory: KeyFactory
    private val suggestViews = mutableListOf<TextView>()
    private var suggestions: List<String> = emptyList()

    private val handler = Handler(Looper.getMainLooper())
    private val dictionaries = HashMap<String, Dictionary>()
    private val typingEngines = HashMap<String, TypingEngine>()
    private var click: ClickSound? = null

    private var enabledLangs: List<Layouts.Lang> = listOf(Layouts.ALL.getValue("en"))
    private var lang = 0
    private var mode = Mode.LETTERS
    private var shifted = false
    private var capsLock = false
    private var lastShiftTap = 0L
    private var lastSpaceTap = 0L
    private var sentenceCaps = false
    // Password and explicitly private editor fields must never be learned or exposed to suggestions/clipboard.
    private var sensitiveInput = false
    private var popupEnabled = true
    private var accentChoices: List<String>? = null
    private var popup: PopupWindow? = null

    // All touch handling lives in TouchEngine; this service only supplies key geometry and acts on decisions.
    // The word being typed, kept locally: the text field is updated asynchronously, so reading it back during fast typing can lag.
    private val wordBuf = StringBuilder()
    // Set when a variant is picked after a long press on a letter that was already typed.
    private var variantReplaces = false
    private var skinChoices: List<String>? = null
    private var emojiQuery = ""
    private var searchBox: LinearLayout? = null

    private val currentLang: Layouts.Lang
        get() = enabledLangs[lang.coerceIn(0, enabledLangs.size - 1)]

    private fun dictionary(): Dictionary {
        val l = currentLang
        return dictionaries.getOrPut(l.code) { Dictionary(this, l.code, l.alphabet) }
    }

    private fun typingEngine(): TypingEngine {
        val l = currentLang
        return typingEngines.getOrPut(l.code) { TypingEngine(this, dictionary(), l.code) }
    }

    private var lookDark: Boolean? = null

    /** Every second: if the brightness behind the keys changed side, rebuild the keys in the other theme. */
    private var lastTintRefreshAt = 0L

    private val adaptTick = object : Runnable {
        override fun run() {
            if (Prefs.bool(this@GlassKeyboardService, Prefs.ADAPTIVE) && ::keysBox.isInitialized) {
                val loc = IntArray(2)
                root.getLocationOnScreen(loc)
                ScreenProbe.sampleTop = loc[1]

                val sampled = ScreenProbe.dark
                if (sampled != null && sampled != lookDark) {
                    loadSettings()
                    render(animated = true)
                } else {
                    val tint = ScreenProbe.tint
                    val previous = look.edgeColor
                    val changedEnough = tint != 0 && (
                        abs(Color.red(tint) - Color.red(previous)) >= 20 ||
                        abs(Color.green(tint) - Color.green(previous)) >= 20 ||
                        abs(Color.blue(tint) - Color.blue(previous)) >= 20
                    )
                    val now = android.os.SystemClock.uptimeMillis()
                    if (changedEnough && now - lastTintRefreshAt >= 1400L) {
                        look = Look(this@GlassKeyboardService)
                        factory = KeyFactory(look)
                        render(animated = true)
                        lastTintRefreshAt = now
                    }
                }
                handler.postDelayed(this, 900L)
            }
        }
    }


    override fun onCreateInputView(): View {
        suggestBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (i in 0 until 3) {
            if (i > 0) {
                suggestBar.addView(
                    View(this).apply { setBackgroundColor(Color.argb(0x40, 128, 128, 128)) },
                    LinearLayout.LayoutParams(dp(1), dp(20))
                )
            }
            val tv = TextView(this).apply {
                textSize = 15f
                gravity = Gravity.CENTER
                isSingleLine = true
                setOnClickListener { pickSuggestion(i) }
            }
            suggestViews.add(tv)
            suggestBar.addView(tv, LinearLayout.LayoutParams(0, -1, 1f))
        }
        suggestBar.addView(
            View(this).apply { setBackgroundColor(Color.argb(0x40, 128, 128, 128)) },
            LinearLayout.LayoutParams(dp(1), dp(20))
        )
        suggestBar.addView(
            TextView(this).apply {
                text = "📋"
                textSize = 16f
                gravity = Gravity.CENTER
                setOnClickListener { pasteClipboard() }
            },
            LinearLayout.LayoutParams(dp(44), -1)
        )
        keysBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnTouchListener { _, e -> onKeysTouch(e) }
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(4), dp(3), 0)
            addView(suggestBar, LinearLayout.LayoutParams(-1, dp(36)))
            addView(keysBox, LinearLayout.LayoutParams(-1, -2))
            // Bottom fade: the panel melts into the dark area below the keys.
            fadeView = View(this@GlassKeyboardService)
            addView(fadeView, LinearLayout.LayoutParams(-1, dp(22)))
        }
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        wordBuf.clear()
        loadSettings()
        applyGlassWindow()
        ScreenProbe.active = Prefs.bool(this, Prefs.ADAPTIVE)
        handler.removeCallbacks(adaptTick)
        handler.post(adaptTick)
        mode = Mode.LETTERS
        capsLock = false
        accentChoices = null
        skinChoices = null
        sensitiveInput = info?.let(::isSensitiveInput) ?: false
        sentenceCaps = info?.let {
            (it.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT &&
                (it.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
        } ?: false
        shifted = needsAutoCap()
        render()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        handler.removeCallbacksAndMessages(null)
        touchEngine.cancelAll()
        wordBuf.clear()
        ScreenProbe.active = false
        dismissPopup()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        click?.release()
        click = null
        super.onDestroy()
    }

    private fun isSensitiveInput(info: EditorInfo): Boolean {
        val inputType = info.inputType
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val passwordField = when (inputClass) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
        val appRequestedPrivacy = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        val noSuggestions = inputClass == InputType.TYPE_CLASS_TEXT &&
            (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        return passwordField || appRequestedPrivacy || noSuggestions
    }

    private fun loadSettings() {
        look = Look(this)
        lookDark = look.dark
        factory = KeyFactory(look)
        touchEngine.longPressMs = Prefs.int(this, Prefs.LONG_PRESS).toLong()
        touchEngine.slopPx = dp(24).toFloat()
        touchEngine.stepPx = dp(9).toFloat()
        popupEnabled = Prefs.bool(this, Prefs.POPUP)
        enabledLangs = Layouts.enabled(Prefs.str(this, Prefs.LANGS))
        if (lang !in enabledLangs.indices) lang = 0
        click?.release()
        click = if (Prefs.bool(this, Prefs.SOUND)) ClickSound(Prefs.int(this, Prefs.SOUND_VOLUME)) else null
    }

    /** Transparent IME window; the blur behind it comes from the settings (Android 12+). */
    private fun applyGlassWindow() {
        val w = window?.window ?: return
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val enabled = Prefs.bool(this, Prefs.LIVE_GLASS)
            val radius = if (enabled) Prefs.int(this, Prefs.BLUR).coerceIn(0, 100) * 150 / 100 else 0
            try {
                if (radius > 0) {
                    w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                } else {
                    w.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                }
                w.setBackgroundBlurRadius(radius)
            } catch (_: Exception) {
                // Native blur is optional; the renderer keeps its glass fallback.
            }
        }
    }

    // ---------- rendering ----------

    private fun setPanelBackground(animated: Boolean) {
        val next = factory.panel()
        val previous = root.background
        if (!animated || previous == null) {
            root.background = next
            return
        }
        val transition = TransitionDrawable(arrayOf(previous, next)).apply {
            isCrossFadeEnabled = true
        }
        root.background = transition
        transition.startTransition(240)
    }

    private fun render(animated: Boolean = false) {
        dismissPopup()
        setPanelBackground(animated)
        fadeView.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, if (look.dark) Color.BLACK else Color.rgb(0xF2, 0xF2, 0xF7))
        )
        keysBox.removeAllViews()
        if (mode == Mode.EMOJI) {
            keysBox.addView(emojiPanel(), LinearLayout.LayoutParams(-1, dp(look.keyHeight * 4)))
        } else {
            accentChoices?.let { keysBox.addView(accentRow(it)) }
            if (mode == Mode.SEARCH) addSearchPanel()
            val rows = when (mode) {
                Mode.LETTERS, Mode.SEARCH -> currentLang.rows
                Mode.SYMBOLS -> Layouts.SYMBOLS1
                else -> Layouts.SYMBOLS2
            }
            if (mode == Mode.LETTERS && Prefs.bool(this, Prefs.NUMBER_ROW)) {
                keysBox.addView(keyRow(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")))
            }
            rows.forEach { keysBox.addView(keyRow(it)) }
            keysBox.addView(keyRow(bottomRow()))
        }
        if (animated) {
            keysBox.alpha = 0f
            keysBox.animate().alpha(1f).setDuration(140L).start()
        }
        updateSuggestions()
    }

    /** Gboard-inspired bottom row; the glass surface and key materials remain GlassBoard's. */
    private fun bottomRow(): List<String> =
        listOf(if (mode == Mode.LETTERS) "123" else "ABC", "EMOJI", ",", "SPACE", ".", "GLOBE", "ENTER")

    private fun keyRow(keys: List<String>): View = LinearLayout(this).apply {
        tag = "row"
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        // The middle QWERTY row is optically centred with half-key gutters, like Gboard.
        val indent = keys.size == 9 && keys.all { it.length == 1 && it[0].isLetter() }
        if (indent) addView(View(this@GlassKeyboardService), LinearLayout.LayoutParams(0, 1, 0.5f))
        keys.forEach { k ->
            addView(keyView(k), LinearLayout.LayoutParams(0, dp(look.keyHeight), weightOf(k)))
        }
        if (indent) addView(View(this@GlassKeyboardService), LinearLayout.LayoutParams(0, 1, 0.5f))
    }

    private fun accentRow(choices: List<String>): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        choices.forEach { variant ->
            addView(
                TextView(this@GlassKeyboardService).apply {
                    text = variant
                    textSize = look.font
                    setTextColor(look.textColor)
                    gravity = Gravity.CENTER
                    background = factory.key(action = false, special = false)
                    setOnClickListener {
                        feedback(ClickSound.Kind.LETTER)
                        currentInputConnection?.commitText(variant, 1)
                        accentChoices = null
                        shifted = capsLock || needsAutoCap()
                        render()
                    }
                },
                LinearLayout.LayoutParams(dp(50), dp(look.keyHeight))
            )
        }
    }

    /**
     * Layered keycap: the main glyph stays centred while a tiny corner hint shows
     * the secondary character, matching the familiar Gboard affordance.
     */
    private fun keyView(k: String): View {
        val action = k == "ENTER" && hasEnterAction()
        val special = k in Layouts.SPECIAL
        val color = if (action) Color.WHITE else look.textColor
        val icon = iconFor(k, color)
        val primary = TextView(this).apply {
            gravity = Gravity.CENTER
            isSingleLine = true
            setTextColor(color)
            textSize = when (k) {
                "SPACE" -> 12f
                "123", "ABC", "#+=", "ENTER" -> 15f
                in Layouts.SPECIAL -> 15f
                else -> look.font
            }
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            text = if (icon != null) "" else labelFor(k)
            if (icon != null) setCompoundDrawablesWithIntrinsicBounds(null, icon, null, null)
        }
        val hint = when (mode) {
            Mode.LETTERS -> Layouts.ALT[k]
            Mode.SYMBOLS, Mode.MORE_SYMBOLS -> Layouts.LONG_PRESS_ALT[k]?.firstOrNull()
            else -> null
        }
        return FrameLayout(this).apply {
            tag = k
            background = factory.key(action, special)
            addView(primary, FrameLayout.LayoutParams(-1, -1))
            if (!special && !hint.isNullOrEmpty()) {
                addView(TextView(this@GlassKeyboardService).apply {
                    text = hint
                    textSize = 8f
                    alpha = 0.62f
                    setTextColor(color)
                    gravity = Gravity.TOP or Gravity.END
                    setPadding(0, dp(1), dp(3), 0)
                    includeFontPadding = false
                }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
            }
        }
    }

    private fun iconFor(k: String, color: Int): KeyIcon? = when (k) {
        "SHIFT" -> factory.icon(KeyIcon.Kind.SHIFT, color, if (capsLock) 2 else if (shifted) 1 else 0)
        "BACK" -> factory.icon(KeyIcon.Kind.BACK, color)
        "GLOBE" -> factory.icon(KeyIcon.Kind.GLOBE, color)
        "EMOJI" -> factory.icon(KeyIcon.Kind.EMOJI, color)
        "ENTER" -> factory.icon(
            when (enterAction()) {
                EditorInfo.IME_ACTION_SEARCH -> KeyIcon.Kind.SEARCH
                EditorInfo.IME_ACTION_SEND -> KeyIcon.Kind.SEND
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT -> KeyIcon.Kind.GO
                EditorInfo.IME_ACTION_DONE -> KeyIcon.Kind.DONE
                else -> KeyIcon.Kind.RETURN
            },
            color
        )
        else -> null
    }

    private fun labelFor(k: String): String = when (k) {
        "SPACE" -> currentLang.title
        else -> displayChar(k)
    }

    private fun displayChar(k: String): String =
        if ((shifted || capsLock) && mode == Mode.LETTERS && k.length == 1) k.uppercase() else k

    private fun weightOf(k: String): Float = when (k) {
        "SPACE" -> 4.2f
        "SHIFT", "BACK", "123", "ABC", "#+=", "ENTER" -> 1.45f
        "GLOBE", "EMOJI" -> 0.95f
        "," , "." -> 0.8f
        else -> 1f
    }

    // ---------- touch: TouchEngine decides, this section gives it keys and acts on results ----------

    private val touchEngine: TouchEngine by lazy {
        TouchEngine(
            handler = handler,
            keys = ::touchKeys,
            prefix = ::touchPrefix,
            prior = { dictionary().nextLetters(it) },
            sink = touchSink
        )
    }

    /** Every key currently on screen, in pixels relative to the key area. */
    private fun touchKeys(): List<TouchEngine.Key> {
        val out = ArrayList<TouchEngine.Key>()
        for (i in 0 until keysBox.childCount) {
            val row = keysBox.getChildAt(i) as? LinearLayout ?: continue
            if (row.tag != "row") continue
            val cy = row.top + row.height / 2f
            for (j in 0 until row.childCount) {
                val key = row.getChildAt(j)
                val token = key.tag as? String ?: continue // Skip the visual gutters of centred rows.
                val letter = if (mode == Mode.LETTERS && token.length == 1 && token[0].isLetter()) token[0] else null
                out += TouchEngine.Key(
                    token = token,
                    letter = letter,
                    cx = row.left + key.left + key.width / 2f,
                    cy = cy,
                    hw = key.width / 2f,
                    hh = key.height / 2f,
                    longable = canLongPress(token),
                    tag = key
                )
            }
        }
        return out
    }

    private val touchSink = object : TouchEngine.Sink {
        override fun pressed(key: TouchEngine.Key, down: Boolean) {
            press(key.tag as View, down)
            if (down) feedback(soundFor(key.token))
        }

        override fun commit(token: String) {
            // Backspace is an action, not text: delete one character, or one word while held (driven by TouchEngine).
            when (token) {
                "BACK" -> deleteOne()
                "BACK_WORD" -> deleteWord()
                else -> onKey(token)
            }
        }

        override fun preview(key: TouchEngine.Key) {
            if (popupEnabled) showPopup(key.tag as View, displayChar(key.token))
        }

        override fun dismissPreview() = dismissPopup()

        override fun longPress(key: TouchEngine.Key, letterCommitted: Boolean): Boolean =
            handleLongPress(key, letterCommitted)

        override fun cursorStep(dir: Int) =
            sendDownUpKeyEvents(if (dir > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)

        override fun glide(path: String) = commitGlide(path, replaceFirst = true)
    }

    private fun onKeysTouch(e: MotionEvent): Boolean {
        if (mode == Mode.EMOJI) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                touchEngine.down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) touchEngine.move(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP -> touchEngine.up(e.getPointerId(0))
            MotionEvent.ACTION_POINTER_UP -> touchEngine.up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> touchEngine.cancelAll()
        }
        return true
    }

    private fun canLongPress(token: String): Boolean =
        token == "GLOBE" ||
            (token == "SPACE" && enabledLangs.size > 1) ||
            (mode == Mode.LETTERS && token.length == 1 && token[0].isLetter()) ||
            token in Layouts.LONG_PRESS_ALT

    /** Returns true if the long press opened something, so the release does not also type. */
    private fun handleLongPress(key: TouchEngine.Key, letterCommitted: Boolean): Boolean {
        when (key.token) {
            "GLOBE" -> {
                switchToNextInputMethod(false)
                return true
            }
            "SPACE" -> {
                lang = (lang + 1) % enabledLangs.size
                shifted = capsLock || needsAutoCap()
                feedback(ClickSound.Kind.MODIFIER)
                render(animated = true)
                return true
            }
        }
        val variants = (listOfNotNull(Layouts.ALT[key.token]) +
            (currentLang.accents[key.token] ?: emptyList()) +
            (Layouts.LONG_PRESS_ALT[key.token] ?: emptyList())).distinct()
        if (variants.isEmpty()) return false
        feedback(ClickSound.Kind.LETTER)
        val choices = if (shifted || capsLock) variants.map { it.uppercase() } else variants
        // The base letter was typed on touch-down; a picked variant replaces it.
        variantReplaces = letterCommitted
        showVariantsPopup(key.tag as View, choices)
        return true
    }

    /** Springy squash on press, bounce back on release. */
    private fun press(v: View, down: Boolean) {
        v.animate().cancel()
        val s = if (down) 0.92f else 1f
        v.animate()
            .scaleX(s)
            .scaleY(s)
            .setDuration(if (down) 60L else 160L)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()
    }

    // ---------- input ----------

    private fun onKey(k: String) {
        dismissPopup()
        if (mode == Mode.SEARCH) {
            when {
                k == "SPACE" -> {
                    emojiQuery += " "
                    fillSearch()
                    return
                }
                k == "ENTER" -> {
                    mode = Mode.EMOJI
                    render(animated = true)
                    return
                }
                k.length == 1 -> {
                    emojiQuery += k
                    if (shifted) {
                        shifted = false
                        render()
                    } else {
                        fillSearch()
                    }
                    return
                }
            }
        }
        val ic = currentInputConnection
        if (k == "SPACE" || k == "ENTER" || (k.length == 1 && !k[0].isLetter())) wordBuf.clear()
        when (k) {
            "SHIFT" -> {
                val now = System.currentTimeMillis()
                when {
                    capsLock -> {
                        capsLock = false
                        shifted = false
                    }
                    now - lastShiftTap < 350L -> {
                        capsLock = true
                        shifted = true
                    }
                    else -> shifted = !shifted
                }
                lastShiftTap = now
                render()
            }
            "123" -> {
                mode = Mode.SYMBOLS
                render(animated = true)
            }
            "#+=" -> {
                mode = Mode.MORE_SYMBOLS
                render(animated = true)
            }
            "ABC" -> {
                mode = if (mode == Mode.SEARCH) Mode.EMOJI else Mode.LETTERS
                render(animated = true)
            }
            "EMOJI" -> {
                mode = Mode.EMOJI
                render(animated = true)
            }
            "GLOBE" -> {
                lang = (lang + 1) % enabledLangs.size
                shifted = capsLock || needsAutoCap()
                render(animated = true)
            }
            "SPACE" -> handleSpace(ic)
            "ENTER" -> {
                performEnter(ic)
                afterCommit()
            }
            else -> {
                val out = if (shifted || capsLock) k.uppercase() else k
                ic?.commitText(out, 1)
                if (out.length == 1 && out[0].isLetter()) wordBuf.append(out) else wordBuf.clear()
                afterCommit()
            }
        }
    }

    /** Double space gives ". "; a normal space finishes the word (autocorrect and learning). */
    private fun handleSpace(ic: InputConnection?) {
        val now = System.currentTimeMillis()
        val before = ic?.getTextBeforeCursor(2, 0)?.toString() ?: ""
        if (!sensitiveInput && Prefs.bool(this, Prefs.DOUBLE_SPACE) && now - lastSpaceTap < 600L &&
            before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()
        ) {
            ic?.deleteSurroundingText(1, 0)
            ic?.commitText(". ", 1)
            lastSpaceTap = 0L
        } else {
            finishWord(ic)
            ic?.commitText(" ", 1)
            lastSpaceTap = now
        }
        afterCommit()
    }

    private fun finishWord(ic: InputConnection?) {
        if (sensitiveInput) return
        val word = currentWord()
        if (word.length < 2) return
        val previous = previousWord()
        val dict = dictionary()
        val engine = typingEngine()
        val lower = word.lowercase()
        val protectedCapitalization = word.firstOrNull()?.isUpperCase() == true && previous.isNotEmpty()
        if (Prefs.bool(this, Prefs.AUTOCORRECT) &&
            word.length >= 3 &&
            !protectedCapitalization &&
            !dict.contains(lower)
        ) {
            val fixed = engine.correct(lower, previous)
            if (fixed != null) {
                val out = if (word[0].isUpperCase()) fixed.replaceFirstChar { it.uppercase() } else fixed
                ic?.deleteSurroundingText(word.length, 0)
                ic?.commitText(out, 1)
                engine.learn(fixed, previous)
                return
            }
        }
        engine.learn(lower, previous)
    }

    /** Swipe typing: the letters the finger passed over become the best matching word. */
    private fun commitGlide(path: String, replaceFirst: Boolean) {
        if (sensitiveInput) return
        val ic = currentInputConnection ?: return
        val word = dictionary().glide(path) ?: return
        if (replaceFirst) ic.deleteSurroundingText(1, 0)
        val previous = previousWord()
        val out = if (shifted || capsLock) word.replaceFirstChar { it.uppercase() } else word
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
        val lead = if (before.isNotEmpty() && !before[0].isWhitespace()) " " else ""
        feedback(ClickSound.Kind.LETTER)
        ic.commitText("$lead$out ", 1)
        wordBuf.clear()
        typingEngine().learn(word, previous)
        lastSpaceTap = 0L
        afterCommit()
    }

    private fun pickSuggestion(i: Int) {
        if (sensitiveInput) return
        val s = suggestions.getOrNull(i) ?: return
        val ic = currentInputConnection ?: return
        val typed = currentWord()
        val previous = previousWord()
        feedback(ClickSound.Kind.LETTER)
        ic.deleteSurroundingText(typed.length, 0)
        val fixed = if (typed.isNotEmpty() && typed[0].isUpperCase()) {
            s.replaceFirstChar { it.uppercase() }
        } else s
        ic.commitText("$fixed ", 1)
        wordBuf.clear()
        if (fixed.any(Char::isWhitespace)) {
            typingEngine().learnPhrase(fixed, previous)
        } else {
            typingEngine().learn(fixed, previous)
        }
        lastSpaceTap = 0L
        afterCommit()
    }

    /** Clears one-shot shift and accent state after typing; redraws keys only when something changed. */
    private fun afterCommit() {
        val prevShifted = shifted
        val prevAccent = accentChoices != null
        accentChoices = null
        shifted = capsLock || needsAutoCap()
        if (prevShifted != shifted || prevAccent) render() else updateSuggestions()
    }

    /** Inserts the current clipboard text, if there is any. */
    private fun pasteClipboard() {
        if (sensitiveInput) return
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrEmpty()) return
        feedback(ClickSound.Kind.LETTER)
        currentInputConnection?.commitText(text, 1)
        afterCommit()
    }

    /** Deletes the word before the cursor, with the spaces after it. Used while Backspace is held. */
    private fun deleteWord() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        val n = WORD_TAIL.find(before)?.value?.length ?: 0
        if (n == 0) {
            deleteOne()
            return
        }
        ic.deleteSurroundingText(n, 0)
        wordBuf.clear()
        updateSuggestions()
    }

    /** The word being typed, from the local buffer; falls back to the text field when the buffer is empty. */
    private fun touchPrefix(): String = wordBuf.toString().ifEmpty { currentWord() }

    private fun deleteOne() {
        if (wordBuf.isNotEmpty()) wordBuf.setLength(wordBuf.length - 1)
        if (mode == Mode.SEARCH) {
            emojiQuery = emojiQuery.dropLast(1)
            fillSearch()
            return
        }
        currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0)
        updateSuggestions()
    }

    /** The letters right before the cursor. */
    private fun currentWord(): String {
        val before = currentInputConnection?.getTextBeforeCursor(40, 0)?.toString() ?: return ""
        return WORD_END.find(before)?.value ?: ""
    }

    /** The completed word immediately before the word currently being edited. */
    private fun previousWord(): String {
        val before = currentInputConnection?.getTextBeforeCursor(100, 0)?.toString() ?: return ""
        val current = currentWord()
        val completed = if (current.isNotEmpty() && before.endsWith(current)) {
            before.dropLast(current.length)
        } else before
        val normalized = completed.trimEnd().replace(Regex("[^\\p{L}]+$"), "")
        return WORD_END.find(normalized)?.value?.lowercase() ?: ""
    }

    private fun updateSuggestions() {
        val enabled = !sensitiveInput && Prefs.bool(this, Prefs.SUGGEST) && mode == Mode.LETTERS
        suggestions = if (!enabled) {
            emptyList()
        } else {
            val typed = touchPrefix()
            val engine = typingEngine()
            val previous = previousWord()
            val ranked = if (typed.isEmpty()) {
                engine.suggestPhrases("", previous, 3)
            } else {
                engine.suggest(typed, previous, 3)
            }
            if (typed.isEmpty()) ranked else {
                (listOf(typed) + ranked.filterNot { it.equals(typed, ignoreCase = true) }).take(3)
            }
        }
        suggestViews.forEachIndexed { i, tv ->
            tv.text = suggestions.getOrNull(i) ?: ""
            tv.setTextColor(look.textColor)
            tv.typeface = if (i == 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun needsAutoCap(): Boolean {
        if (!sentenceCaps || !Prefs.bool(this, Prefs.AUTO_CAP)) return false
        val before = currentInputConnection?.getTextBeforeCursor(3, 0)?.toString() ?: return true
        return before.isBlank() || before.endsWith("\n") || SENTENCE_END.containsMatchIn(before)
    }

    private fun enterAction(): Int {
        val opts = currentInputEditorInfo?.imeOptions ?: 0
        if ((opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return EditorInfo.IME_ACTION_NONE
        return opts and EditorInfo.IME_MASK_ACTION
    }

    private fun hasEnterAction(): Boolean {
        val a = enterAction()
        return a != EditorInfo.IME_ACTION_NONE && a != EditorInfo.IME_ACTION_UNSPECIFIED
    }

    private fun performEnter(ic: InputConnection?) {
        if (hasEnterAction()) ic?.performEditorAction(enterAction()) else ic?.commitText("\n", 1)
    }

    // ---------- emoji panel ----------

    private fun emojiPanel(): View {
        val recent = Prefs.str(this, Prefs.RECENT).split(" ").filter { it.isNotEmpty() }
        val cats: List<Pair<String, List<String>>> = listOf("🕘" to recent) + Emoji.CATEGORIES
        emojiCategory = emojiCategory.coerceIn(0, cats.size - 1)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tabs.addView(smallKey("ABC") {
            mode = Mode.LETTERS
            render(animated = true)
        }, LinearLayout.LayoutParams(0, dp(38), 1.6f))
        tabs.addView(TextView(this).apply {
            text = "🔍"
            textSize = 16f
            gravity = Gravity.CENTER
            setOnClickListener {
                mode = Mode.SEARCH
                emojiQuery = ""
                render(animated = true)
            }
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        cats.forEachIndexed { i, cat ->
            tabs.addView(TextView(this).apply {
                text = cat.first
                textSize = 18f
                gravity = Gravity.CENTER
                alpha = if (i == emojiCategory) 1f else 0.45f
                setOnClickListener {
                    emojiCategory = i
                    render()
                }
            }, LinearLayout.LayoutParams(0, dp(38), 1f))
        }
        tabs.addView(smallKey("⌫") { deleteOne() }, LinearLayout.LayoutParams(0, dp(38), 1.6f))

        val items = cats[emojiCategory].second
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) {
            grid.addView(TextView(this).apply {
                text = "Здесь будут недавние эмодзи"
                setTextColor(look.textColor)
                gravity = Gravity.CENTER
                setPadding(0, dp(20), 0, 0)
            })
        }
        items.chunked(8).forEach { chunk ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { e ->
                row.addView(TextView(this).apply {
                    text = e
                    textSize = 24f
                    gravity = Gravity.CENTER
                    setOnClickListener { insertEmoji(e) }
                    setOnLongClickListener {
                        Emoji.toneVariants(e)?.let {
                            skinChoices = it
                            render()
                        }
                        true
                    }
                }, LinearLayout.LayoutParams(0, dp(look.keyHeight), 1f))
            }
            repeat(8 - chunk.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(look.keyHeight), 1f))
            }
            grid.addView(row)
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            skinChoices?.let { choices ->
                addView(LinearLayout(this@GlassKeyboardService).apply {
                    orientation = LinearLayout.HORIZONTAL
                    choices.forEach { v ->
                        addView(TextView(this@GlassKeyboardService).apply {
                            text = v
                            textSize = 24f
                            gravity = Gravity.CENTER
                            setOnClickListener { insertEmoji(v) }
                        }, LinearLayout.LayoutParams(0, dp(38), 1f))
                    }
                }, LinearLayout.LayoutParams(-1, dp(38)))
            }
            addView(tabs, LinearLayout.LayoutParams(-1, dp(38)))
            addView(
                ScrollView(this@GlassKeyboardService).apply { addView(grid) },
                LinearLayout.LayoutParams(-1, dp(look.keyHeight * 4 - 38))
            )
        }
    }

    /** Search panel: results sit above the letter keys; typed letters go to the query. */
    private fun addSearchPanel() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        searchBox = box
        keysBox.addView(
            ScrollView(this).apply { addView(box) },
            LinearLayout.LayoutParams(-1, dp(look.keyHeight * 2))
        )
        fillSearch()
    }

    private fun fillSearch() {
        val box = searchBox ?: return
        box.removeAllViews()
        box.addView(TextView(this).apply {
            text = if (emojiQuery.isEmpty()) "Поиск эмодзи: напишите слово" else "🔍 $emojiQuery"
            textSize = 14f
            setTextColor(look.textColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        })
        if (emojiQuery.isEmpty()) return
        val found = Emoji.search(emojiQuery)
        if (found.isEmpty()) {
            box.addView(TextView(this).apply {
                text = "Ничего не найдено"
                setTextColor(look.textColor)
                gravity = Gravity.CENTER
            })
            return
        }
        found.chunked(8).forEach { chunk ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { e ->
                row.addView(TextView(this).apply {
                    text = e
                    textSize = 24f
                    gravity = Gravity.CENTER
                    setOnClickListener { insertEmoji(e) }
                }, LinearLayout.LayoutParams(0, dp(look.keyHeight), 1f))
            }
            repeat(8 - chunk.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(look.keyHeight), 1f))
            }
            box.addView(row)
        }
    }

    private fun smallKey(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(look.textColor)
        background = factory.key(action = false, special = true)
        setOnClickListener { onClick() }
    }

    private fun insertEmoji(e: String) {
        skinChoices = null
        feedback(ClickSound.Kind.LETTER)
        currentInputConnection?.commitText(e, 1)
        val recent = (listOf(e) + Prefs.str(this, Prefs.RECENT).split(" ").filter { it.isNotEmpty() && it != e })
            .take(24)
        Prefs.setStr(this, Prefs.RECENT, recent.joinToString(" "))
    }

    // ---------- popups and feedback ----------

    private var emojiCategory = 0

    private fun showPopup(anchor: View, text: String) {
        dismissPopup()
        if (anchor.windowToken == null) return
        val w = dp(54)
        val h = dp(62)
        val bubble = TextView(this).apply {
            this.text = text
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(look.textColor)
            background = factory.key(action = false, special = false)
            scaleX = 0.6f
            scaleY = 0.6f
            animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
        }
        val pw = PopupWindow(bubble, w, h, false).apply {
            isTouchable = false
            isClippingEnabled = false
        }
        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        pw.showAtLocation(anchor, Gravity.NO_GRAVITY, loc[0] + anchor.width / 2 - w / 2, loc[1] - h - dp(4))
        popup = pw
    }

    /** Touchable Gboard-style strip: tap an alternative to insert it without changing layouts. */
    private fun showVariantsPopup(anchor: View, variants: List<String>) {
        if (anchor.windowToken == null || variants.isEmpty()) return
        val itemWidth = dp(46)
        val height = dp(54)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(3), dp(4), dp(3))
            background = GradientDrawable().apply {
                cornerRadius = dp(15).toFloat()
                setColor(if (look.dark) Color.rgb(0x24, 0x28, 0x32) else Color.rgb(0xF5, 0xF6, 0xFA))
                setStroke(dp(1), Style.withAlpha(look.edgeColor, 0xA0))
            }
        }
        variants.take(8).forEach { variant ->
            row.addView(TextView(this).apply {
                text = variant
                textSize = 21f
                gravity = Gravity.CENTER
                setTextColor(look.textColor)
                background = factory.key(action = false, special = false)
                setOnClickListener {
                    feedback(ClickSound.Kind.LETTER)
                    if (variantReplaces) {
                        currentInputConnection?.deleteSurroundingText(1, 0)
                        variantReplaces = false
                    }
                    currentInputConnection?.commitText(variant, 1)
                    dismissPopup()
                    afterCommit()
                }
            }, LinearLayout.LayoutParams(itemWidth, -1).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            })
        }
        val width = itemWidth * variants.take(8).size + dp(12)
        val pw = PopupWindow(row, width, height, true).apply {
            isOutsideTouchable = true
            isClippingEnabled = false
            elevation = dp(12).toFloat()
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val x = (loc[0] + anchor.width / 2 - width / 2).coerceAtLeast(dp(4))
        pw.showAtLocation(anchor, Gravity.NO_GRAVITY, x, (loc[1] - height - dp(5)).coerceAtLeast(dp(4)))
        popup = pw
    }

    private fun dismissPopup() {
        popup?.dismiss()
        popup = null
    }

    private fun soundFor(token: String): ClickSound.Kind = when (token) {
        "SPACE" -> ClickSound.Kind.SPACE
        "BACK" -> ClickSound.Kind.DELETE
        "ENTER" -> ClickSound.Kind.ACTION
        "SHIFT", "123", "ABC", "#+=", "EMOJI", "GLOBE" -> ClickSound.Kind.MODIFIER
        else -> ClickSound.Kind.LETTER
    }

    /** Sound and vibration for one key press. */
    private fun feedback(kind: ClickSound.Kind) {
        if (Prefs.bool(this, Prefs.SOUND)) click?.play(kind)
        val strength = Prefs.int(this, Prefs.HAPTIC)
        if (strength > 0) {
            try {
                val vibrator = getSystemService(Vibrator::class.java) ?: return
                vibrator.vibrate(VibrationEffect.createOneShot(strength.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
            } catch (_: Exception) {
                // Haptics are optional.
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private val WORD_END = Regex("\\p{L}+$")
        private val WORD_TAIL = Regex("(\\s+$|\\S+\\s*$)")
        private val SENTENCE_END = Regex("[.!?]\\s+$")
    }
}
