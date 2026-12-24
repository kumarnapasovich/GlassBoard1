package com.glassboard.keyboard

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = Style.isDark(this)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (dark) intArrayOf(c(0xFF0B1020), c(0xFF1C1538))
                else intArrayOf(c(0xFFEAF2FF), c(0xFFF3EBFF))
            )
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(44), dp(18), dp(32))
        }
        scroll.addView(content)
        setContentView(scroll)
        buildUi(dark)
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun buildUi(dark: Boolean) {
        content.addView(label("GlassBoard", 34f, primary(dark), bold = true))
        content.addView(
            label("Клавиатура со стеклянным интерфейсом", 15f, muted(dark)).apply {
                setPadding(0, dp(4), 0, dp(18))
            }
        )

        card(dark, "Установка") { box ->
            status = label("", 14f, primary(dark)).apply { gravity = Gravity.CENTER }
            box.addView(status)
            box.addView(spacer())
            box.addView(actionButton("1. Включить GlassBoard") {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            })
            box.addView(spacer())
            box.addView(actionButton("2. Выбрать GlassBoard") {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            })
        }

        card(dark, "Тема") { box ->
            box.addView(
                chipRow(
                    listOf("Системная", "Светлая", "Тёмная"),
                    Prefs.int(this, Prefs.THEME),
                    dark
                ) { i ->
                    Prefs.setInt(this, Prefs.THEME, i)
                    recreate()
                }
            )
        }

        card(dark, "Фон стекла") { box ->
            box.addView(
                chipRow(Style.BACKGROUNDS.map { it.name }, Prefs.int(this, Prefs.BACKGROUND), dark) { i ->
                    Prefs.setInt(this, Prefs.BACKGROUND, i)
                }
            )
            box.addView(seekRow("Прозрачность", Prefs.OPACITY, 100, "%", dark))
            box.addView(seekRow("Размытие фона (Android 12+)", Prefs.BLUR, 100, "%", dark))
        }

        card(dark, "Акцент") { box ->
            box.addView(
                chipRow(Style.ACCENTS.map { it.first }, Prefs.int(this, Prefs.ACCENT), dark) { i ->
                    Prefs.setInt(this, Prefs.ACCENT, i)
                    recreate()
                }
            )
        }

        card(dark, "Клавиатура") { box ->
            box.addView(label("Размер клавиш", 15f, primary(dark)))
            box.addView(spacer())
            box.addView(
                chipRow(listOf("Малые", "Средние", "Большие"), Prefs.int(this, Prefs.KEY_HEIGHT), dark) { i ->
                    Prefs.setInt(this, Prefs.KEY_HEIGHT, i)
                }
            )
            box.addView(switchRow("Предпросмотр буквы", Prefs.POPUP, dark))
            box.addView(switchRow("Заглавная после точки", Prefs.AUTO_CAP, dark))
            box.addView(switchRow("Двойной пробел ставит точку", Prefs.DOUBLE_SPACE, dark))
        }

        card(dark, "Отклик") { box ->
            box.addView(switchRow("Звук нажатия", Prefs.SOUND, dark))
            box.addView(seekRow("Вибрация (0 — выкл.)", Prefs.HAPTIC, 30, " мс", dark))
        }

        card(dark, "Проверка") { box ->
            box.addView(
                EditText(this).apply {
                    hint = "Нажми сюда и попробуй печатать"
                    minLines = 2
                    textSize = 16f
                    setTextColor(primary(dark))
                    setHintTextColor(muted(dark))
                    background = roundRect(if (dark) c(0x33FFFFFF) else c(0xCCFFFFFF), 14)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                }
            )
        }

        content.addView(
            label(
                "Изменения фона и клавиш применяются при следующем открытии клавиатуры. " +
                    "GlassBoard не использует интернет.",
                13f,
                muted(dark)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(4), dp(8), 0)
            }
        )
    }

    // ---------- building blocks ----------

    /** A glass card. The body lambda receives the card's inner layout. */
    private fun card(dark: Boolean, title: String, body: (LinearLayout) -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(if (dark) c(0x26FFFFFF) else c(0x80FFFFFF))
                setStroke(dp(1), if (dark) c(0x33FFFFFF) else c(0xB3FFFFFF))
            }
        }
        box.addView(
            label(title.uppercase(), 11f, muted(dark)).apply {
                letterSpacing = 0.12f
                setPadding(0, 0, 0, dp(8))
            }
        )
        body(box)
        content.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
    }

    private fun chipRow(labels: List<String>, selected: Int, dark: Boolean, onSelect: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chips = labels.map { text ->
            TextView(this).apply {
                this.text = text
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(8), dp(14), dp(8))
            }
        }
        fun paint(sel: Int) {
            chips.forEachIndexed { i, chip ->
                val on = i == sel
                chip.setTextColor(if (on) Color.WHITE else primary(dark))
                chip.background = if (on) roundRect(Style.accent(this), 20)
                else roundRect(if (dark) c(0x26FFFFFF) else c(0x66FFFFFF), 20)
            }
        }
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener {
                paint(i)
                onSelect(i)
            }
            row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) })
        }
        paint(selected)
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun seekRow(title: String, key: String, maxValue: Int, unit: String, dark: Boolean): View {
        val value = label("", 14f, muted(dark))
        val bar = SeekBar(this).apply {
            max = maxValue
            progress = Prefs.int(this@MainActivity, key)
        }
        value.text = "${bar.progress}$unit"
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                value.text = "$p$unit"
                if (fromUser) Prefs.setInt(this@MainActivity, key, p)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(label(title, 15f, primary(dark)), LinearLayout.LayoutParams(0, -2, 1f))
            addView(value)
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(4))
            addView(header)
            addView(bar)
        }
    }

    private fun switchRow(title: String, key: String, dark: Boolean): View {
        val sw = Switch(this).apply {
            isChecked = Prefs.bool(this@MainActivity, key)
            setOnCheckedChangeListener { _, on -> Prefs.setBool(this@MainActivity, key, on) }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            addView(label(title, 15f, primary(dark)), LinearLayout.LayoutParams(0, -2, 1f))
            addView(sw)
        }
    }

    private fun actionButton(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        gravity = Gravity.CENTER
        textSize = 16f
        setTextColor(Color.WHITE)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = roundRect(Style.accent(this@MainActivity), 14)
        setOnClickListener { onClick() }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun spacer(): View = View(this).apply { minimumHeight = dp(8) }

    private fun roundRect(color: Int, radiusDp: Int) = GradientDrawable().apply {
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
    }

    private fun primary(dark: Boolean): Int = if (dark) Color.WHITE else c(0xFF182333)
    private fun muted(dark: Boolean): Int = if (dark) c(0xFFB8C2D6) else c(0xFF64748B)

    // ---------- status ----------

    private fun updateStatus() {
        val component = ComponentName(this, GlassKeyboardService::class.java).flattenToString()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.id == component }
        val selected = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ) == component

        status.text = when {
            selected -> "✓ GlassBoard включена и выбрана"
            enabled -> "✓ GlassBoard включена. Осталось выбрать её"
            else -> "○ GlassBoard пока не включена"
        }
    }

    private fun c(argb: Long): Int = argb.toInt()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
