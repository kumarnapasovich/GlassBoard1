package com.glassboard.keyboard

import android.content.Context

/**
 * Word list for one language: a bundled base list (most common words first)
 * plus the words the user types. Each time the user types a word it moves up.
 */
class Dictionary(context: Context, private val code: String, private val alphabet: String) {
    private val base = HashMap<String, Int>()
    private val learned = HashMap<String, Int>()
    private var ordered: List<String> = emptyList()
    private val store = context.getSharedPreferences("learned_words", Context.MODE_PRIVATE)
    private val storeKey = "words_$code"

    init {
        try {
            context.assets.open("dict/$code.txt").bufferedReader().useLines { lines ->
                var rank = 0
                lines.forEach { raw ->
                    val w = raw.trim().lowercase()
                    if (w.isNotEmpty() && !base.containsKey(w)) {
                        base[w] = 100_000 - rank
                        rank++
                    }
                }
            }
        } catch (_: Exception) {
            // No bundled list: learned words still work.
        }
        store.getString(storeKey, "")?.split("|")?.forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) parts[1].toIntOrNull()?.let { learned[parts[0]] = it }
        }
        rebuild()
    }

    private fun score(w: String): Int = (base[w] ?: 0) + (learned[w] ?: 0) * 300

    private fun rebuild() {
        ordered = (base.keys + learned.keys).toSet().sortedByDescending { score(it) }
    }

    fun contains(word: String): Boolean = base.containsKey(word) || learned.containsKey(word)

    fun top(limit: Int): List<String> = ordered.take(limit)

    /** Words that start with [prefix] (already lowercase), most common first. */
    fun completions(prefix: String, limit: Int): List<String> {
        if (prefix.isEmpty()) return emptyList()
        return ordered.asSequence()
            .filter { it.length > prefix.length && it.startsWith(prefix) }
            .take(limit)
            .toList()
    }

    /** Best known word one edit away from [word] (lowercase), or null. */
    fun correction(word: String): String? {
        if (word.length < 2) return null
        var best: String? = null
        var bestScore = Int.MIN_VALUE
        for (candidate in edits1(word)) {
            if (contains(candidate)) {
                val s = score(candidate)
                if (s > bestScore) {
                    bestScore = s
                    best = candidate
                }
            }
        }
        return best
    }

    /**
     * Swipe typing: find the most common word whose letters appear in order along [path].
     * Path is the sequence of keys the finger crossed (lowercase letters).
     */
    fun glide(path: String): String? {
        if (path.length < 3) return null
        val first = path.first()
        val last = path.last()
        val pathSet = path.toSet()

        var best: String? = null
        var bestScore = Int.MIN_VALUE

        // Prefer words that match start/end and are a subsequence of the path
        for (word in ordered) {
            if (word.length < 2) continue
            if (word.first() != first || word.last() != last) continue
            if (word.length > path.length + 2) continue
            if (!isSubsequence(word, path)) continue
            // Path should cover most of the word's unique letters
            val covered = word.count { it in pathSet }
            if (covered * 10 < word.length * 6) continue
            val s = score(word) - (path.length - word.length).coerceAtLeast(0) * 40
            if (s > bestScore) {
                bestScore = s
                best = word
            }
            // Early exit for very common short matches
            if (best != null && word.length <= 5 && s > 80_000) break
        }
        return best
    }

    /** Top glide candidates for the suggestion bar while swiping. */
    fun glideCandidates(path: String, limit: Int): List<String> {
        if (path.length < 2) return emptyList()
        val first = path.first()
        val last = path.last()
        return ordered.asSequence()
            .filter { it.length >= 2 && it.first() == first }
            .filter { path.length < 3 || it.last() == last || isSubsequence(it.take(path.length.coerceAtMost(it.length)), path) }
            .filter { isSubsequence(it, path) || path.length < 4 }
            .take(limit)
            .toList()
    }

    private fun isSubsequence(word: String, path: String): Boolean {
        var i = 0
        for (ch in path) {
            if (i < word.length && word[i] == ch) i++
        }
        return i == word.length
    }

    fun learn(word: String) {
        val w = word.lowercase()
        if (w.length < 2 || w.any { !it.isLetter() }) return
        learned[w] = (learned[w] ?: 0) + 1
        rebuild()
        store.edit().putString(
            storeKey,
            learned.entries.sortedByDescending { it.value }.take(2000)
                .joinToString("|") { "${it.key}:${it.value}" }
        ).apply()
    }

    private fun edits1(w: String): Set<String> {
        val out = HashSet<String>()
        for (i in 0..w.length) {
            for (ch in alphabet) out.add(w.substring(0, i) + ch + w.substring(i))
        }
        for (i in w.indices) {
            out.add(w.substring(0, i) + w.substring(i + 1))
            for (ch in alphabet) out.add(w.substring(0, i) + ch + w.substring(i + 1))
        }
        for (i in 0 until w.length - 1) {
            out.add(w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2))
        }
        return out
    }
}
