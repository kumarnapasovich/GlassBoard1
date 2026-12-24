package com.glassboard.keyboard

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(40), dp(24), dp(28))
            setBackgroundColor(0xFFF4F7FC.toInt())
        }

        root.addView(TextView(this).apply {
            text = "GlassBoard"
            textSize = 34f
            setTextColor(0xFF182333.toInt())
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        })
        root.addView(TextView(this).apply {
            text = "Клавиатура со стеклянным интерфейсом"
            textSize = 15f
            setTextColor(0xFF64748B.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(20))
        })

        status = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF334155.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                setColor(0xFFE3EBF5.toInt())
                cornerRadius = dp(16).toFloat()
            }
        }
        root.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) })

        root.addView(Button(this).apply {
            text = "1. Включить GlassBoard"
            setOnClickListener { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        root.addView(Button(this).apply {
            text = "2. Выбрать GlassBoard"
            setOnClickListener {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        }, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "ПРОВЕРКА"
            textSize = 11f
            letterSpacing = 0.14f
            setTextColor(0xFF64748B.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(26), 0, dp(8))
        })
        root.addView(EditText(this).apply {
            hint = "Нажми сюда и попробуй печатать"
            textSize = 16f
            minLines = 2
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "GlassBoard не использует интернет. Ввод обрабатывает система Android. " +
                "Не вводи пароли в приложениях, которым не доверяешь."
            textSize = 13f
            setTextColor(0xFF64748B.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(18), dp(8), 0)
        })

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
