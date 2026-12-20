package com.neuralkey.core.rules

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * The number pad's "=": works out the sum typed just before the cursor.
 * "12+56" then = gives "68"; × ÷ − accepted; * and / before + and -; up to 10 decimals;
 * no result on a division by zero (as iOS NumberPadCalculator).
 */
object NumberPadCalculator {
    private val operators = setOf('+', '-', '*', '/', '×', '÷', '−')
    private val digits = "0123456789.".toSet()

    fun result(textBeforeCursor: String): String? {
        val expression = textBeforeCursor.reversed().takeWhile { it in digits || it in operators }.reversed()
        val (numbers, signs) = parse(expression) ?: return null
        if (signs.isEmpty()) return null
        var i = 0
        while (i < signs.size) {
            val sign = signs[i]
            if (sign != '*' && sign != '/') { i++; continue }
            if (sign == '/' && numbers[i + 1].signum() == 0) return null
            numbers[i] = if (sign == '*') numbers[i].multiply(numbers[i + 1])
            else numbers[i].divide(numbers[i + 1], MathContext.DECIMAL128)
            numbers.removeAt(i + 1)
            signs.removeAt(i)
        }
        var total = numbers[0]
        for (k in signs.indices) total = if (signs[k] == '+') total.add(numbers[k + 1]) else total.subtract(numbers[k + 1])
        return format(total)
    }

    private fun parse(expression: String): Pair<MutableList<BigDecimal>, MutableList<Char>>? {
        var start = 0
        var negative = false
        while (start < expression.length && expression[start] in operators) {
            negative = expression[start] == '-' || expression[start] == '−'
            start++
        }
        val numbers = mutableListOf<BigDecimal>()
        val signs = mutableListOf<Char>()
        val current = StringBuilder()
        fun endNumber(): Boolean {
            val s = current.toString()
            if (s.isEmpty() || s == "." || s.count { it == '.' } > 1) return false
            val v = s.toBigDecimalOrNull() ?: return false
            numbers.add(if (numbers.isEmpty() && negative) v.negate() else v)
            current.clear()
            return true
        }
        for (c in expression.substring(start)) {
            if (c in digits) current.append(c) else {
                if (!endNumber()) return null
                signs.add(when (c) { '×' -> '*'; '÷' -> '/'; '−' -> '-'; else -> c })
            }
        }
        if (!endNumber() || numbers.size != signs.size + 1) return null
        return numbers to signs
    }

    private fun format(value: BigDecimal): String {
        val rounded = value.setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
        return if (rounded.signum() == 0) "0" else rounded.toPlainString()
    }
}

data class ClipboardItem(
    val id: String,
    val text: String,
    val copiedAt: Long,
    val isPinned: Boolean = false,
)

/**
 * Copied texts, pinned first then newest. Unpinned ones expire after 30 minutes, at most 40
 * unpinned are kept, each cut to 5,000 characters; copying the same text again moves it up and
 * keeps its pin (iOS ClipboardHistory).
 */
class ClipboardHistory(initial: List<ClipboardItem>, private val now: () -> Long = System::currentTimeMillis) {
    companion object {
        const val LIFETIME_MILLIS = 30 * 60 * 1000L
        const val MAX_UNPINNED = 40
        const val MAX_LENGTH = 5_000
    }

    var items: List<ClipboardItem> = initial
        private set

    init { removeExpired() }

    val visibleItems: List<ClipboardItem> get() = items.filter { it.isPinned } + items.filter { !it.isPinned }
    val hasUnpinned: Boolean get() = items.any { !it.isPinned }

    /** Returns true when the list changed. */
    fun add(text: String): Boolean {
        val cut = text.take(MAX_LENGTH)
        if (cut.isBlank()) return false
        val existing = items.firstOrNull { it.text == cut }
        if (existing != null && items.firstOrNull() == existing && !existing.isPinned) {
            items = listOf(existing.copy(copiedAt = now())) + items.drop(1)
            return true
        }
        val item = existing?.copy(copiedAt = now()) ?: ClipboardItem(java.util.UUID.randomUUID().toString(), cut, now())
        items = listOf(item) + items.filter { it.id != item.id }
        trim()
        return true
    }

    fun togglePin(id: String) {
        items = items.map { if (it.id == id) it.copy(isPinned = !it.isPinned, copiedAt = if (it.isPinned) now() else it.copiedAt) else it }
    }

    fun setPinned(ids: Set<String>) {
        items = items.map {
            val pinned = it.id in ids
            if (pinned == it.isPinned) it else it.copy(isPinned = pinned, copiedAt = if (!pinned) now() else it.copiedAt)
        }
    }

    fun delete(id: String) { items = items.filter { it.id != id } }

    fun clearUnpinned() { items = items.filter { it.isPinned } }

    fun removeExpired(): Boolean {
        val cutoff = now() - LIFETIME_MILLIS
        val kept = items.filter { it.isPinned || it.copiedAt > cutoff }
        val changed = kept.size != items.size
        items = kept
        return changed
    }

    private fun trim() {
        var unpinned = 0
        items = items.filter { if (it.isPinned) true else { unpinned++; unpinned <= MAX_UNPINNED } }
    }
}

/** Rewrites: Improve costs 3, Translate 1, only when the AI answered (iOS RewriteBalance). */
object RewriteCost {
    const val IMPROVE = 3
    const val TRANSLATE = 1
}

/** The notice chip in the keyboard's strip; one at a time, in this order. */
sealed class KeyboardBanner {
    object Update : KeyboardBanner()
    data class LowRewrites(val left: Int) : KeyboardBanner()

    companion object {
        fun resolve(
            latestVersionCode: Int,
            isForceUpdate: Boolean,
            minimumRewrite: Int,
            build: Int,
            balance: Int,
            isUnlimited: Boolean,
        ): KeyboardBanner? {
            val hasUpdate = latestVersionCode > build
            if (hasUpdate && isForceUpdate) return Update
            if (!isUnlimited && balance < minimumRewrite) return LowRewrites(balance)
            return if (hasUpdate) Update else null
        }
    }
}
