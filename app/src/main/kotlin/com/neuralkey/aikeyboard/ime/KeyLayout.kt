package com.neuralkey.aikeyboard.ime

import com.neuralkey.core.keyboard.KeyboardLanguage
import java.util.Currency
import java.util.Locale

enum class Layer { LETTERS, NUMBERS, SYMBOLS, NUMBER_PAD, PHONE, PHONE_SYMBOLS }
enum class ShiftState { OFF, ON, CAPS_LOCK }
enum class FieldKind { TEXT, EMAIL, URL, SEARCH }
enum class ReturnKind { RETURN, GO, SEARCH, SEND, NEXT, DONE, PREVIOUS }

sealed interface KeyAction {
    data class Text(val value: String) : KeyAction
    object Backspace : KeyAction
    object Space : KeyAction
    object Shift : KeyAction
    data class SwitchLayer(val layer: Layer) : KeyAction
    object Return : KeyAction
    object Emoji : KeyAction
    object Blank : KeyAction
}

enum class KeyStyle { CHARACTER, FUNCTION, PRIMARY, TRANSPARENT }

/**
 * One size for every part of the keyboard (toolbar, keys, panels), so they always fit together.
 * It follows the screen's width like iOS, and is held back where that would make the keyboard too
 * tall: tablets, landscape and short phones.
 */
object KeyboardMetrics {
    const val STRIP = 50f
    const val KEYS = 4 * 55f + 4f
    private const val MAX_PORTRAIT = 0.44f
    private const val MAX_LANDSCAPE = 0.56f

    /** Pixels for one design point. */
    fun unit(widthPx: Int, heightPx: Int, density: Float): Float {
        val share = if (widthPx > heightPx) MAX_LANDSCAPE else MAX_PORTRAIT
        return minOf(widthPx / KeyLayout.DESIGN_WIDTH, density * 1.25f, heightPx * share / (STRIP + KEYS))
    }

    fun unit(metrics: android.util.DisplayMetrics): Float = unit(metrics.widthPixels, metrics.heightPixels, metrics.density)
}

/** One key in design points of the 402 pt iOS keyboard; [gapAfter] is the space to the next key. */
data class Key(
    val id: String,
    val action: KeyAction,
    val width: Float,
    val gapAfter: Float,
    val style: KeyStyle = KeyStyle.CHARACTER,
    val label: String? = null,
    val subtitle: String? = null,
)

data class KeyRow(val leadingInset: Float, val keys: List<Key>)

data class LayoutConfig(
    val language: KeyboardLanguage,
    val field: FieldKind,
    val returnKind: ReturnKind,
    val primaryReturn: Boolean,
    val showsGlobeBadge: Boolean,
)

/**
 * The keys of every layer, ported from the iOS KeyboardLayout (same widths and gaps on a 402 pt
 * wide keyboard). The emoji key carries the globe: tap for emoji, hold for keyboard languages.
 */
object KeyLayout {
    const val DESIGN_WIDTH = 402f
    private const val EDGE = 6f
    private const val GAP = 6f
    private const val SIDE = 44f

    val alternates: Map<String, List<String>> = mapOf(
        "a" to listOf("à", "á", "â", "ä", "æ", "ã", "å", "ā"),
        "c" to listOf("ç", "ć", "č"),
        "e" to listOf("è", "é", "ê", "ë", "ē", "ė", "ę"),
        "i" to listOf("î", "ï", "í", "ī", "į", "ì"),
        "l" to listOf("ł"),
        "n" to listOf("ñ", "ń"),
        "o" to listOf("ô", "ö", "ò", "ó", "œ", "ø", "ō", "õ"),
        "s" to listOf("ß", "ś", "š"),
        "u" to listOf("û", "ü", "ù", "ú", "ū"),
        "y" to listOf("ÿ"),
        "z" to listOf("ž", "ź", "ż"),
        "0" to listOf("°"),
        "-" to listOf("–", "—", "•"),
        "/" to listOf("\\"),
        "€" to listOf("$", "£", "¥", "₩", "₽", "¢"),
        "$" to listOf("€", "£", "¥", "₩", "₽", "¢"),
        "&" to listOf("§"),
        "." to listOf("…"),
        "?" to listOf("¿"),
        "!" to listOf("¡"),
        "'" to listOf("‘", "’", "`"),
        "\"" to listOf("„", "“", "”", "«", "»"),
        "\u064B" to listOf("\u064B", "\u064C", "\u064D", "\u064E", "\u064F", "\u0650", "\u0651", "\u0652"),
        "\u064F" to listOf("\u064F", "\u064E", "\u0650", "\u0651", "\u0657", "\u0670", "\u0652", "\u064B"),
    )

    fun alternatesFor(value: String, shifted: Boolean): List<String> {
        val list = alternates[value.lowercase()] ?: return emptyList()
        return if (shifted) list.map { it.uppercase() } else list
    }

    fun rows(layer: Layer, config: LayoutConfig): List<KeyRow> = when (layer) {
        Layer.LETTERS -> letterRows(config.language) + bottomRow(Layer.NUMBERS, config)
        Layer.NUMBERS -> numberRows(config.language) + bottomRow(Layer.LETTERS, config)
        Layer.SYMBOLS -> symbolRows(config.language) + bottomRow(Layer.LETTERS, config)
        Layer.NUMBER_PAD -> numberPadRows(config)
        Layer.PHONE -> phoneRows(PHONE_DIGITS, Layer.PHONE_SYMBOLS, "+*#")
        Layer.PHONE_SYMBOLS -> phoneRows(PHONE_SYMBOLS, Layer.PHONE, "123")
    }

    private fun charRow(chars: List<String>, inset: Float, width: Float, gap: Float): KeyRow =
        KeyRow(inset, chars.mapIndexed { i, v -> Key("key.$v", KeyAction.Text(v), width, if (i == chars.lastIndex) 0f else gap) })

    private fun List<Key>.withLastGap(gap: Float): List<Key> = if (isEmpty()) this else dropLast(1) + last().copy(gapAfter = gap)

    private val backspace = Key("key.delete", KeyAction.Backspace, SIDE, 0f, KeyStyle.FUNCTION)

    private fun letterRows(language: KeyboardLanguage): List<KeyRow> {
        val letters = language.letterRows
        val top = letters[0].size
        val keyWidth = (DESIGN_WIDTH - 2 * EDGE - (top - 1) * GAP) / top
        val middleWidth = letters[1].size * keyWidth + (letters[1].size - 1) * GAP
        val middleInset = EDGE + ((DESIGN_WIDTH - 2 * EDGE - middleWidth) / 2).coerceAtLeast(0f)
        val bottom = letters[2]
        val sides = if (language.hasShiftKey) 2 else 1
        // The bottom letters keep the top row's width unless they would not fit beside shift and delete.
        val room = DESIGN_WIDTH - 2 * EDGE - sides * SIDE - sides * GAP
        val bottomWidth = minOf(keyWidth, (room - (bottom.size - 1) * GAP) / bottom.size)
        val lettersWidth = bottom.size * bottomWidth + (bottom.size - 1) * GAP
        val bottomRow = if (language.hasShiftKey) {
            val sideGap = ((DESIGN_WIDTH - 2 * EDGE - 2 * SIDE - lettersWidth) / 2).coerceAtLeast(GAP)
            KeyRow(EDGE, listOf(Key("key.shift", KeyAction.Shift, SIDE, sideGap, KeyStyle.FUNCTION)) +
                charRow(bottom, 0f, bottomWidth, GAP).keys.withLastGap(sideGap) + backspace)
        } else {
            KeyRow(EDGE, charRow(bottom, 0f, bottomWidth, GAP).keys.withLastGap((DESIGN_WIDTH - 2 * EDGE - lettersWidth - SIDE).coerceAtLeast(GAP)) + backspace)
        }
        return listOf(charRow(letters[0], EDGE, keyWidth, GAP), charRow(letters[1], middleInset, keyWidth, GAP), bottomRow)
    }

    private val regionCurrency: String
        get() = runCatching { Currency.getInstance(Locale.getDefault()).symbol }.getOrNull()?.takeIf { it.length == 1 } ?: "$"

    private val otherCurrencies: List<String>
        get() {
            val primary = regionCurrency
            val others = mutableListOf("€", "£", "¥")
            val i = others.indexOf(primary)
            return if (i >= 0) others.also { it[i] = "$" } else if (primary == "$") others else listOf("$", "€", "£")
        }

    private fun numberRows(language: KeyboardLanguage): List<KeyRow> {
        val c = regionCurrency
        val (middle, punctuation) = when (language) {
            KeyboardLanguage.ARABIC -> listOf("-", "/", ":", "؛", "(", ")", c, "&", "@", "\"") to listOf(".", "،", "؟", "!", "'")
            KeyboardLanguage.URDU -> listOf("-", "/", ":", "؛", "(", ")", c, "&", "@", "\"") to listOf("۔", "،", "؟", "!", "\u0600")
            KeyboardLanguage.HINDI -> listOf("-", "/", "ः", "ऽ", "॰", "(", ")", c, "@", "\"") to listOf("।", "॥", ".", ",", "?", "!")
            else -> listOf("-", "/", ":", ";", "(", ")", c, "&", "@", "\"") to listOf(".", ",", "?", "!", "'")
        }
        return listOf(
            charRow(language.digits, EDGE, 33.6f, GAP),
            charRow(middle, EDGE, 33.6f, GAP),
            punctuationRow(Layer.SYMBOLS, "#+=", punctuation),
        )
    }

    private fun symbolRows(language: KeyboardLanguage): List<KeyRow> {
        val percent = if (language == KeyboardLanguage.ARABIC || language == KeyboardLanguage.URDU) "٪" else "%"
        val (middle, punctuation) = when (language) {
            KeyboardLanguage.URDU -> listOf("_", "\\", "|", "~", "<", ">", otherCurrencies[0], "\u0614", "٭", "•") to listOf(".", ",", "?", "!", "\u0600")
            KeyboardLanguage.HINDI -> (listOf("_", "\\", "&", "~", "<", ">") + otherCurrencies + "•") to listOf("।", "॥", "ॐ", ":", ";", "'")
            else -> (listOf("_", "\\", "|", "~", "<", ">") + otherCurrencies + "•") to listOf(".", ",", "?", "!", "'")
        }
        return listOf(
            charRow(listOf("[", "]", "{", "}", "#", percent, "^", "*", "+", "="), EDGE, 33.6f, GAP),
            charRow(middle, EDGE, 33.6f, GAP),
            punctuationRow(Layer.NUMBERS, language.numbersLabel, punctuation),
        )
    }

    private fun punctuationRow(target: Layer, label: String, punctuation: List<String>): KeyRow {
        val room = DESIGN_WIDTH - 2 * EDGE - 2 * SIDE - 2 * 14
        val width = (room - (punctuation.size - 1) * GAP) / punctuation.size
        return KeyRow(EDGE, listOf(Key("key.layer.$label", KeyAction.SwitchLayer(target), SIDE, 14f, KeyStyle.FUNCTION, label = label)) +
            charRow(punctuation, 0f, width, GAP).keys.withLastGap(14f) + backspace)
    }

    private fun bottomRow(target: Layer, config: LayoutConfig): KeyRow {
        val onLetters = target == Layer.NUMBERS
        val layerLabel = if (onLetters) config.language.numbersLabel else config.language.lettersLabel
        val layerKey = Key("key.layer.$layerLabel", KeyAction.SwitchLayer(target), 42f, GAP, KeyStyle.FUNCTION, label = layerLabel)
        val returnKey = Key("key.return", KeyAction.Return, if (config.field == FieldKind.SEARCH) 63f else 92f, 0f,
            if (config.primaryReturn) KeyStyle.PRIMARY else KeyStyle.FUNCTION)
        fun fieldKey(v: String, w: Float) = Key("key.$v", KeyAction.Text(v), w, GAP, KeyStyle.FUNCTION)
        val field = if (onLetters) config.field else FieldKind.TEXT
        val middle: MutableList<Key> = when (field) {
            FieldKind.TEXT -> {
                val mark = config.language.vowelMarkKey
                if (mark != null && onLetters) mutableListOf(Key("key.space", KeyAction.Space, 148f, GAP, KeyStyle.FUNCTION), Key("key.$mark", KeyAction.Text(mark), 42f, GAP))
                else mutableListOf(Key("key.space", KeyAction.Space, 196f, GAP, KeyStyle.FUNCTION))
            }
            FieldKind.EMAIL -> mutableListOf(Key("key.space", KeyAction.Space, 98f, GAP, KeyStyle.FUNCTION), fieldKey("@", 43f), fieldKey(".", 43f))
            FieldKind.URL -> mutableListOf(fieldKey(".", 61.3f), fieldKey("/", 61.3f), fieldKey(".com", 61.4f))
            FieldKind.SEARCH -> mutableListOf(Key("key.space", KeyAction.Space, 185f, GAP, KeyStyle.FUNCTION), fieldKey(".", 34f))
        }
        // The emoji key (with the globe) is on the letters; on the other layers space takes its place.
        val emoji = if (onLetters) listOf(Key("key.emoji", KeyAction.Emoji, 42f, GAP, KeyStyle.FUNCTION)) else emptyList()
        if (!onLetters) middle[0] = middle[0].copy(width = middle[0].width + 48f)
        // On the numbers layer, a key opens the number pad (it takes its room from space).
        val pad = if (target == Layer.LETTERS && field == FieldKind.TEXT) {
            middle[0] = middle[0].copy(width = middle[0].width - 48f)
            listOf(Key("key.layer.numpad", KeyAction.SwitchLayer(Layer.NUMBER_PAD), 42f, GAP, KeyStyle.FUNCTION, label = "123", subtitle = "pad"))
        } else emptyList()
        return KeyRow(EDGE, listOf(layerKey) + pad + emoji + middle + returnKey)
    }

    private fun numberPadRows(config: LayoutConfig): List<KeyRow> {
        val side = 46f
        val column = (DESIGN_WIDTH - 2 * EDGE - side - 4 * GAP) / 4
        fun k(v: String, w: Float = column, gap: Float = GAP, style: KeyStyle = KeyStyle.CHARACTER) = Key("key.pad.$v", KeyAction.Text(v), w, gap, style)
        return listOf(
            KeyRow(EDGE, listOf(k("+", side, style = KeyStyle.FUNCTION), k("1"), k("2"), k("3"), k("-", gap = 0f))),
            KeyRow(EDGE, listOf(k("/", side, style = KeyStyle.FUNCTION), k("4"), k("5"), k("6"), k("=", gap = 0f))),
            KeyRow(EDGE, listOf(k("*", side, style = KeyStyle.FUNCTION), k("7"), k("8"), k("9"), backspace.copy(width = column))),
            KeyRow(EDGE, listOf(
                Key("key.layer.abc", KeyAction.SwitchLayer(Layer.LETTERS), side, GAP, KeyStyle.FUNCTION, label = config.language.lettersLabel),
                Key("key.layer.sym", KeyAction.SwitchLayer(Layer.NUMBERS), 44f, GAP, KeyStyle.FUNCTION, label = "!?#"),
                k(",", column - 44f - GAP), k("0"), k("."),
                Key("key.return", KeyAction.Return, column, 0f, if (config.primaryReturn) KeyStyle.PRIMARY else KeyStyle.FUNCTION),
            )),
        )
    }

    private val PHONE_DIGITS = listOf("1" to null, "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ")
    private val PHONE_SYMBOLS = listOf("+" to null, "*" to null, "#" to null, "(" to null, ")" to null, "/" to null, "," to null, ";" to null, "-" to null)

    /** A phone pad with a fourth column (dash, space, delete, return), as on Android. */
    private fun phoneRows(keys: List<Pair<String, String?>>, toggle: Layer, toggleLabel: String): List<KeyRow> {
        val inset = 10.5f
        val w = (DESIGN_WIDTH - 2 * inset - 3 * GAP) / 4
        val extras = listOf(
            Key("key.phone.dash", KeyAction.Text("-"), w, 0f, KeyStyle.FUNCTION),
            Key("key.space", KeyAction.Space, w, 0f, KeyStyle.FUNCTION),
            Key("key.delete", KeyAction.Backspace, w, 0f, KeyStyle.FUNCTION),
        )
        val rows = keys.chunked(3).mapIndexed { r, row ->
            KeyRow(inset, row.map { (v, sub) -> Key("key.$v", KeyAction.Text(v), w, GAP, subtitle = sub) } + extras[r])
        }
        return rows + KeyRow(inset, listOf(
            Key("key.layer.$toggleLabel", KeyAction.SwitchLayer(toggle), w, GAP, KeyStyle.FUNCTION, label = toggleLabel),
            Key("key.0", KeyAction.Text("0"), w, GAP, subtitle = "+"),
            Key("key..", KeyAction.Text("."), w, GAP, KeyStyle.FUNCTION),
            Key("key.return", KeyAction.Return, w, 0f, KeyStyle.PRIMARY),
        ))
    }
}
