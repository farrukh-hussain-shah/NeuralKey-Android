package com.neuralkey.aikeyboard.ime

import com.neuralkey.core.keyboard.KeyboardLanguage
import com.neuralkey.core.keyboard.KeyboardLanguage.ARABIC
import com.neuralkey.core.keyboard.KeyboardLanguage.ENGLISH
import com.neuralkey.core.keyboard.KeyboardLanguage.FRENCH
import com.neuralkey.core.keyboard.KeyboardLanguage.GERMAN
import com.neuralkey.core.keyboard.KeyboardLanguage.HINDI
import com.neuralkey.core.keyboard.KeyboardLanguage.PORTUGUESE
import com.neuralkey.core.keyboard.KeyboardLanguage.RUSSIAN
import com.neuralkey.core.keyboard.KeyboardLanguage.SPANISH
import com.neuralkey.core.keyboard.KeyboardLanguage.URDU

/**
 * What holding a key offers. The first choice is nearest the finger, and is the small character in the key's corner.
 * - The top row offers its digit first, like Gboard.
 * - Latin letters and Russian offer the sign that sits at their place on the ?123 page (Gboard's "long press for
 *   symbols"), then the language's accents, most used first.
 * - Urdu, Hindi and Arabic offer their own letters first: the shift layer's and the ones that have no key.
 */
object HeldChoices {
    fun of(key: Key, shifted: Boolean, language: KeyboardLanguage): List<String> {
        key.holds?.let { return it }
        val value = (key.action as? KeyAction.Text)?.value ?: return emptyList()
        if (value !in language.letterRows.flatten()) return listOfNotNull(key.hint) + signs(value, language)
        val shown = if (shifted) language.shifted(value) else value
        val native = when (language) {
            URDU, HINDI -> listOf(if (shifted) value else language.shifted(value)) + OWN_LETTERS[language].orEmpty().let { it[shown].orEmpty() + it[value].orEmpty() }
            ARABIC, RUSSIAN -> OWN_LETTERS.getValue(language)[value].orEmpty()
            else -> ACCENTS[language].orEmpty()[value] ?: ACCENTS.getValue(ENGLISH)[value].orEmpty()
        }.map { if (shifted && language.capitalizesSentences) capital(it) else it }
        val sign = listOfNotNull(key.sign)
        val more = SIGNS[value].orEmpty() + MORE[value].orEmpty()
        val all = if (language in OWN_LETTERS) native + sign else sign + native
        return (listOfNotNull(key.hint) + all + more).distinct() - shown
    }

    /** The small character in the corner of a letter key. */
    fun corner(key: Key, shifted: Boolean, language: KeyboardLanguage): String? =
        key.hint ?: if (key.sign == null) null else of(key, shifted, language).firstOrNull()

    private fun capital(letter: String) = if (letter == "ß") "ẞ" else letter.uppercase()

    private fun signs(value: String, language: KeyboardLanguage): List<String> {
        val digit = language.digits.indexOf(value)
        val western = if (digit >= 0) ENGLISH.digits[digit] else value
        return (if (western != value) listOf(western) else emptyList()) + SIGNS[western].orEmpty()
    }

    private fun table(vararg rows: String): Map<String, List<String>> = rows.associate { row -> row.split(" ").let { it.first() to it.drop(1) } }

    private val ACCENTS: Map<KeyboardLanguage, Map<String, List<String>>> = mapOf(
        ENGLISH to table(
            "a á à â ä æ ã å ā", "c ç ć č", "e é è ê ë ē", "i í î ï ī ì į", "l ł", "n ñ ń", "o ó ô ö ò œ ø ō õ",
            "s ß ś š", "u ú û ü ù ū", "y ý ÿ", "z ž ź ż",
        ),
        PORTUGUESE to table("a á ã à â ä å æ ā ª", "c ç ć č", "e é ê è ë ę ė ē", "i í î ì ï į ī", "o ó õ ô ò ö œ ø ō º", "u ú ü ù û ū"),
        SPANISH to table("a á à ä â ã å ą æ ā ª", "c ç ć č", "e é è ë ê ę ė ē", "i í ï ì î į ī", "n ñ ń", "o ó ò ö ô õ ø œ ō º", "u ú ü ù û ū", "ñ ń"),
        FRENCH to table("a à â æ á ä ã å ā ª", "c ç ć č", "e é è ê ë ę ė ē", "i î ï ì í į ī", "o ô œ ö ò ó õ ø ō º", "u ù û ü ú ū", "y ÿ ý"),
        GERMAN to table("a ä â à á æ ã å ā", "e é è ê ë ė", "i í î ï ì ī", "o ö ô ò ó õ œ ø ō", "s ß ś š", "u ü û ù ú ū", "ü ű", "ö ő ø œ", "ä æ"),
    )

    /** Letters of the language itself, beyond the ones its shift layer already has. */
    private val OWN_LETTERS: Map<KeyboardLanguage, Map<String, List<String>>> = mapOf(
        URDU to table(
            "ا أ إ ٱ", "و ؤ", "ی ئ ي ى", "ے ۓ", "ہ ۂ ۃ ھ ه", "ئ ء أ", "ت ة", "ک ك", "س ﷺ \u0610 \u0613 \u0612 \u0611", "ل لا", "ر ڑ", "ن ں", "ھ ه", "گ غ",
        ),
        HINDI to table(
            "ा आ ॅ", "ि इ", "ी ई", "ु उ", "ू ऊ", "े ए ॅ ऍ ॆ", "ै ऐ", "ो ओ ॊ", "ौ औ", "् ्र र्", "ॉ ऑ ॅ ऍ", "ं ँ ः ़ ऽ",
            "क क़ क्ष ङ", "ख ख़", "ग ग़ ङ", "ज ज़ ज्ञ ञ", "ड ड़", "ढ ढ़", "फ फ़", "प फ़", "त त्र त्त", "ट ट्र", "र ्र र् ऋ", "न ण ञ ङ ऩ", "ल ळ ऌ", "स श्र ष",
            "श श्र", "य य़", "म ॐ ं", "ह ः", "ब ब्र", "द द्ध द्य द्व", "च च्च", "व व्य",
        ),
        ARABIC to table(
            "ا أ إ آ ٱ ء", "ل لا لأ لإ لآ", "و ؤ", "ى ئ", "ي ئ ى", "ه هـ ة", "ت ة", "ك گ ک", "ج چ", "ب پ", "ف ڤ ڢ", "ق ڨ ڧ", "ز ژ", "ء أ ؤ ئ إ",
        ),
        RUSSIAN to table("е ё", "ь ъ"),
    )

    /** Offered last. */
    private val MORE: Map<String, List<String>> = table(
        "q ² ³", "e €", "f %", "k =", "l ;", "z ¡ ¿", "x '", "c ·", "v < >", "b :", "n `", "m ¡",
        "у ў", "г ґ", "и і ї", "э є", "ы і", "н №", "р ₽",
        "ش ڜ", "ن ں", "ة ه",
    )

    /** Digits, punctuation and symbols, the same in every language. */
    private val SIGNS: Map<String, List<String>> = table(
        "0 ° ∅ ⁰", "1 ½ ⅓ ¼ ¹", "2 ² ⅔", "3 ³ ¾", "4 ⁴ ¤", "5 ⁵ ⅝", "6 ⁶ ^", "7 ⁷ ⅞", "8 ⁸ *", "9 ⁹ (",
        "@ © ®", "# №", "_ – — -", "- – — · _", "+ ±", "/ \\ | ÷", "= ≠ ≈ ∞", "* ★ † ‡ • ×", "% ‰ ℅", "& §",
        "€ $ £ ¥ ₩ ₽ ¢", "$ € £ ¥ ₹ ₩ ₽ ¢", "£ $ € ¥ ₩ ₽ ¢", "₹ $ € £ ¥", "¢ $ € £", "¥ $ € £ ₩",
        ". … , ? ! # @ : ; - ' \" / ( ) & %", ", ; : … ! ?", "? ¿ ‽", "! ¡", ": ; …", "; : …", "' ‘ ’ ` ‚ ‹ ›", "\" “ ” „ « »", "( < { [", ") > } ]",
        "~ ≈ ≃", "` ´ '", "| ¦ \\ /", "• · ● ○ ■ □ ♪ ♥ ♠ ♦ ♣", "√ ∛ ∑ ∫", "π Π Ω μ", "÷ / :", "× * ✕", "¶ § †", "∆ ▲ ▼",
        "^ ↑ ↓ ← →", "° ′ ″ ℃ ℉", "{ ( [ <", "} ) ] >", "\\ / |", "© ®", "® © ™", "™ ℠ ®", "✓ ✔ ✗ ✘", "[ ( { <", "] ) } >", "< ≤ « ‹ ←", "> ≥ » › →",
        ".com .net .org .edu .gov .co .io",
        "، , ؛ ٪ ٭", "؛ ; :", "؟ ? ¿", "٪ % ‰", "۔ . ، ؟ ! ؛ \u0600 \u0614 ٭", "। ॥ . ? ! ॐ ः ऽ ॰",
        "\u064B \u064C \u064D \u064E \u064F \u0650 \u0651 \u0652", "\u064F \u064E \u0650 \u0651 \u0657 \u0670 \u0652 \u064B",
    )
}
