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
    private val trigramStoreKey = "trigrams_$languageCode"
    private val nextWords = HashMap<String, MutableMap<String, Int>>()
    private val phraseNextWords = HashMap<String, MutableMap<String, Int>>()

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

    init {
        store.getString(trigramStoreKey, "")?.split("|")?.forEach { entry ->
            val countAt = entry.lastIndexOf('=')
            val firstAt = entry.indexOf('>')
            val secondAt = if (firstAt >= 0) entry.indexOf('>', firstAt + 1) else -1
            if (firstAt > 0 && secondAt > firstAt && countAt > secondAt) {
                val context = entry.substring(0, secondAt)
                val next = entry.substring(secondAt + 1, countAt)
                val count = entry.substring(countAt + 1).toIntOrNull() ?: 0
                if (context.isNotBlank() && next.isNotBlank() && count > 0) {
                    phraseNextWords.getOrPut(context) { HashMap() }[next] = count
                }
            }
        }
    }

    private fun phraseKey(previousPreviousWord: String, previousWord: String): String =
        "${previousPreviousWord.lowercase()}>${previousWord.lowercase()}"

    /**
     * Returns up to [limit] candidates. Prefix matches keep dictionary frequency
     * order unless this device has learned a useful transition from [previousWord].
     */
    fun suggest(prefix: String, previousWord: String, previousPreviousWord: String = "", limit: Int = 3): List<String> {
        if (limit <= 0) return emptyList()
        val previous = previousWord.lowercase()
        if (prefix.isBlank()) {
            val phrase = phraseNextWords[phraseKey(previousPreviousWord, previous)]
                ?.entries?.sortedByDescending { it.value }?.map { it.key }.orEmpty()
            val learned = nextWords[previous]
                ?.entries?.sortedByDescending { it.value }?.map { it.key }.orEmpty()
            return (phrase + learned + dictionary.top(limit)).distinct().take(limit)
        }

        val lower = prefix.lowercase()
        val candidates = dictionary.completions(lower, 12).toMutableList()
        if (candidates.isEmpty()) dictionary.correction(lower)?.let(candidates::add)
        if (candidates.isEmpty()) return emptyList()

        val context = nextWords[previous].orEmpty()
        val phraseContext = phraseNextWords[phraseKey(previousPreviousWord, previous)].orEmpty()
        return candidates.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<String>> {
                    (phraseContext[it.value] ?: 0) * 3 + (context[it.value] ?: 0)
                }.thenBy { it.index }
            )
            .map { it.value }
            .distinct()
            .take(limit)
    }

    /**
     * Context-aware correction. One-edit fixes are preferred; two-edit fixes
     * require either a learned phrase transition or a very common dictionary word.
     */
    fun correct(word: String, previousWord: String = "", previousPreviousWord: String = ""): String? {
        val typed = word.lowercase()
        if (typed.length < 3 || typed.any { !it.isLetter() }) return null
        if (dictionary.contains(typed)) return null

        val previous = previousWord.lowercase()
        val context = nextWords[previous].orEmpty()
        val phraseContext = phraseNextWords[phraseKey(previousPreviousWord, previous)].orEmpty()
        val matches = dictionary.correctionCandidates(typed, 12)
        if (matches.isEmpty()) return null

        val best = matches.maxByOrNull { match ->
            val contextBoost = (context[match.word] ?: 0) * 1800 + (phraseContext[match.word] ?: 0) * 4200
            val keyboardPenalty = (weightedDistance(typed, match.word) * 1800).toInt()
            match.frequency + contextBoost - match.edits * 9000 - keyboardPenalty
        } ?: return null

        if (best.edits == 1) {
            return best.word.takeIf { weightedDistance(typed, it) <= 1.15 }
        }

        val learnedTogether = (context[best.word] ?: 0) >= 2 || (phraseContext[best.word] ?: 0) >= 1
        val veryCommon = best.frequency >= 90_000
        return best.word.takeIf {
            typed.length >= 6 &&
                weightedDistance(typed, it) <= 1.55 &&
                (learnedTogether || veryCommon)
        }
    }

    /**
     * Weighted Damerau-Levenshtein distance. A typo on a neighbouring key costs
     * less than a distant substitution, while transposed adjacent letters are
     * treated as a common single typing slip.
     */
    private fun weightedDistance(a: String, b: String): Double {
        val rows = languageRows()
        fun keyPosition(ch: Char): Pair<Int, Int>? {
            val lower = ch.lowercaseChar()
            rows.forEachIndexed { row, value ->
                val col = value.indexOf(lower)
                if (col >= 0) return row to col
            }
            return null
        }
        fun substitutionCost(x: Char, y: Char): Double {
            if (x == y) return 0.0
            val px = keyPosition(x) ?: return 1.0
            val py = keyPosition(y) ?: return 1.0
            val rowGap = kotlin.math.abs(px.first - py.first)
            val colGap = kotlin.math.abs(px.second - py.second)
            return if (rowGap <= 1 && colGap <= 1) 0.55 else 1.0
        }

        val dp = Array(a.length + 1) { DoubleArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i.toDouble()
        for (j in 0..b.length) dp[0][j] = j.toDouble()
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1.0,
                    dp[i][j - 1] + 1.0,
                    dp[i - 1][j - 1] + substitutionCost(a[i - 1], b[j - 1])
                )
                if (i > 1 && j > 1 &&
                    a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]
                ) {
                    dp[i][j] = minOf(dp[i][j], dp[i - 2][j - 2] + 0.75)
                }
            }
        }
        return dp[a.length][b.length]
    }

    private fun languageRows(): List<String> = when (storeKey.substringAfter('_')) {
        "ru" -> listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
        "uk" -> listOf("йцукенгшщзх", "фівапролджє", "ячсмитьбюї")
        "de" -> listOf("qwertzuiopü", "asdfghjklöä", "yxcvbnm")
        "fr" -> listOf("azertyuiop", "qsdfghjklm", "wxcvbn")
        else -> listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    }

    /** Learns a completed word and, when available, its preceding-word transition. */
    fun learn(word: String, previousWord: String, previousPreviousWord: String = "") {
        val next = word.lowercase()
        if (next.length < 2 || next.any { !it.isLetter() }) return
        dictionary.learn(next)

        val previous = previousWord.lowercase()
        if (previous.length < 2 || previous.any { !it.isLetter() } || previous == next) return
        val counts = nextWords.getOrPut(previous) { HashMap() }
        counts[next] = (counts[next] ?: 0) + 1
        val previousPrevious = previousPreviousWord.lowercase()
        if (previousPrevious.length >= 2 && previousPrevious.any { it.isLetter() } &&
            previousPrevious != previous && previousPrevious != next
        ) {
            val key = phraseKey(previousPrevious, previous)
            val phraseCounts = phraseNextWords.getOrPut(key) { HashMap() }
            phraseCounts[next] = (phraseCounts[next] ?: 0) + 1
        }
        persist()
    }

    private fun persist() {
        val entries = nextWords.flatMap { (previous, words) ->
            words.map { (next, count) -> Triple(previous, next, count) }
        }.sortedByDescending { it.third }.take(1500)

        val phrases = phraseNextWords.flatMap { (context, words) ->
            words.map { (next, count) -> Triple(context, next, count) }
        }.sortedByDescending { it.third }.take(2500)

        store.edit()
            .putString(storeKey, entries.joinToString("|") { "${it.first}>${it.second}=${it.third}" })
            .putString(trigramStoreKey, phrases.joinToString("|") { "${it.first}>${it.second}=${it.third}" })
            .apply()
    }
}
