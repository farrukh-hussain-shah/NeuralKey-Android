package com.neuralkey.core.prediction

/**
 * Every tunable value of word correction, completion, next-word prediction and learning.
 * Frequencies in the language packs are on a 10..99 scale, so the weights are too.
 * Same values as the iOS app (Shared/TextPrediction/TextPredictionConfiguration.swift).
 */
object PredictionConfig {
    const val MAX_EDIT_DISTANCE = 2
    const val PREFIX_LENGTH = 7
    const val MINIMUM_CORRECTION_LENGTH = 3
    const val SINGLE_EDIT_MAX_LENGTH = 4

    const val PENALTY_PER_EDIT = 25
    const val SHORTER_CORRECTION_PENALTY = 10
    const val MID_WORD_CORRECTION_PENALTY = 25
    const val LIKELY_TYPO_BONUS = 20
    const val NEIGHBOURING_KEY_BONUS = 10
    const val TRIGRAM_BONUS = 50
    const val MAX_COMPLETIONS_SCANNED = 4_000
    val SENTENCE_START_WORDS = listOf("I", "The", "I’m")
    val MID_SENTENCE_WORDS = listOf("and", "the", "to")

    const val USAGE_WEIGHT = 4
    const val BIGRAM_USAGE_WEIGHT = 8
    const val NEW_WORD_FREQUENCY = 40
    const val NEW_BIGRAM_FREQUENCY = 40
    const val MAX_FREQUENCY = 150
    const val USES_TO_CONFIRM_NEW_WORD = 2
    const val NEW_WORD_PREFIX_LENGTH = 2
    const val MAX_LEARNED_WORDS = 5_000
    const val MAX_BIGRAMS_PER_WORD = 20
    const val MAX_LEARNED_WORD_LENGTH = 32
}

/** One suggestion produced by [TextPredictionEngine]. */
data class Prediction(val text: String, val kind: Kind, val score: Int = 0) {
    enum class Kind { CORRECTION, COMPLETION, NEXT_WORD }
}

/** How a word reached the text, which decides how much the keyboard trusts it when learning. */
enum class LearningSource { TYPED, SELECTED_SUGGESTION, KEPT_TYPED_WORD }

/** Unicode code points of a string (the "letters" SymSpell and the edit distance work on). */
fun String.codePointArray(): IntArray {
    val result = IntArray(codePointCount(0, length))
    var at = 0
    for (i in result.indices) {
        result[i] = codePointAt(at)
        at += Character.charCount(result[i])
    }
    return result
}

/** Whether this key starts with [prefix], code point by code point (Hindi vowel signs join letters). */
fun String.hasLetterPrefix(prefix: String): Boolean = startsWith(prefix)

object WordNormalizer {
    fun key(word: String): String =
        if (word.all { it in 'a'..'z' || it == '\'' || it == ' ' }) word else word.lowercase().replace('’', '\'')

    fun isWordCharacter(c: Char): Boolean = Character.isLetter(c) || c == '\'' || c == '’' ||
        // Combining marks (Hindi vowel signs, Arabic harakat) are part of words.
        Character.getType(c).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() }

    fun isLearnable(word: String): Boolean {
        val count = word.codePointCount(0, word.length)
        if (count < 2 || count > PredictionConfig.MAX_LEARNED_WORD_LENGTH) return false
        if (word.none { Character.isLetter(it) }) return false
        return word.all { isWordCharacter(it) || it == '-' }
    }

    /** "HEL" -> "HELLO", "Hel" -> "Hello"; names keep their capital. */
    fun applyCasing(typed: String, suggestion: String): String {
        if (typed.length > 1 && typed == typed.uppercase() && typed != typed.lowercase()) return suggestion.uppercase()
        val first = typed.firstOrNull()
        if (first != null && Character.isUpperCase(first)) return capitalizeFirst(suggestion)
        return suggestion
    }

    private val englishCapitalized = setOf(
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        "january", "february", "april", "june", "july", "august", "september", "october",
        "november", "december", "english", "christmas", "easter", "ramadan", "eid",
    )

    /** English packs are lowercase: "i" -> "I", days and months get their capital. */
    fun displayForm(word: String, language: String): String {
        if (language != "en") return word
        return if (' ' in word) word.split(" ").joinToString(" ") { englishForm(it) } else englishForm(word)
    }

    private fun englishForm(part: String): String {
        val key = key(part)
        return when {
            key == "i" || key.startsWith("i'") -> "I" + part.drop(1)
            key in englishCapitalized -> capitalizeFirst(part)
            else -> part
        }
    }

    fun capitalizeFirst(word: String): String =
        if (word.isEmpty()) word else word.substring(0, 1).uppercase() + word.substring(1)
}

/**
 * What prediction needs to know about the text before the cursor.
 *   "I love coff|" -> currentWord "coff", previousWord "love"
 *   "Thanks. |"    -> currentWord "",     previousWord null, sentence start
 */
data class TextContext(
    val currentWord: String,
    val previousWord: String?,
    val isSentenceStart: Boolean,
    val wordBeforePrevious: String? = null,
) {
    companion object {
        fun of(textBeforeCursor: String): TextContext {
            val text = textBeforeCursor
            val current = trailingWord(text)
            val beforeCurrent = text.substring(0, text.length - current.length)
            val beforeSpaces = beforeCurrent.trimEnd(' ')
            val isSentenceStart = beforeSpaces.isEmpty() || endsSentence(beforeSpaces.last())
            val hasSpaceBefore = beforeSpaces.length < beforeCurrent.length
            val previous = trailingWord(beforeSpaces)
            val previousWord = if (hasSpaceBefore && previous.isNotEmpty()) previous else null
            val beforePrevious = beforeSpaces.substring(0, beforeSpaces.length - previous.length)
            val beforePreviousSpaces = beforePrevious.trimEnd(' ')
            val first = trailingWord(beforePreviousSpaces)
            val hasSpaceBetween = beforePreviousSpaces.length < beforePrevious.length
            val wordBeforePrevious = if (previousWord != null && hasSpaceBetween && first.isNotEmpty()) first else null
            return TextContext(current, previousWord, isSentenceStart, wordBeforePrevious)
        }

        fun currentWord(text: String): String = trailingWord(text)

        private fun trailingWord(text: String): String {
            var start = text.length
            while (start > 0 && WordNormalizer.isWordCharacter(text[start - 1])) start--
            return text.substring(start)
        }

        private fun endsSentence(c: Char): Boolean =
            c == '.' || c == '!' || c == '?' || c == '\n' || c == '۔' || c == '؟' || c == '।' || c == '॥'
    }
}

object EditDistance {
    /**
     * Damerau–Levenshtein (optimal string alignment). Returns null as soon as the distance must
     * exceed [maxDistance].
     */
    fun damerauLevenshtein(a: IntArray, b: IntArray, maxDistance: Int): Int? {
        if (kotlin.math.abs(a.size - b.size) > maxDistance) return null
        if (a.isEmpty() || b.isEmpty()) {
            val d = maxOf(a.size, b.size)
            return if (d <= maxDistance) d else null
        }
        var twoBack = IntArray(b.size + 1)
        var last = IntArray(b.size + 1) { it }
        var row = IntArray(b.size + 1)
        for (i in 1..a.size) {
            row[0] = i
            var rowMin = i
            for (j in 1..b.size) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var d = minOf(last[j] + 1, row[j - 1] + 1, last[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d = minOf(d, twoBack[j - 2] + 1)
                }
                row[j] = d
                if (d < rowMin) rowMin = d
            }
            if (rowMin > maxDistance) return null
            val t = twoBack
            twoBack = last
            last = row
            row = t
        }
        val d = last[b.size]
        return if (d <= maxDistance) d else null
    }
}

/** Bonuses for the most common one-edit typos (skipped, swapped, doubled letter, neighbour key). */
object TypoModel {
    enum class Kind { MISSING_LETTER, SWAPPED_LETTERS, DOUBLED_LETTER, NEIGHBOURING_KEY, OTHER }

    fun kind(typed: IntArray, correction: IntArray): Kind {
        if (correction.size == typed.size + 1 && extraLetterPosition(correction, typed) != null) return Kind.MISSING_LETTER
        if (typed.size == correction.size + 1) {
            val extra = extraLetterPosition(typed, correction) ?: return Kind.OTHER
            val letter = typed[extra]
            val repeats = (extra > 0 && typed[extra - 1] == letter) || (extra + 1 < typed.size && typed[extra + 1] == letter)
            return if (repeats) Kind.DOUBLED_LETTER else Kind.OTHER
        }
        if (typed.size != correction.size) return Kind.OTHER
        val diffs = typed.indices.filter { typed[it] != correction[it] }
        if (diffs.size == 2 && diffs[1] == diffs[0] + 1 &&
            typed[diffs[0]] == correction[diffs[1]] && typed[diffs[1]] == correction[diffs[0]]
        ) return Kind.SWAPPED_LETTERS
        if (diffs.size == 1 && neighbours(typed[diffs[0]], correction[diffs[0]])) return Kind.NEIGHBOURING_KEY
        return Kind.OTHER
    }

    fun bonus(kind: Kind): Int = when (kind) {
        Kind.MISSING_LETTER, Kind.SWAPPED_LETTERS, Kind.DOUBLED_LETTER -> PredictionConfig.LIKELY_TYPO_BONUS
        Kind.NEIGHBOURING_KEY -> PredictionConfig.NEIGHBOURING_KEY_BONUS
        Kind.OTHER -> 0
    }

    private fun extraLetterPosition(longer: IntArray, shorter: IntArray): Int? {
        var p = 0
        while (p < shorter.size && longer[p] == shorter[p]) p++
        for (i in p until shorter.size) if (longer[i + 1] != shorter[i]) return null
        return p
    }

    private val positions: Map<Int, Pair<Double, Double>> = buildMap {
        listOf("qwertyuiop" to 0.0, "asdfghjkl" to 0.5, "zxcvbnm" to 1.5).forEachIndexed { row, (letters, offset) ->
            letters.forEachIndexed { col, c -> put(c.code, (col + offset) to row.toDouble()) }
        }
    }

    private fun neighbours(a: Int, b: Int): Boolean {
        val p = positions[a] ?: return false
        val q = positions[b] ?: return false
        val dx = kotlin.math.abs(p.first - q.first)
        val dy = kotlin.math.abs(p.second - q.second)
        return (dy == 0.0 && dx == 1.0) || (dy == 1.0 && dx <= 0.5)
    }
}
