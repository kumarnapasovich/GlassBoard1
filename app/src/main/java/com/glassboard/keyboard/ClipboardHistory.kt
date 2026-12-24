package com.glassboard.keyboard

import android.content.Context
import android.util.Base64

/**
 * Smart Features 0.19.0: local-only clipboard history for the keyboard.
 * Sensitive clips are filtered by the service before they reach this store.
 */
class ClipboardHistory(context: Context) {
    data class Item(val text: String, val pinned: Boolean)

    private val prefs = context.getSharedPreferences("clipboard_history", Context.MODE_PRIVATE)
    private val key = "items_v1"
    private val maxItems = 20

    @Synchronized
    fun items(): List<Item> = decode()

    @Synchronized
    fun record(text: String) {
        val value = text
        if (value.isBlank() || value.length > 10_000) return
        val old = decode()
        if (old.any { it.text == value }) return
        val pinned = old.filter { it.pinned }
        val recent = old.filterNot { it.pinned }
        persist(pinned + (listOf(Item(value, false)) + recent).take(maxItems - pinned.size))
    }

    @Synchronized
    fun togglePinned(text: String) {
        val old = decode().toMutableList()
        val index = old.indexOfFirst { it.text == text }
        if (index < 0) return
        val item = old[index]
        old[index] = item.copy(pinned = !item.pinned)
        val sorted = old.filter { it.pinned } + old.filterNot { it.pinned }
        persist(sorted.take(maxItems))
    }

    @Synchronized
    fun clearUnpinned() = persist(decode().filter { it.pinned })

    @Synchronized
    fun clearAll() = prefs.edit().remove(key).apply()

    private fun decode(): List<Item> {
        val raw = prefs.getString(key, "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split(":", limit = 2)
            if (parts.size != 2) return@mapNotNull null
            try {
                Item(
                    String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8),
                    parts[0] == "1"
                )
            } catch (_: Exception) { null }
        }.take(maxItems)
    }

    private fun persist(items: List<Item>) {
        val encoded = items.take(maxItems).joinToString("\n") {
            (if (it.pinned) "1:" else "0:") +
                Base64.encodeToString(it.text.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)
        }
        prefs.edit().putString(key, encoded).apply()
    }
}
