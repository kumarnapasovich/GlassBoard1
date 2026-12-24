package com.glassboard.keyboard

import android.content.ClipboardManager
import android.content.ClipDescription
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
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
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors
import kotlin.math.abs

class GlassKeyboardService : InputMethodService() {

    private enum class Mode { LETTERS, SYMBOLS, MORE_SYMBOLS, EMOJI, SEARCH, CLIPBOARD }

    private lateinit var root: LinearLayout
    private lateinit var suggestBar: LinearLayout
    private lateinit var keysBox: LinearLayout
    private lateinit var fadeView: View
    private lateinit var look: Look
    private lateinit var factory: KeyFactory
    private val suggestViews = mutableListOf<TextView>()
    private lateinit var undoView: TextView
    private var lastCorrection: Pair<String, String>? = null
    private var suggestions: List<String> = emptyList()

    private val handler = Handler(Looper.getMainLooper())
    private val typingExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "GlassBoard-Typing").apply { isDaemon = true }
    }
    @Volatile private var suggestionGeneration = 0
    private val dictionaries = HashMap<String, Dictionary>()
    private val typingEngines = HashMap<String, TypingEngine>()
    private val clipboardHistory by lazy { ClipboardHistory(this) }
    private val clipboardManager by lazy { getSystemService(ClipboardManager::class.java) }
    private val clipboardWatcher = ClipboardManager.OnPrimaryClipChangedListener { captureClipboard() }
    private var click: ClickSound? = null

    private var enabledLangs: List<Layouts.Lang> = listOf(Layouts.ALL.getValue("en"))
    private var lang = 0
    private var mode = Mode.LETTERS
    private var shifted = false
    private var capsLock = false
    private var lastShiftTap = 0L
    private var lastSpaceTap = 0L
    private var sentenceCaps = false
    private var popupEnabled = true
    private var accentChoices: List<String>? = null
    private var popup: PopupWindow? = null
    private var variantPopupChoices: List<String> = emptyList()
    private var variantPopupViews: List<TextView> = emptyList()
    private var variantSelected = -1
    private var variantLeft = 0f
    private var variantTop = 0f
    private var variantWidth = 0f
    private var variantHeight = 0f

    // All touch handling lives in TouchEngine; this service only supplies key geometry and acts on decisions.
    // Set when a variant is picked after a long press on a letter that was already typed.
    private var variantReplaces = false
    private var skinChoices: List<String>? = null
    private var emojiQuery = ""
    private var searchBox: LinearLayout? = null

    private val currentLang: Layouts.Lang
        get() = enabledLangs[lang.coerceIn(0, enabledLangs.size - 1)]

    private fun dictionary(language: Layouts.Lang = currentLang): Dictionary =
        dictionaries.getOrPut(language.code) { Dictionary(this, language.code, language.alphabet) }

    private fun typingEngine(language: Layouts.Lang = currentLang): TypingEngine =
        typingEngines.getOrPut(language.code) { TypingEngine(this, dictionary(language), language.code) }

    private fun languageForWord(word: String): Layouts.Lang {
        val lower = word.lowercase()
        val cyrillic = lower.any { it in 'а'..'я' || it in "іїєґ" }
        if (cyrillic) {
            val code = if (lower.any { it in "іїєґ" }) "uk" else "ru"
            return enabledLangs.firstOrNull { it.code == code } ?: Layouts.ALL.getValue(code)
        }
        return currentLang.takeIf { it.code !in setOf("ru", "uk") }
            ?: enabledLangs.firstOrNull { it.code !in setOf("ru", "uk") }
            ?: Layouts.ALL.getValue("en")
    }

    private var lookDark: Boolean? = null

    /** Every second: if the brightness behind the keys changed side, rebuild the keys in the other theme. */
    private val adaptTick = object : Runnable {
        override fun run() {
            if (Prefs.bool(this@GlassKeyboardService, Prefs.ADAPTIVE) && ::keysBox.isInitialized) {
                val loc = IntArray(2)
                root.getLocationOnScreen(loc)
                ScreenProbe.sampleTop = loc[1]
                ScreenProbe.panelHeight = root.height
                val sampled = ScreenProbe.dark
                if (sampled != null && sampled != lookDark) {
                    loadSettings()
                    render()
                } else {
                    // Same theme, but the colour behind the keys may have changed: refresh the panel edge only.
                    look = Look(this@GlassKeyboardService)
                    factory = KeyFactory(look)
                    root.background = factory.panel()
                }
                handler.postDelayed(this, 900L)
            }
        }
    }


    override fun onCreateInputView(): View {
        Emoji.load(this)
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
                setOnClickListener { mode = Mode.CLIPBOARD; render(animated = true) }
            },
            LinearLayout.LayoutParams(dp(44), -1)
        )
        undoView = TextView(this).apply {
            text = ""
            textSize = 18f
            gravity = Gravity.CENTER
            setOnClickListener { undoLastCorrection() }
        }
        suggestBar.addView(undoView, LinearLayout.LayoutParams(dp(34), -1))
        renderUndoView()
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
        loadSettings()
        applyGlassWindow()
        ScreenProbe.active = Prefs.bool(this, Prefs.ADAPTIVE)
        handler.removeCallbacks(adaptTick)
        handler.post(adaptTick)
        if (Prefs.bool(this, Prefs.CLIPBOARD_HISTORY)) {
            try { clipboardManager?.addPrimaryClipChangedListener(clipboardWatcher) } catch (_: Exception) { }
        }
        mode = Mode.LETTERS
        lastCorrection = null
        renderUndoView()
        capsLock = false
        accentChoices = null
        skinChoices = null
        sentenceCaps = info?.let {
            (it.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT &&
                (it.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
        } ?: false
        shifted = needsAutoCap()
        render()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        suggestionGeneration++
        lastCorrection = null
        renderUndoView()
        handler.removeCallbacksAndMessages(null)
        touchEngine.cancelAll()
        ScreenProbe.active = false
        try { clipboardManager?.removePrimaryClipChangedListener(clipboardWatcher) } catch (_: Exception) { }
        dismissPopup()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        suggestionGeneration++
        typingExecutor.shutdownNow()
        click?.release()
        click = null
        super.onDestroy()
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
            val radius = Prefs.int(this, Prefs.BLUR) * 150 / 100
            try {
                w.setBackgroundBlurRadius(radius)
            } catch (_: Exception) {
                // Blur is optional.
            }
        }
    }

    // ---------- rendering ----------

    private fun render(animated: Boolean = false) {
        dismissPopup()
        root.background = factory.panel()
        fadeView.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, if (look.dark) Color.BLACK else Color.rgb(0xF2, 0xF2, 0xF7))
        )
        keysBox.removeAllViews()
        if (mode == Mode.EMOJI) {
            keysBox.addView(emojiPanel(), LinearLayout.LayoutParams(-1, dp(look.keyHeight * 4)))
        } else if (mode == Mode.CLIPBOARD) {
            keysBox.addView(clipboardPanel(), LinearLayout.LayoutParams(-1, dp(look.keyHeight * 4)))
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
        "SPACE" -> 4.0f
        "SHIFT", "BACK", "123", "ABC", "#+=", "ENTER" -> 1.35f
        "GLOBE", "EMOJI" -> 1.05f
        "," , "." -> 0.85f
        else -> 1f
    }

    // ---------- touch: TouchEngine decides, this section gives it keys and acts on results ----------

    private val touchEngine: TouchEngine by lazy {
        TouchEngine(
            handler = handler,
            keys = ::touchKeys,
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
            // Backspace is an action, not text. TouchEngine escalates to whole words on a long hold.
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

        override fun variantMove(x: Float, y: Float) = selectVariantAt(x, y)

        override fun variantRelease() = commitSelectedVariant()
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
        if (k.length == 1 && k[0].isLetter()) clearCorrectionUndo()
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
                val output = if (shifted || capsLock) k.uppercase() else k
                if (!commitSmartCharacter(ic, output)) ic?.commitText(output, 1)
                afterCommit()
            }
        }
    }

    /** Double space gives ". "; a normal space finishes the word (autocorrect and learning). */
    private fun handleSpace(ic: InputConnection?) {
        val now = System.currentTimeMillis()
        val before = ic?.getTextBeforeCursor(2, 0)?.toString() ?: ""
        // Smart punctuation already inserts a trailing space; a manual space should not duplicate it.
        if (before.length == 2 && before[1] == ' ' && before[0] in ".!?:;") {
            lastSpaceTap = 0L
            afterCommit()
            return
        }
        if (Prefs.bool(this, Prefs.DOUBLE_SPACE) && now - lastSpaceTap < 600L &&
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

    private fun isExcludedEditorField(): Boolean {
        val inputType = currentInputEditorInfo?.inputType ?: return false
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return (inputClass == InputType.TYPE_CLASS_TEXT && variation in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI
        )) || (inputClass == InputType.TYPE_CLASS_NUMBER &&
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun finishWord(ic: InputConnection?) {
        if (isPasswordField()) return
        val word = currentWord()
        if (word.length < 2) return
        val previous = previousWord()
        val previousPrevious = previousPreviousWord()
        val language = languageForWord(word)
        val dict = dictionary(language)
        val engine = typingEngine(language)
        val lower = word.lowercase()
        val protectedCapitalization = word.firstOrNull()?.isUpperCase() == true && previous.isNotEmpty()
        if (Prefs.bool(this, Prefs.AUTOCORRECT) &&
            word.length >= 3 &&
            !protectedCapitalization &&
            !dict.contains(lower)
        ) {
            // Correction can be expensive for a large dictionary; never run it on the input thread.
            typingExecutor.execute {
                val fixed = engine.correct(lower, previous, previousPrevious)
                if (fixed != null) {
                    handler.post {
                        val active = currentInputConnection
                        val before = active?.getTextBeforeCursor(word.length + 1, 0)?.toString()
                        // Apply only if the same word is still immediately before the cursor.
                        if (active != null && active === ic && before == "$word ") {
                            val out = if (word[0].isUpperCase()) fixed.replaceFirstChar { it.uppercase() } else fixed
                            active.deleteSurroundingText(word.length + 1, 0)
                            active.commitText("$out ", 1)
                            lastCorrection = word to out
                            renderUndoView()
                            learnAsync(fixed, previous, language, previousPrevious)
                            updateSuggestions()
                        }
                    }
                } else {
                    engine.learn(lower, previous, previousPrevious)
                }
            }
            return
        }
        learnAsync(lower, previous, language, previousPrevious)
    }

    /** Swipe typing: the letters the finger passed over become the best matching word. */
    private fun commitGlide(path: String, replaceFirst: Boolean) {
        if (isPasswordField()) return
        val ic = currentInputConnection ?: return
        val word = dictionary().glide(path) ?: return
        if (replaceFirst) ic.deleteSurroundingText(1, 0)
        val previous = previousWord()
        val previousPrevious = previousPreviousWord()
        val out = if (shifted || capsLock) word.replaceFirstChar { it.uppercase() } else word
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
        val lead = if (before.isNotEmpty() && !before[0].isWhitespace()) " " else ""
        feedback(ClickSound.Kind.LETTER)
        ic.commitText("$lead$out ", 1)
        learnAsync(word, previous, languageForWord(word), previousPrevious)
        lastSpaceTap = 0L
        afterCommit()
    }

    private fun pickSuggestion(i: Int) {
        val s = suggestions.getOrNull(i) ?: return
        val ic = currentInputConnection ?: return
        val typed = currentWord()
        val previous = previousWord()
        val previousPrevious = previousPreviousWord()
        clearCorrectionUndo()
        feedback(ClickSound.Kind.LETTER)
        ic.deleteSurroundingText(typed.length, 0)
        val fixed = if (typed.isNotEmpty() && typed[0].isUpperCase()) s.replaceFirstChar { it.uppercase() } else s
        ic.commitText("$fixed ", 1)
        learnAsync(fixed, previous, languageForWord(fixed), previousPrevious)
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

    /** Clipboard listener runs only while the keyboard is visible. Android-marked sensitive clips are ignored. */
    private fun captureClipboard() {
        if (!Prefs.bool(this, Prefs.CLIPBOARD_HISTORY)) return
        handler.post {
            try {
                val clip = clipboardManager?.primaryClip ?: return@post
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
                ) return@post
                if (clip.itemCount <= 0) return@post
                val value = clip.getItemAt(0).coerceToText(this)?.toString() ?: return@post
                clipboardHistory.record(value)
            } catch (_: Exception) { }
        }
    }

    private fun clipboardPanel(): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(3), dp(5), dp(3))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Буфер обмена"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(look.textColor)
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        header.addView(smallKey("Очистить") {
            clipboardHistory.clearUnpinned()
            render()
        }, LinearLayout.LayoutParams(dp(82), dp(34)))
        header.addView(smallKey("Готово") {
            mode = Mode.LETTERS
            render(animated = true)
        }, LinearLayout.LayoutParams(dp(72), dp(34)))
        panel.addView(header, LinearLayout.LayoutParams(-1, dp(40)))

        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val items = clipboardHistory.items()
        if (items.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Скопированные фрагменты появятся здесь. Удерживай запись, чтобы закрепить её."
                textSize = 13f
                setTextColor(look.textColor)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(20), dp(12), dp(20))
            })
        } else {
            items.forEach { item ->
                val row = TextView(this).apply {
                    text = (if (item.pinned) "📌  " else "") + item.text.replace("\n", " ")
                    textSize = 14f
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(look.textColor)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    background = factory.key(action = false, special = false)
                    setOnClickListener {
                        currentInputConnection?.commitText(item.text, 1)
                        feedback(ClickSound.Kind.LETTER)
                        mode = Mode.LETTERS
                        afterCommit()
                    }
                    setOnLongClickListener {
                        clipboardHistory.togglePinned(item.text)
                        render()
                        true
                    }
                }
                list.addView(row, LinearLayout.LayoutParams(-1, dp(52)).apply {
                    bottomMargin = dp(4)
                })
            }
        }
        scroll.addView(list)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        return panel
    }

    /** Smart pairs, skip-over closers, typographic dashes and context-aware punctuation spacing. */
    private fun commitSmartCharacter(ic: InputConnection?, value: String): Boolean {
        if (!Prefs.bool(this, Prefs.SMART_PUNCTUATION) || ic == null || value.length != 1) return false
        val inputType = currentInputEditorInfo?.inputType ?: 0
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT ||
            variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_URI
            )
        ) return false

        val before = ic.getTextBeforeCursor(3, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(2, 0)?.toString().orEmpty()
        val ch = value[0]
        val pairs = mapOf('(' to ')', '[' to ']', '{' to '}', '“' to '”')
        val quoteOpening = (ch == '"' || ch == '«') &&
            (before.isEmpty() || before.last().isWhitespace() || "([{—".contains(before.last()))
        val close = pairs[ch]
        if (close != null || quoteOpening) {
            val ending = close ?: if (ch == '«') '»' else '"'
            ic.commitText("$ch$ending", 1)
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
            return true
        }
        if ((ch == '"' || ch == '»' || ch == ')' || ch == ']' || ch == '}') && after.startsWith(ch.toString())) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
            return true
        }
        if (ch == '-' && before.endsWith("--")) {
            ic.deleteSurroundingText(2, 0)
            ic.commitText("—", 1)
            return true
        }
        if (ch == '.' && before.endsWith("..")) {
            ic.deleteSurroundingText(2, 0)
            ic.commitText("…", 1)
            return true
        }
        if (ch in setOf('.', ',', '!', '?', ':', ';')) {
            val decimal = ch in setOf('.', ',') &&
                before.lastOrNull()?.isDigit() == true && after.firstOrNull()?.isDigit() == true
            val nextIsClosing = after.firstOrNull()?.let { it in setOf(')', ']', '}', '"', '»') } == true
            if (!decimal && !nextIsClosing && (after.isEmpty() || !after.first().isWhitespace())) {
                ic.commitText("$ch ", 1)
                return true
            }
        }
        return false
    }

    /** Inserts the current clipboard text, if there is any. */
    private fun pasteClipboard() {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrEmpty()) return
        feedback(ClickSound.Kind.LETTER)
        currentInputConnection?.commitText(text, 1)
        afterCommit()
    }

    /** Dictionary ranking and persistence can be expensive; serialize them off the input thread. */
    private fun learnAsync(
        word: String,
        previous: String,
        language: Layouts.Lang = languageForWord(word),
        previousPrevious: String = previousPreviousWord()
    ) {
        if (isPasswordField()) return
        val engine = typingEngine(language)
        typingExecutor.execute { engine.learn(word, previous, previousPrevious) }
    }

    private fun deleteOne() {
        clearCorrectionUndo()
        if (mode == Mode.SEARCH) {
            emojiQuery = emojiQuery.dropLast(1)
            fillSearch()
            return
        }
        currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0)
        updateSuggestions()
    }

    /** Deletes the word before the cursor, including adjacent whitespace. */
    private fun deleteWord() {
        clearCorrectionUndo()
        if (mode == Mode.SEARCH) {
            emojiQuery = emojiQuery.trimEnd().substringBeforeLast(' ', "")
            fillSearch()
            return
        }
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(160, 0)?.toString().orEmpty()
        val trimmed = before.trimEnd()
        val match = Regex("[\\p{L}\\p{N}_]+$").find(trimmed)
        if (match == null) {
            ic.deleteSurroundingTextInCodePoints(1, 0)
        } else {
            val trailingWhitespace = before.length - trimmed.length
            val precedingWhitespace = trimmed.dropLast(match.value.length).takeLastWhile { it.isWhitespace() }.length
            val count = match.value.length + trailingWhitespace + precedingWhitespace
            ic.deleteSurroundingText(count, 0)
        }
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

    /** Word before [previousWord], used for local three-word phrase prediction. */
    private fun previousPreviousWord(): String {
        val before = currentInputConnection?.getTextBeforeCursor(180, 0)?.toString() ?: return ""
        val current = currentWord()
        val completed = if (current.isNotEmpty() && before.endsWith(current)) before.dropLast(current.length) else before
        val words = Regex("[\\p{L}]+").findAll(completed).map { it.value.lowercase() }.toList()
        return words.getOrNull(words.lastIndex - 1).orEmpty()
    }

    private fun updateSuggestions() {
        val generation = ++suggestionGeneration
        val enabled = Prefs.bool(this, Prefs.SUGGEST) && mode == Mode.LETTERS && !isPasswordField()
        if (!enabled) {
            suggestions = emptyList()
            renderSuggestionViews()
            return
        }

        // Rank across enabled dictionaries; keep Cyrillic and Latin suggestions in their own script.
        val typed = currentWord()
        val previous = previousWord()
        val cyrillic = typed.any { it in 'а'..'я' || it in "іїєґ" }
        val contextCyrillic = previous.any { it in 'а'..'я' || it in "іїєґ" }
        val matching = enabledLangs.filter { language ->
            if (typed.isNotEmpty()) {
                if (cyrillic) language.code in setOf("ru", "uk") else language.code !in setOf("ru", "uk")
            } else if (previous.isNotEmpty()) {
                if (contextCyrillic) language.code in setOf("ru", "uk") else language.code !in setOf("ru", "uk")
            } else {
                language.code == currentLang.code
            }
        }.sortedBy { if (it.code == currentLang.code) 0 else 1 }
        val engines = matching.map { typingEngine(it) }
        val previousPrevious = previousPreviousWord()
        suggestions = if (typed.isEmpty()) emptyList() else listOf(typed)
        renderSuggestionViews()

        typingExecutor.execute {
            if (generation != suggestionGeneration) return@execute
            val ranked = engines.flatMap { it.suggest(typed, previous, previousPrevious, 3) }.distinct()
            val result = if (typed.isEmpty()) ranked else {
                (listOf(typed) + ranked.filterNot { it.equals(typed, ignoreCase = true) }).take(3)
            }
            handler.post {
                if (generation != suggestionGeneration || !::suggestBar.isInitialized) return@post
                suggestions = result
                renderSuggestionViews()
            }
        }
    }

    private fun renderSuggestionViews() {
        suggestViews.forEachIndexed { i, tv ->
            tv.text = suggestions.getOrNull(i) ?: ""
            tv.setTextColor(look.textColor)
            tv.typeface = if (i == 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun renderUndoView() {
        if (!::undoView.isInitialized) return
        undoView.text = if (lastCorrection != null) "↶" else ""
        undoView.alpha = if (lastCorrection != null) 1f else 0f
        undoView.isEnabled = lastCorrection != null
        undoView.contentDescription = if (lastCorrection != null) "Отменить автозамену" else null
    }

    private fun clearCorrectionUndo() {
        if (lastCorrection != null) {
            lastCorrection = null
            renderUndoView()
        }
    }

    /** Restore the exact word that was replaced by autocorrection, if it is still at the cursor. */
    private fun undoLastCorrection() {
        val correction = lastCorrection ?: return
        val ic = currentInputConnection ?: return
        val corrected = correction.second
        val before = ic.getTextBeforeCursor(corrected.length + 1, 0)?.toString()
        if (before == "$corrected ") {
            ic.deleteSurroundingText(corrected.length + 1, 0)
            ic.commitText("${correction.first} ", 1)
        }
        lastCorrection = null
        renderUndoView()
        updateSuggestions()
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
        val grid = GridView(this).apply {
            numColumns = 8
            horizontalSpacing = dp(1)
            verticalSpacing = dp(1)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            clipToPadding = false
            adapter = object : BaseAdapter() {
                override fun getCount(): Int = items.size
                override fun getItem(position: Int): String = items[position]
                override fun getItemId(position: Int): Long = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                    val cell = (convertView as? TextView) ?: TextView(this@GlassKeyboardService).apply {
                        gravity = Gravity.CENTER
                        textSize = 24f
                        includeFontPadding = false
                        layoutParams = ViewGroup.LayoutParams(-1, dp(look.keyHeight))
                    }
                    cell.text = items[position]
                    return cell
                }
            }
            setOnItemClickListener { _, _, position, _ -> insertEmoji(items[position]) }
            setOnItemLongClickListener { _, _, position, _ ->
                Emoji.toneVariants(items[position])?.let {
                    skinChoices = it
                    render()
                }
                true
            }
        }
        val emptyGrid = TextView(this).apply {
            text = "Здесь будут недавние эмодзи"
            setTextColor(look.textColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        }
        val gridContainer = FrameLayout(this).apply {
            addView(grid, FrameLayout.LayoutParams(-1, -1))
            addView(emptyGrid, FrameLayout.LayoutParams(-1, -1))
            grid.emptyView = emptyGrid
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
                gridContainer,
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

    /**
     * Gboard-style long-press picker. The first variant is highlighted immediately;
     * sliding the still-held finger across the strip moves the animated selection.
     * Releasing commits the highlighted variant, so no second tap is required.
     */
    private fun showVariantsPopup(anchor: View, variants: List<String>) {
        if (anchor.windowToken == null || variants.isEmpty()) return
        val shown = variants.take(8)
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
        val views = shown.mapIndexed { index, variant ->
            TextView(this).apply {
                text = variant
                textSize = 21f
                gravity = Gravity.CENTER
                includeFontPadding = false
                background = factory.key(action = index == 0, special = true)
                setTextColor(if (index == 0) Color.WHITE else look.textColor)
                scaleX = if (index == 0) 1.08f else 1f
                scaleY = if (index == 0) 1.08f else 1f
                translationY = if (index == 0) -dp(2).toFloat() else 0f
                row.addView(this, LinearLayout.LayoutParams(itemWidth, -1).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                })
            }
        }
        val width = itemWidth * shown.size + dp(12)
        val loc = IntArray(2)
        val parentLoc = IntArray(2)
        anchor.getLocationInWindow(loc)
        keysBox.getLocationInWindow(parentLoc)
        val xInParent = (loc[0] + anchor.width / 2f - width / 2f - parentLoc[0])
            .coerceIn(dp(4).toFloat(), (keysBox.width - width - dp(4)).coerceAtLeast(dp(4)).toFloat())
        val yInParent = (loc[1] - height - dp(5) - parentLoc[1]).toFloat().coerceAtLeast(dp(2).toFloat())

        variantPopupChoices = shown
        variantPopupViews = views
        variantSelected = 0
        variantLeft = xInParent
        variantTop = yInParent
        variantWidth = width.toFloat()
        variantHeight = height.toFloat()

        val pw = PopupWindow(row, width, height, false).apply {
            // Touches remain with keysBox/TouchEngine so a held finger can scrub the options.
            isTouchable = false
            isOutsideTouchable = false
            isClippingEnabled = false
            elevation = dp(12).toFloat()
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        pw.showAtLocation(
            anchor,
            Gravity.NO_GRAVITY,
            parentLoc[0] + xInParent.toInt(),
            parentLoc[1] + yInParent.toInt()
        )
        popup = pw
    }

    private fun selectVariantAt(x: Float, y: Float) {
        if (variantPopupChoices.isEmpty()) return
        val inStrip = y >= variantTop - dp(10) && y <= variantTop + variantHeight + dp(10)
        if (!inStrip) return
        val raw = ((x - variantLeft - dp(6)) / dp(46)).toInt()
        val index = raw.coerceIn(0, variantPopupChoices.lastIndex)
        if (index == variantSelected) return
        variantSelected = index
        variantPopupViews.forEachIndexed { i, view ->
            val selected = i == index
            view.animate().cancel()
            view.animate()
                .scaleX(if (selected) 1.08f else 1f)
                .scaleY(if (selected) 1.08f else 1f)
                .translationY(if (selected) -dp(2).toFloat() else 0f)
                .setDuration(75L)
                .setInterpolator(OvershootInterpolator(1.15f))
                .start()
            view.background = factory.key(action = selected, special = true)
            view.setTextColor(if (selected) Color.WHITE else look.textColor)
        }
    }

    private fun commitSelectedVariant() {
        val variant = variantPopupChoices.getOrNull(variantSelected)
        if (variant != null) {
            feedback(ClickSound.Kind.LETTER)
            if (variantReplaces) currentInputConnection?.deleteSurroundingText(1, 0)
            currentInputConnection?.commitText(variant, 1)
            afterCommit()
        }
        dismissPopup()
    }

    private fun dismissPopup() {
        popup?.dismiss()
        popup = null
        variantPopupChoices = emptyList()
        variantPopupViews = emptyList()
        variantSelected = -1
        variantPopupLeftReset()
    }

    private fun variantPopupLeftReset() {
        variantLeft = 0f
        variantTop = 0f
        variantWidth = 0f
        variantHeight = 0f
        variantReplaces = false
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
        private val SENTENCE_END = Regex("[.!?]\\s+$")
    }
}
