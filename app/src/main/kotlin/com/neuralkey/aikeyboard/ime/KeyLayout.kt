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

enum class KeyStyle { CHARACTER, FUNCTION, LAYER, PRIMARY }

/** The size of every part of the keyboard for one screen, in pixels. See [KeyboardMetrics]. */
class KeyboardSizes(
    val density: Float,
    val strip: Float,
    /** From the top of one row to the top of the next. */
    val row: Float,
    val rowGap: Float,
    val bottom: Float,
    /** Empty space left and right of the keys. */
    val side: Float,
    /** Small icons, hints and marks shrink less than the keys do. */
    val textScale: Float,
    /** Letters, labels, shift and delete. */
    val letterScale: Float,
    /** One design point of the panels (402 wide on a phone), in dp. */
    val panelScale: Float,
) {
    val keyGap = 5.33f * density
    val keys = 4 * row + bottom
    val total = strip + keys
}

/**
 * Gboard's own sizes, measured on a 320, 360, 411 and 800 dp wide screen and in landscape. It keeps
 * its gaps fixed and lets the row height follow the screen, so nothing grows out of proportion.
 */
object KeyboardMetrics {
    private const val MAX_PORTRAIT = 0.5f
    private const val MAX_LANDSCAPE = 0.56f

    private fun along(x: Float, vararg points: Pair<Float, Float>): Float {
        if (x <= points.first().first) return points.first().second
        for (i in 1 until points.size) {
            val (x1, y1) = points[i]
            val (x0, y0) = points[i - 1]
            if (x <= x1) return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
        }
        return points.last().second
    }

    fun sizes(widthPx: Int, heightPx: Int, density: Float): KeyboardSizes {
        val w = widthPx / density
        val h = heightPx / density
        val landscape = w > h
        val tablet = minOf(w, h) >= 600
        val phoneLandscape = landscape && !tablet
        var row = if (phoneLandscape) 43.2f else along(minOf(w, h), 320f to 48f, 360f to 50.5f, 411f to 58.86f, 600f to 58.86f, 800f to 67.5f)
        var gap = if (phoneLandscape) 7.7f else along(minOf(w, h), 360f to 10f, 411f to 11.8f, 800f to 11f)
        var strip = if (phoneLandscape) 43f else along(minOf(w, h), 320f to 41.5f, 360f to 46.5f, 411f to 46.1f, 600f to 46.1f, 800f to 60f)
        val bottom = if (phoneLandscape) 2f else along(minOf(w, h), 360f to 2.5f, 411f to 6.9f)
        // Very short screens: everything shrinks together.
        val limit = h * if (landscape) MAX_LANDSCAPE else MAX_PORTRAIT
        val total = strip + 4 * row + bottom
        if (total > limit) { val f = limit / total; row *= f; gap *= f; strip *= f }
        val keyShare = ((row - gap) / 47.06f).toDouble()
        val text = Math.pow(keyShare, 0.41).toFloat()
        val letters = if (!landscape && keyShare < 1) Math.pow(keyShare, 1.1).toFloat() else text
        val side = if (tablet) 15f else if (landscape) 0f else 1.9f
        return KeyboardSizes(density, strip * density, row * density, gap * density, bottom * density, side * density, text, letters,
            minOf(w / 402f, (strip + 4 * row + bottom) / 274f, 1.25f))
    }

    fun sizes(metrics: android.util.DisplayMetrics) = sizes(metrics.widthPixels, metrics.heightPixels, metrics.density)
}

/** One key; [width] is in columns, of which the keyboard has [KeyLayout.COLUMNS]. [hint] is the small character in the corner. */
data class Key(
    val id: String,
    val action: KeyAction,
    val width: Float,
    val style: KeyStyle = KeyStyle.CHARACTER,
    val label: String? = null,
    val hint: String? = null,
    val subtitle: String? = null,
)

/** A row of keys that starts [inset] columns from the left. */
data class KeyRow(val inset: Float, val keys: List<Key>)

data class LayoutConfig(
    val language: KeyboardLanguage,
    val field: FieldKind,
    val returnKind: ReturnKind,
    val showsGlobeBadge: Boolean,
)

/**
 * The keys of every layer, laid out like Gboard. The emoji key carries the globe: tap for emoji,
 * hold for keyboard languages.
 */
object KeyLayout {
    const val COLUMNS = 10f
    private const val SIDE = 1.5f

    /** What holding a key offers, in Gboard's order: the first is nearest the finger. */
    val alternates: Map<String, List<String>> = mapOf(
        "a" to listOf("á", "à", "â", "ä", "æ", "ã", "å", "ā"),
        "c" to listOf("ç", "ć", "č"),
        "e" to listOf("é", "è", "ê", "ë", "ē"),
        "i" to listOf("í", "î", "ï", "ī", "ì", "į"),
        "l" to listOf("ł"),
        "n" to listOf("ñ", "ń"),
        "o" to listOf("ó", "ô", "ö", "ò", "œ", "ø", "ō", "õ"),
        "s" to listOf("ß", "ś", "š"),
        "u" to listOf("ú", "û", "ü", "ù", "ū"),
        "y" to listOf("ÿ"),
        "z" to listOf("ž", "ź", "ż"),
        "0" to listOf("°", "∅"),
        "1" to listOf("½", "⅓", "¼"),
        "2" to listOf("²", "⅔"),
        "3" to listOf("³", "¾"),
        "-" to listOf("–", "—", "·", "_"),
        "+" to listOf("±"),
        "=" to listOf("≠", "≈", "∞"),
        "*" to listOf("★", "†", "‡"),
        "%" to listOf("‰", "℅"),
        "€" to listOf("$", "£", "¥", "₩", "₽", "¢"),
        "$" to listOf("€", "£", "¥", "₹", "₩", "₽", "¢"),
        "£" to listOf("$", "€", "¥", "₩", "₽", "¢"),
        "₹" to listOf("$", "€", "£", "¥"),
        "&" to listOf("§"),
        "." to listOf("…", ",", "?", "!", "#", "@", ":", ";", "-", "'", "\"", "/", "(", ")", "&", "%"),
        "?" to listOf("¿", "‽"),
        "!" to listOf("¡"),
        "'" to listOf("‘", "’", "`", "‚", "‹", "›"),
        "\"" to listOf("“", "”", "„", "«", "»"),
        "(" to listOf("<", "{", "["),
        ")" to listOf(">", "}", "]"),
        "،" to listOf(",", "؛", "٪", "٭"),
        "۔" to listOf(".", "،", "؟", "!", "؛", "\u0600", "\u0614", "٭"),
        "।" to listOf("॥", ".", "?", "!", "ॐ", "ः", "ऽ", "॰"),
        "\u064B" to listOf("\u064B", "\u064C", "\u064D", "\u064E", "\u064F", "\u0650", "\u0651", "\u0652"),
        "\u064F" to listOf("\u064F", "\u064E", "\u0650", "\u0651", "\u0657", "\u0670", "\u0652", "\u064B"),
    )

    fun alternatesFor(value: String, shifted: Boolean): List<String> {
        val list = alternates[value.lowercase()] ?: return emptyList()
        return if (shifted) list.map { if (it == "ß") "ẞ" else it.uppercase() } else list
    }

    /** Everything holding [key] offers: its corner digit first, then the accents. */
    fun heldChoices(key: Key, shifted: Boolean): List<String> {
        val value = (key.action as? KeyAction.Text)?.value ?: return emptyList()
        return listOfNotNull(key.hint) + alternatesFor(value, shifted)
    }

    fun rows(layer: Layer, config: LayoutConfig): List<KeyRow> = when (layer) {
        Layer.LETTERS -> letterRows(config.language) + bottomRow(Layer.LETTERS, config)
        Layer.NUMBERS -> numberRows(config.language) + bottomRow(Layer.NUMBERS, config)
        Layer.SYMBOLS -> symbolRows(config.language) + bottomRow(Layer.SYMBOLS, config)
        Layer.NUMBER_PAD -> numberPadRows(config)
        Layer.PHONE -> phoneRows(PHONE_DIGITS, Layer.PHONE_SYMBOLS, "*#(")
        Layer.PHONE_SYMBOLS -> phoneRows(PHONE_SYMBOLS, Layer.PHONE, "123")
    }

    /** The signs stacked in one tall key at the left of the number pad. */
    fun sideColumn(layer: Layer): List<Key> =
        if (layer == Layer.NUMBER_PAD) listOf("+", "-", "*", "/").map { Key("key.pad.$it", KeyAction.Text(it), SIDE, KeyStyle.FUNCTION) } else emptyList()

    private fun chars(values: List<String>, width: Float): List<Key> = values.map { Key("key.$it", KeyAction.Text(it), width) }

    private fun backspace(width: Float = SIDE) = Key("key.delete", KeyAction.Backspace, width, KeyStyle.FUNCTION)

    private fun enter() =
        Key("key.return", KeyAction.Return, SIDE, KeyStyle.PRIMARY)

    private fun layerKey(target: Layer, label: String, style: KeyStyle, width: Float = SIDE) =
        Key("key.layer.$label", KeyAction.SwitchLayer(target), width, style, label = label)

    private fun letterRows(language: KeyboardLanguage): List<KeyRow> {
        val (top, middle, bottom) = language.letterRows
        val width = COLUMNS / maxOf(top.size, middle.size)
        val first = top.mapIndexed { i, v -> Key("key.$v", KeyAction.Text(v), width, hint = language.digits.getOrNull(i)) }
        val room = COLUMNS - bottom.size * width
        val last = if (language.hasShiftKey) listOf(Key("key.shift", KeyAction.Shift, room / 2, KeyStyle.FUNCTION)) + chars(bottom, width) + backspace(room / 2)
        else chars(bottom, width) + backspace(room)
        return listOf(
            KeyRow((COLUMNS - top.size * width) / 2, first),
            KeyRow((COLUMNS - middle.size * width) / 2, chars(middle, width)),
            KeyRow(0f, last),
        )
    }

    private val regionCurrency: String
        get() = runCatching { Currency.getInstance(Locale.getDefault()).symbol }.getOrNull()?.takeIf { it.length == 1 } ?: "$"

    private fun numberRows(language: KeyboardLanguage): List<KeyRow> {
        val marks = when (language) {
            KeyboardLanguage.ARABIC, KeyboardLanguage.URDU -> listOf("*", "\"", "'", ":", "؛", "!", "؟")
            else -> listOf("*", "\"", "'", ":", ";", "!", "?")
        }
        return listOf(
            KeyRow(0f, chars(language.digits, 1f)),
            KeyRow(0f, chars(listOf("@", "#", regionCurrency, "_", "&", "-", "+", "(", ")", "/"), 1f)),
            KeyRow(0f, listOf(layerKey(Layer.SYMBOLS, "=\\<", KeyStyle.FUNCTION)) + chars(marks, 1f) + backspace()),
        )
    }

    private fun symbolRows(language: KeyboardLanguage): List<KeyRow> {
        // The currency on the numbers layer leaves its place here to the dollar.
        val money = listOf("£", "¢", "€", "¥").map { if (it == regionCurrency) "$" else it }
        val percent = if (language == KeyboardLanguage.ARABIC || language == KeyboardLanguage.URDU) "٪" else "%"
        return listOf(
            KeyRow(0f, chars(listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"), 1f)),
            KeyRow(0f, chars(money + listOf("^", "°", "=", "{", "}", "\\"), 1f)),
            KeyRow(0f, listOf(layerKey(Layer.NUMBERS, language.numbersLabel, KeyStyle.FUNCTION)) +
                chars(listOf(percent, "©", "®", "™", "✓", "[", "]"), 1f) + backspace()),
        )
    }

    private fun bottomRow(layer: Layer, config: LayoutConfig): KeyRow {
        val language = config.language
        fun mark(v: String) = Key("key.$v", KeyAction.Text(v), 1f, KeyStyle.FUNCTION)
        val letters = layer == Layer.LETTERS
        val switch = if (letters) layerKey(Layer.NUMBERS, language.numbersLabel, KeyStyle.LAYER) else layerKey(Layer.LETTERS, language.lettersLabel, KeyStyle.LAYER)
        val (left, right) = when {
            layer == Layer.SYMBOLS -> "<" to ">"
            letters && config.field == FieldKind.EMAIL -> "@" to "."
            letters && config.field == FieldKind.URL -> "/" to "."
            language == KeyboardLanguage.URDU -> "،" to "۔"
            language == KeyboardLanguage.ARABIC -> "،" to "."
            language == KeyboardLanguage.HINDI -> "," to "।"
            else -> "," to "."
        }
        // Letters have the emoji key (with the globe); the other layers have the number pad in its place.
        val second = if (letters) Key("key.emoji", KeyAction.Emoji, 1f)
        else Key("key.layer.numpad", KeyAction.SwitchLayer(Layer.NUMBER_PAD), 1f, label = "1 2\n3 4", subtitle = "pad")
        val extra = when {
            letters && config.field == FieldKind.URL -> Key("key..com", KeyAction.Text(".com"), 1f)
            letters && language.vowelMarkKey != null -> language.vowelMarkKey!!.let { Key("key.$it", KeyAction.Text(it), 1f) }
            else -> null
        }
        val space = Key("key.space", KeyAction.Space, if (extra == null) 4f else 3f)
        return KeyRow(0f, listOfNotNull(switch, mark(left), second, space, extra, mark(right), enter()))
    }

    private fun numberPadRows(config: LayoutConfig): List<KeyRow> {
        val wide = 7f / 3
        fun k(v: String, w: Float = wide, style: KeyStyle = KeyStyle.CHARACTER) = Key("key.pad.$v", KeyAction.Text(v), w, style)
        return listOf(
            KeyRow(SIDE, listOf(k("1"), k("2"), k("3"), k("%", SIDE, KeyStyle.FUNCTION))),
            KeyRow(SIDE, listOf(k("4"), k("5"), k("6"), Key("key.space", KeyAction.Space, SIDE, KeyStyle.FUNCTION))),
            KeyRow(SIDE, listOf(k("7"), k("8"), k("9"), backspace())),
            KeyRow(0f, listOf(
                layerKey(Layer.LETTERS, config.language.lettersLabel, KeyStyle.LAYER), k(",", 1f, KeyStyle.FUNCTION),
                Key("key.layer.sym", KeyAction.SwitchLayer(Layer.NUMBERS), 4f / 3, label = "!?#"), k("0"), k("=", 4f / 3), k(".", 1f, KeyStyle.FUNCTION), enter(),
            )),
        )
    }

    private val PHONE_DIGITS = listOf("1" to null, "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ")
    private val PHONE_SYMBOLS = listOf("+" to null, "*" to null, "#" to null, "(" to null, ")" to null, "/" to null, "," to null, ";" to null, "-" to null)

    /** Three columns of digits, and a narrower one for dash, space, delete and enter. */
    private fun phoneRows(keys: List<Pair<String, String?>>, toggle: Layer, toggleLabel: String): List<KeyRow> {
        val side = 1.75f
        val w = (COLUMNS - side) / 3
        val extras = listOf(
            Key("key.phone.dash", KeyAction.Text("-"), side, KeyStyle.FUNCTION),
            Key("key.space", KeyAction.Space, side, KeyStyle.FUNCTION),
            backspace(side),
        )
        val rows = keys.chunked(3).mapIndexed { r, row -> KeyRow(0f, row.map { (v, sub) -> Key("key.$v", KeyAction.Text(v), w, subtitle = sub) } + extras[r]) }
        return rows + KeyRow(0f, listOf(
            Key("key.layer.$toggleLabel", KeyAction.SwitchLayer(toggle), w, KeyStyle.FUNCTION, label = toggleLabel),
            Key("key.0", KeyAction.Text("0"), w, subtitle = "+"),
            Key("key..", KeyAction.Text("."), w, KeyStyle.FUNCTION),
            Key("key.return", KeyAction.Return, side, KeyStyle.PRIMARY),
        ))
    }
}
