package com.glassboard.keyboard

import android.content.Context

/**
 * Local-first language layer for GlassBoard.
 *
 * Version one adds lightweight, on-device next-word learning while reusing the
 * bundled frequency dictionary for completions and conservative corrections.
 * No typed text leaves the device.
 */
class TypingEngine(
    context: Context,
    private val dictionary: Dictionary,
    languageCode: String
) {
    private val store = context.getSharedPreferences("typing_engine", Context.MODE_PRIVATE)
    private val storeKey = "bigrams_$languageCode"
    private val nextWords = HashMap<String, MutableMap<String, Int>>()

    init {
        store.getString(storeKey, "")?.split("|")?.forEach { entry ->
            val countAt = entry.lastIndexOf('=')
            val pairAt = entry.indexOf('>')
            if (pairAt > 0 && countAt > pairAt) {
                val previous = entry.substring(0, pairAt)
                val next = entry.substring(pairAt + 1, countAt)
                val count = entry.substring(countAt + 1).toIntOrNull() ?: 0
                if (previous.isNotBlank() && next.isNotBlank() && count > 0) {
                    nextWords.getOrPut(previous) { HashMap() }[next] = count
                }
            }
        }
    }

    /**
     * Returns up to [limit] candidates. Prefix matches keep dictionary frequency
     * order unless this device has learned a useful transition from [previousWord].
     */
    fun suggest(prefix: String, previousWord: String, limit: Int = 3): List<String> {
        if (limit <= 0) return emptyList()
        val previous = previousWord.lowercase()
        if (prefix.isBlank()) {
            val learned = nextWords[previous]
                ?.entries
                ?.sortedByDescending { it.value }
                ?.map { it.key }
                .orEmpty()
            return (learned + dictionary.top(limit)).distinct().take(limit)
        }

        val lower = prefix.lowercase()
        val candidates = dictionary.completions(lower, 12).toMutableList()
        if (candidates.isEmpty()) dictionary.correction(lower)?.let(candidates::add)
        if (candidates.isEmpty()) return emptyList()

        val context = nextWords[previous].orEmpty()
        return candidates.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<String>> { context[it.value] ?: 0 }
                    .thenBy { it.index }
            )
            .map { it.value }
            .distinct()
            .take(limit)
    }

    /** Conservative correction: only the dictionary's existing one-edit match. */
    fun correct(word: String): String? = dictionary.correction(word.lowercase())

    /** Learns a completed word and, when available, its preceding-word transition. */
    fun learn(word: String, previousWord: String) {
        val next = word.lowercase()
        if (next.length < 2 || next.any { !it.isLetter() }) return
        dictionary.learn(next)

        val previous = previousWord.lowercase()
        if (previous.length < 2 || previous.any { !it.isLetter() } || previous == next) return
        val counts = nextWords.getOrPut(previous) { HashMap() }
        counts[next] = (counts[next] ?: 0) + 1
        persist()
    }

    private fun persist() {
        val entries = nextWords.flatMap { (previous, words) ->
            words.map { (next, count) -> Triple(previous, next, count) }
        }.sortedByDescending { it.third }.take(1500)

        store.edit().putString(
            storeKey,
            entries.joinToString("|") { "${it.first}>${it.second}=${it.third}" }
        ).apply()
    }
}
