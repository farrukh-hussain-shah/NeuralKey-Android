package com.neuralkey.aikeyboard.ime

import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.neuralkey.aikeyboard.data.Prefs
import com.neuralkey.core.keyboard.KeyboardLanguage
import com.neuralkey.core.prediction.LearningSource
import com.neuralkey.core.prediction.Suggestion
import com.neuralkey.core.prediction.SuggestionStrip
import com.neuralkey.core.prediction.TextContext
import com.neuralkey.core.prediction.TextPredictionEngine
import com.neuralkey.core.prediction.WordNormalizer
import com.neuralkey.core.rules.NumberPadCalculator
import java.text.BreakIterator

/** What the field being typed in allows (from its EditorInfo). */
data class FieldInfo(
    val kind: FieldKind = FieldKind.TEXT,
    val startLayer: Layer = Layer.LETTERS,
    val returnKind: ReturnKind = ReturnKind.RETURN,
    val imeAction: Int = EditorInfo.IME_ACTION_NONE,
    val isMultiLine: Boolean = false,
    val isPassword: Boolean = false,
    val isIncognito: Boolean = false,
    val suggestionsAllowed: Boolean = true,
    val autocorrectAllowed: Boolean = true,
    val capitalizes: Boolean = true,
    val inputType: Int = 0,
) {
    /** Nothing typed here is learned or kept: passwords and incognito fields. */
    val isPrivate: Boolean get() = isPassword || isIncognito

    companion object {
        fun of(info: EditorInfo?): FieldInfo {
            if (info == null) return FieldInfo()
            val type = info.inputType
            val cls = type and InputType.TYPE_MASK_CLASS
            val variation = type and InputType.TYPE_MASK_VARIATION
            val flags = type and InputType.TYPE_MASK_FLAGS
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            val noEnterAction = info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
            val multiLine = cls == InputType.TYPE_CLASS_TEXT && flags and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
            val isPassword = (cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
            val incognito = info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
            val kind = when {
                cls != InputType.TYPE_CLASS_TEXT -> FieldKind.TEXT
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> FieldKind.EMAIL
                variation == InputType.TYPE_TEXT_VARIATION_URI -> FieldKind.URL
                action == EditorInfo.IME_ACTION_SEARCH -> FieldKind.SEARCH
                else -> FieldKind.TEXT
            }
            val layer = when (cls) {
                InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> Layer.NUMBER_PAD
                InputType.TYPE_CLASS_PHONE -> Layer.PHONE
                else -> Layer.LETTERS
            }
            val returnKind = if (noEnterAction || multiLine) ReturnKind.RETURN else when (action) {
                EditorInfo.IME_ACTION_GO -> ReturnKind.GO
                EditorInfo.IME_ACTION_SEARCH -> ReturnKind.SEARCH
                EditorInfo.IME_ACTION_SEND -> ReturnKind.SEND
                EditorInfo.IME_ACTION_NEXT -> ReturnKind.NEXT
                EditorInfo.IME_ACTION_DONE -> ReturnKind.DONE
                EditorInfo.IME_ACTION_PREVIOUS -> ReturnKind.PREVIOUS
                else -> ReturnKind.RETURN
            }
            val technical = kind == FieldKind.EMAIL || kind == FieldKind.URL ||
                variation == InputType.TYPE_TEXT_VARIATION_FILTER || variation == InputType.TYPE_TEXT_VARIATION_PERSON_NAME && false
            return FieldInfo(
                kind = kind,
                startLayer = layer,
                returnKind = returnKind,
                imeAction = if (noEnterAction) EditorInfo.IME_ACTION_NONE else action,
                isMultiLine = multiLine,
                isPassword = isPassword,
                isIncognito = incognito,
                suggestionsAllowed = cls == InputType.TYPE_CLASS_TEXT && !isPassword && !technical,
                autocorrectAllowed = cls == InputType.TYPE_CLASS_TEXT && !isPassword && !technical &&
                    flags and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0,
                capitalizes = cls == InputType.TYPE_CLASS_TEXT && !isPassword && !technical,
                inputType = type,
            )
        }
    }
}

/**
 * The typing logic of the keyboard (iOS KeyboardController): characters, delete, space with
 * autocorrect (and undo with delete), double-space period, auto-capitals, suggestions, the
 * number pad's "=", the IME action of the return key, and moving the cursor.
 * Runs on the main thread only.
 */
class KeyboardController(
    private val prefs: Prefs,
    private val connection: () -> InputConnection?,
    private val onLayoutChanged: () -> Unit,
) {
    var field by mutableStateOf(FieldInfo())
        private set
    var language by mutableStateOf(prefs.currentKeyboardLanguage)
        private set
    var layer by mutableStateOf(Layer.LETTERS)
        private set
    var shift by mutableStateOf(ShiftState.OFF)
        private set
    var strip by mutableStateOf(SuggestionStrip.EMPTY)
        private set
    /** True while there is text being typed (the toolbar turns into the suggestion row). */
    var isTyping by mutableStateOf(false)
        private set
    var hasText by mutableStateOf(false)
        private set

    var engine: TextPredictionEngine = TextPredictionEngine(null, com.neuralkey.core.prediction.UserDictionary(), language.code)

    private var selStart = 0
    private var selEnd = 0
    private var lastSpaceAt = 0L
    private var autoSpaceAdded = false
    private data class Correction(val original: String, val corrected: String, val separator: String)
    private var lastCorrection: Correction? = null
    private var batch = 0

    // ---------- Field ----------

    fun startInput(info: EditorInfo?, restarting: Boolean) {
        val f = FieldInfo.of(info)
        field = f
        selStart = info?.initialSelStart ?: 0
        selEnd = info?.initialSelEnd ?: 0
        if (!restarting || layer == Layer.NUMBER_PAD || layer == Layer.PHONE || f.startLayer != Layer.LETTERS) layer = f.startLayer
        lastCorrection = null
        autoSpaceAdded = false
        if (shift == ShiftState.CAPS_LOCK && !restarting) shift = ShiftState.OFF
        refresh()
        onLayoutChanged()
    }

    fun changeLanguage(l: KeyboardLanguage) {
        language = l
        prefs.currentKeyboardLanguage = l
        if (layer != Layer.NUMBER_PAD && layer != Layer.PHONE && layer != Layer.PHONE_SYMBOLS) layer = Layer.LETTERS
        refresh()
        onLayoutChanged()
    }

    fun selectionChanged(newStart: Int, newEnd: Int) {
        val moved = newStart != selStart || newEnd != selEnd
        selStart = newStart
        selEnd = newEnd
        if (moved && batch == 0) {
            // The user moved the cursor: a correction can no longer be undone.
            lastCorrection = null
            autoSpaceAdded = false
            refresh()
        }
    }

    // ---------- Keys ----------

    fun onText(text: String) {
        val ic = connection() ?: return
        if (layer == Layer.NUMBER_PAD && text == "=") {
            val result = NumberPadCalculator.result(before(64))
            if (result != null) { commit(ic, "=$result "); refresh(); return }
        }
        edit(ic) {
            // A space the keyboard added after a suggestion goes before punctuation.
            if (autoSpaceAdded && text.length == 1 && text[0] in ".,?!:;)]}…%" && before(1) == " ") {
                ic.deleteSurroundingText(1, 0)
            }
            commit(ic, text)
        }
        autoSpaceAdded = false
        lastCorrection = null
        if (shift == ShiftState.ON && layer == Layer.LETTERS) shift = ShiftState.OFF
        // After an apostrophe on the numbers layer, go back to letters (iOS).
        if ((layer == Layer.NUMBERS || layer == Layer.SYMBOLS) && (text == "'" || text == "’")) changeLayer(Layer.LETTERS)
        refresh()
    }

    fun onBackspace(wholeWord: Boolean) {
        val ic = connection() ?: return
        autoSpaceAdded = false
        if (selEnd > selStart) { commit(ic, ""); refresh(); return }
        val correction = lastCorrection
        if (correction != null && before(correction.corrected.length + correction.separator.length) == correction.corrected + correction.separator) {
            // Delete right after an autocorrection puts back what was typed.
            edit(ic) {
                ic.deleteSurroundingText(correction.corrected.length + correction.separator.length, 0)
                commit(ic, correction.original)
            }
            lastCorrection = null
            refresh()
            return
        }
        lastCorrection = null
        val text = before(64)
        if (text.isEmpty()) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        } else if (wholeWord) {
            var end = text.length
            while (end > 0 && text[end - 1].isWhitespace()) end--
            while (end > 0 && WordNormalizer.isWordCharacter(text[end - 1])) end--
            if (end == text.length) end = text.length - lastGraphemeLength(text)
            ic.deleteSurroundingText(text.length - end, 0)
        } else {
            ic.deleteSurroundingText(lastGraphemeLength(text), 0)
        }
        refresh()
    }

    fun onSpace() {
        val ic = connection() ?: return
        val now = SystemClock.uptimeMillis()
        val text = before(64)
        // Double space types a period (within 400 ms, after a word).
        if (now - lastSpaceAt < DOUBLE_SPACE && text.endsWith(" ") && text.length >= 2 &&
            (text[text.length - 2].isLetterOrDigit() || text[text.length - 2] in "\"')") && layer == Layer.LETTERS && field.kind == FieldKind.TEXT) {
            edit(ic) {
                ic.deleteSurroundingText(1, 0)
                commit(ic, ". ")
            }
            lastSpaceAt = 0
            lastCorrection = null
            autoSpaceAdded = false
            refresh()
            return
        }
        lastSpaceAt = now
        val context = TextContext.of(text)
        val word = context.currentWord
        val correction = strip.autocorrection
        if (word.isNotEmpty() && correction != null && correction != word && prefs.autocorrect && field.autocorrectAllowed) {
            edit(ic) {
                ic.deleteSurroundingText(word.length, 0)
                commit(ic, "$correction ")
            }
            lastCorrection = Correction(word, correction, " ")
            learn(correction, context, LearningSource.TYPED)
        } else {
            commit(ic, " ")
            if (word.isNotEmpty()) learn(word, context, LearningSource.TYPED)
            lastCorrection = null
        }
        autoSpaceAdded = false
        if (layer == Layer.NUMBERS || layer == Layer.SYMBOLS) changeLayer(Layer.LETTERS)
        refresh()
    }

    fun onShift(state: ShiftState) { shift = state }

    fun onReturn() {
        val ic = connection() ?: return
        lastCorrection = null
        autoSpaceAdded = false
        val action = field.imeAction
        if (!field.isMultiLine && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else if (field.isMultiLine || field.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT) {
            commit(ic, "\n")
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
        refresh()
    }

    fun changeLayer(l: Layer) {
        if (layer == l) return
        layer = l
        if (l == Layer.LETTERS) updateAutoCapitals()
        onLayoutChanged()
    }

    fun moveCursor(characters: Int) {
        val ic = connection() ?: return
        if (characters < 0) {
            val text = before(-characters * 2 + 4)
            var steps = -characters
            var n = 0
            while (steps > 0 && n < text.length) { n += lastGraphemeLength(text.substring(0, text.length - n)); steps-- }
            val target = (selStart - n).coerceAtLeast(0)
            ic.setSelection(target, target)
        } else if (characters > 0) {
            val after = ic.getTextAfterCursor(characters * 2 + 4, 0)?.toString().orEmpty()
            val n = minOf(characters, after.length).let { var c = 0; var i = 0; while (c < it && i < after.length) { i += Character.charCount(after.codePointAt(i)); c++ }; i }
            val target = selEnd + n
            ic.setSelection(target, target)
        }
    }

    /** A suggestion was tapped: it replaces the word being typed, then a space. */
    fun pick(s: Suggestion) {
        val ic = connection() ?: return
        val text = before(64)
        val context = TextContext.of(text)
        val word = context.currentWord
        edit(ic) {
            if (word.isNotEmpty()) ic.deleteSurroundingText(word.length, 0)
            commit(ic, s.text + " ")
        }
        learn(s.text, context, if (s.kind == Suggestion.Kind.VERBATIM) LearningSource.KEPT_TYPED_WORD else LearningSource.SELECTED_SUGGESTION)
        autoSpaceAdded = true
        lastCorrection = null
        lastSpaceAt = 0
        refresh()
    }

    /** Text put in by a panel (emoji, clipboard, AI). */
    fun insert(text: String) {
        val ic = connection() ?: return
        commit(ic, text)
        autoSpaceAdded = false
        lastCorrection = null
        refresh()
    }

    // ---------- Field text (for the AI panels) ----------

    /** The selected text, else the whole field (up to [limit] characters). */
    fun fieldText(limit: Int = 4000): String {
        val ic = connection() ?: return ""
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrEmpty()) return selected
        val extracted = runCatching { ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = limit }, 0) }.getOrNull()
        extracted?.text?.let { if (it.isNotEmpty() && extracted.partialStartOffset < 0) return it.toString() }
        val b = ic.getTextBeforeCursor(limit, 0)?.toString().orEmpty()
        val a = ic.getTextAfterCursor(limit, 0)?.toString().orEmpty()
        return b + a
    }

    /** Replaces the selection, else the whole field, with [text]. */
    fun replaceFieldText(text: String) {
        val ic = connection() ?: return
        val selected = ic.getSelectedText(0)
        edit(ic) {
            if (selected.isNullOrEmpty()) {
                val extracted = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
                val length = extracted?.text?.length
                if (length != null && extracted.partialStartOffset < 0) {
                    ic.setSelection(0, length)
                } else {
                    val b = ic.getTextBeforeCursor(10_000, 0)?.length ?: 0
                    val a = ic.getTextAfterCursor(10_000, 0)?.length ?: 0
                    ic.deleteSurroundingText(b, a)
                }
            }
            commit(ic, text)
        }
        lastCorrection = null
        refresh()
    }

    // ---------- Helpers ----------

    private fun before(n: Int): String = connection()?.getTextBeforeCursor(n, 0)?.toString().orEmpty()

    private fun commit(ic: InputConnection, text: String) { ic.commitText(text, 1) }

    private inline fun edit(ic: InputConnection, block: () -> Unit) {
        batch++
        ic.beginBatchEdit()
        try { block() } finally { ic.endBatchEdit(); batch-- }
    }

    private fun lastGraphemeLength(text: String): Int {
        if (text.isEmpty()) return 0
        val it = BreakIterator.getCharacterInstance()
        it.setText(text)
        val end = it.last()
        val start = it.previous()
        return if (start == BreakIterator.DONE) 1 else end - start
    }

    private fun learn(word: String, context: TextContext, source: LearningSource) {
        if (field.isPrivate || !field.suggestionsAllowed) return
        runCatching { engine.learn(word, context, source) }
        dictionaryChanged = true
    }

    /** Set when the user dictionary has something new to save. */
    var dictionaryChanged = false

    /** Works out the suggestions and capitals again from the text before the cursor. */
    fun refresh() {
        val text = before(64)
        hasText = text.isNotEmpty() || !connection()?.getTextAfterCursor(1, 0).isNullOrEmpty()
        updateAutoCapitals(text)
        val context = TextContext.of(text)
        isTyping = context.currentWord.isNotEmpty() || (context.previousWord != null && text.endsWith(" ") && strip.slots.any { it != null })
        strip = if (field.suggestionsAllowed && layer != Layer.NUMBER_PAD && layer != Layer.PHONE && layer != Layer.PHONE_SYMBOLS && !field.isPrivate) {
            runCatching { SuggestionStrip.build(context, engine, prefs.autocorrect && field.autocorrectAllowed) }.getOrDefault(SuggestionStrip.EMPTY)
        } else SuggestionStrip.EMPTY
        isTyping = context.currentWord.isNotEmpty() || (text.isNotEmpty() && strip.slots.any { it != null } && !text.endsWith("\n"))
    }

    private fun updateAutoCapitals(text: String = before(64)) {
        if (shift == ShiftState.CAPS_LOCK || layer != Layer.LETTERS) return
        val ic = connection()
        val wantsCaps = field.capitalizes && language.capitalizesSentences && language.hasShiftKey &&
            ic != null && ic.getCursorCapsMode(field.inputType) != 0 && TextContext.of(text).currentWord.isEmpty()
        shift = if (wantsCaps) ShiftState.ON else ShiftState.OFF
    }

    companion object {
        const val DOUBLE_SPACE = 400L
    }
}
