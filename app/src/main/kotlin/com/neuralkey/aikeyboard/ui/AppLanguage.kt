package com.neuralkey.aikeyboard.ui

import com.neuralkey.aikeyboard.R
import com.neuralkey.core.keyboard.KeyboardLanguage
import java.util.Locale

/** The app's languages (Choose the Language), in the iOS order, with their flags. */
enum class AppLanguage(val code: String, val title: String, val flag: Int, val regions: Set<String>) {
    ENGLISH("en", "English", R.drawable.flag_english, emptySet()),
    GERMAN("de", "German", R.drawable.flag_german, setOf("DE", "AT", "LI")),
    FRENCH("fr", "French", R.drawable.flag_french, setOf("FR", "BE", "MC", "LU", "SN", "CI", "CM", "ML", "BF", "NE", "TG", "BJ", "GA", "CG", "CD", "MG", "HT")),
    SPANISH("es", "Spanish", R.drawable.flag_spanish, setOf("ES", "MX", "AR", "CO", "CL", "PE", "VE", "EC", "GT", "CU", "BO", "DO", "HN", "PY", "SV", "NI", "CR", "PA", "UY", "PR", "GQ")),
    PORTUGUESE("pt", "Portuguese", R.drawable.flag_portuguese, setOf("BR", "PT", "AO", "MZ", "CV", "GW", "ST", "TL")),
    ARABIC("ar", "Arabic", R.drawable.flag_arabic, setOf("SA", "AE", "EG", "IQ", "JO", "KW", "LB", "LY", "MA", "DZ", "TN", "OM", "QA", "BH", "YE", "SY", "SD", "PS", "MR")),
    RUSSIAN("ru", "Russian", R.drawable.flag_russian, setOf("RU", "BY", "KZ", "KG")),
    CHINESE("zh", "Chinese", R.drawable.flag_chinese, setOf("CN", "TW", "HK", "MO", "SG")),
    HINDI("hi", "Hindi", R.drawable.flag_hindi, setOf("IN")),
    URDU("ur", "Urdu", R.drawable.flag_urdu, setOf("PK"));

    val keyboard: KeyboardLanguage? get() = KeyboardLanguage.fromCode(code)

    companion object {
        fun of(code: String?): AppLanguage = entries.firstOrNull { it.code == code } ?: ENGLISH
        fun forRegion(region: String?): AppLanguage? = region?.uppercase()?.let { r -> entries.firstOrNull { r in it.regions } }
        val deviceRegion: String? get() = Locale.getDefault().country.takeIf { it.isNotEmpty() }
        val devicePreferred: AppLanguage? get() = entries.firstOrNull { it.code == Locale.getDefault().language }

        /** The chosen language, English and the phone's region language first, then the rest. */
        fun ordered(selected: AppLanguage): List<AppLanguage> {
            val first = listOfNotNull(selected, ENGLISH, forRegion(deviceRegion)).distinct()
            return first + entries.filter { it !in first }
        }

        fun flagFor(keyboard: KeyboardLanguage): Int = entries.firstOrNull { it.keyboard == keyboard }?.flag ?: R.drawable.flag_english
    }
}
