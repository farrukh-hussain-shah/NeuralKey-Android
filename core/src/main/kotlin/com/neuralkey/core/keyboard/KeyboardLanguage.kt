package com.neuralkey.core.keyboard

/**
 * Every language the keyboard types in: letters, shift layer, digits, name and language pack.
 * The characters are the iOS app's (KeyboardLanguage.swift); key sizes are Gboard-like.
 */
enum class KeyboardLanguage(val code: String, val nativeName: String, val englishName: String, val flag: String) {
    ENGLISH("en", "English", "English", "🇺🇸"),
    GERMAN("de", "Deutsch", "German", "🇩🇪"),
    FRENCH("fr", "Français", "French", "🇫🇷"),
    SPANISH("es", "Español", "Spanish", "🇪🇸"),
    PORTUGUESE("pt", "Português", "Portuguese", "🇵🇹"),
    URDU("ur", "اردو", "Urdu", "🇵🇰"),
    RUSSIAN("ru", "Русский", "Russian", "🇷🇺"),
    ARABIC("ar", "العربية", "Arabic", "🇸🇦"),
    HINDI("hi", "हिन्दी", "Hindi", "🇮🇳");

    val letterRows: List<List<String>>
        get() = when (this) {
            ENGLISH, PORTUGUESE -> listOf(
                "q w e r t y u i o p".split(" "), "a s d f g h j k l".split(" "), "z x c v b n m".split(" "),
            )
            SPANISH -> listOf(
                "q w e r t y u i o p".split(" "), "a s d f g h j k l ñ".split(" "), "z x c v b n m".split(" "),
            )
            GERMAN -> listOf(
                "q w e r t z u i o p ü".split(" "), "a s d f g h j k l ö ä".split(" "), "y x c v b n m".split(" "),
            )
            FRENCH -> listOf(
                "a z e r t y u i o p".split(" "), "q s d f g h j k l m".split(" "), "w x c v b n '".split(" "),
            )
            URDU -> listOf(
                "ق و ع ر ت ے ی ئ ہ پ".split(" "), "ا س د ف گ ھ ج ک ل".split(" "), "ز ش چ ط ب ن م".split(" "),
            )
            RUSSIAN -> listOf(
                "й ц у к е н г ш щ з х".split(" "), "ф ы в а п р о л д ж э".split(" "), "я ч с м и т ь б ю".split(" "),
            )
            ARABIC -> listOf(
                "ض ص ث ق ف غ ع ه خ ح ج".split(" "), "ش س ي ب ل ا ت ن م ك ة".split(" "), "ء ظ ط ذ د ز ر و ى".split(" "),
            )
            HINDI -> listOf(
                listOf("ौ", "ै", "ा", "ी", "ू", "ब", "ह", "ग", "द", "ज", "ड"),
                listOf("ो", "े", "्", "ि", "ु", "प", "र", "क", "त", "च", "ट"),
                listOf("ं", "ॉ", "म", "न", "व", "ल", "स", "य"),
            )
        }

    val hasShiftKey: Boolean get() = this != ARABIC
    val isRightToLeft: Boolean get() = this == ARABIC || this == URDU
    /** Scripts without capitals get no automatic shift. */
    val capitalizesSentences: Boolean get() = this != URDU && this != ARABIC && this != HINDI
    val letterFontScale: Float get() = when (this) { ARABIC, URDU -> 0.925f; HINDI -> 0.77f; else -> 1f }

    /** The language pack's locale (null: no pack yet, so no suggestions or autocorrect). */
    val packLocale: String?
        get() = when (this) {
            ENGLISH -> "en-GB"; SPANISH -> "es"; FRENCH -> "fr"; PORTUGUESE -> "pt"; HINDI -> "hi-IN"
            URDU -> "ur-PK"; ARABIC -> "ar"; RUSSIAN -> "ru"; GERMAN -> null
        }
    val predictsWords: Boolean get() = packLocale != null

    val numbersLabel: String get() = when (this) { ARABIC -> "١٢٣"; URDU -> "۱۲۳"; HINDI -> "१२३"; else -> "?123" }
    val lettersLabel: String get() = when (this) { RUSSIAN -> "АБВ"; ARABIC, URDU -> "ابج"; HINDI -> "क"; else -> "ABC" }
    /** The vowel-mark key next to space (Arabic ً, Urdu ُ). */
    val vowelMarkKey: String? get() = when (this) { ARABIC -> "\u064B"; URDU -> "\u064F"; else -> null }

    fun shifted(value: String): String {
        return when (this) {
            URDU -> URDU_SHIFTED[value] ?: value
            HINDI -> HINDI_SHIFTED[value] ?: value
            ARABIC -> value
            else -> value.uppercase()
        }
    }

    val digits: List<String>
        get() = when (this) {
            ARABIC -> "١ ٢ ٣ ٤ ٥ ٦ ٧ ٨ ٩ ٠".split(" ")
            URDU -> "۱ ۲ ۳ ۴ ۵ ۶ ۷ ۸ ۹ ۰".split(" ")
            HINDI -> "१ २ ३ ४ ५ ६ ७ ८ ९ ०".split(" ")
            else -> "1 2 3 4 5 6 7 8 9 0".split(" ")
        }

    companion object {
        fun fromCode(code: String?): KeyboardLanguage? {
            val c = code?.split('-', '_')?.firstOrNull()?.lowercase() ?: return null
            return entries.firstOrNull { it.code == c }
        }

        private val URDU_SHIFTED: Map<String, String> = run {
            val base = URDU.letterRows.flatten()
            val shifted = listOf(
                "ق", "ؤ", "ع", "ڑ", "ٹ", "ۓ", "ی", "ء", "ۂ", "پ",
                "آ", "ص", "ڈ", "ف", "غ", "ح", "ض", "خ", "ل",
                "ذ", "ژ", "ث", "ظ", "ب", "ں", "م",
            )
            base.zip(shifted).toMap()
        }

        private val HINDI_SHIFTED: Map<String, String> = run {
            val base = HINDI.letterRows.flatten()
            val shifted = listOf(
                "औ", "ऐ", "आ", "ई", "ऊ", "भ", "ऋ", "घ", "ध", "झ", "ढ",
                "ओ", "ए", "अ", "इ", "उ", "फ", "ृ", "ख", "थ", "छ", "ठ",
                "ँ", "ऑ", "ज्ञ", "ण", "क्ष", "़", "श", "ष",
            )
            base.zip(shifted).toMap()
        }
    }
}
