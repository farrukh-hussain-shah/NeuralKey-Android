package com.neuralkey.aikeyboard.data

import android.content.Context
import android.content.SharedPreferences
import com.neuralkey.core.ai.AiTone
import com.neuralkey.core.ai.RewriteLanguage
import com.neuralkey.core.keyboard.KeyboardLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The keyboard's look: follow the phone, or always dark / light (Settings › Keyboard Appearance). */
enum class KeyboardAppearance(val id: String, val title: String) {
    SYSTEM("system", "System"), DARK("dark", "Dark"), LIGHT("light", "Light");
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SYSTEM }
}

/**
 * Everything the app and the keyboard keep between launches. The keyboard service runs in the
 * app's process, so both read the same values; [changes] ticks on every write for live UI.
 */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("neuralkey", Context.MODE_PRIVATE)
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()
    private fun touch() { _changes.value++ }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) { sp.edit().apply(block).apply(); touch() }

    // Onboarding
    var languageChosen: Boolean
        get() = sp.getBoolean("languageChosen", false)
        set(v) = edit { putBoolean("languageChosen", v) }
    var onboardingDone: Boolean
        get() = sp.getBoolean("onboardingDone", false)
        set(v) = edit { putBoolean("onboardingDone", v) }
    var appLanguage: String
        get() = sp.getString("appLanguage", "en") ?: "en"
        set(v) = edit { putString("appLanguage", v) }

    // Settings
    var haptics: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) = edit { putBoolean("haptics", v) }
    var keySound: Boolean
        get() = sp.getBoolean("keySound", false)
        set(v) = edit { putBoolean("keySound", v) }
    var autocorrect: Boolean
        get() = sp.getBoolean("autocorrect", true)
        set(v) = edit { putBoolean("autocorrect", v) }
    var appearance: KeyboardAppearance
        get() = KeyboardAppearance.of(sp.getString("appearance", null))
        set(v) = edit { putString("appearance", v.id) }

    var selectedTones: Set<AiTone>
        get() = sp.getStringSet("selectedTones", null)?.mapNotNull { AiTone.byId(it) }?.toSet()
            ?.takeIf { it.isNotEmpty() } ?: AiTone.DEFAULT_SELECTION
        set(v) = edit { putStringSet("selectedTones", v.map { it.id }.toSet()) }

    /** How often each tone was used, which orders the chips (seeded so defaults come first). */
    var toneUsage: Map<String, Int>
        get() = readIntMap("toneUsage") ?: AiTone.initialUsage()
        set(v) = edit { putString("toneUsage", buildJsonObject { v.forEach { (k, n) -> put(k, n) } }.toString()) }

    fun recordToneUse(id: String) { toneUsage = toneUsage + (id to (toneUsage[id] ?: 0) + 1) }

    var improveLanguage: RewriteLanguage
        get() = RewriteLanguage.withId(sp.getString("improveLanguage", RewriteLanguage.DETECT.id))
        set(v) = edit { putString("improveLanguage", v.id) }
    var translateLanguage: RewriteLanguage
        get() = RewriteLanguage.withId(sp.getString("translateLanguage", RewriteLanguage.ENGLISH_US.id))
        set(v) = edit { putString("translateLanguage", v.id) }

    // Keyboard languages: English is always on; the order is the globe's order.
    var keyboardLanguages: List<KeyboardLanguage>
        get() {
            val saved = sp.getString("keyboardLanguages", null)?.split(',')?.mapNotNull { KeyboardLanguage.fromCode(it) }
            return (listOf(KeyboardLanguage.ENGLISH) + (saved ?: emptyList())).distinct()
        }
        set(v) = edit { putString("keyboardLanguages", (listOf(KeyboardLanguage.ENGLISH) + v).distinct().joinToString(",") { it.code }) }
    val keyboardLanguagesChosen: Boolean get() = sp.contains("keyboardLanguages")

    var currentKeyboardLanguage: KeyboardLanguage
        get() = KeyboardLanguage.fromCode(sp.getString("currentKeyboardLanguage", null))
            ?.takeIf { it in keyboardLanguages } ?: keyboardLanguages.first()
        set(v) = edit { putString("currentKeyboardLanguage", v.code) }

    // Rewrites balance
    var balance: Int
        get() = sp.getInt("balance", -1)
        set(v) = edit { putInt("balance", v.coerceAtLeast(0)) }
    var isPremium: Boolean
        get() = sp.getBoolean("isPremium", false)
        set(v) = edit { putBoolean("isPremium", v) }
    /** Ads watched so far towards the free week of Premium, and when such a week ends. */
    var premiumAds: Int
        get() = sp.getInt("premiumAds", 0)
        set(v) = edit { putInt("premiumAds", v) }
    var adPremiumUntil: Long
        get() = sp.getLong("adPremiumUntil", 0)
        set(v) = edit { putLong("adPremiumUntil", v) }
    /** Premium from a subscription or from watched ads. */
    val hasPremium: Boolean get() = isPremium || adPremiumUntil > System.currentTimeMillis()

    // Keyboard data
    var clipboardJson: String?
        get() = sp.getString("clipboard", null)
        set(v) = edit { putString("clipboard", v) }
    /** Newest first, at most 32 (the emoji panel's Recently Used). */
    var recentEmojis: List<String>
        get() = sp.getString("recentEmojis", null)?.split('\u001F')?.filter { it.isNotEmpty() }.orEmpty()
        set(v) = edit { putString("recentEmojis", v.take(32).joinToString("\u001F")) }
    fun addRecentEmoji(e: String) { recentEmojis = listOf(e) + recentEmojis.filter { it != e } }
    fun userDictionaryJson(language: String): String? = sp.getString("dict_$language", null)
    fun setUserDictionaryJson(language: String, json: String) { sp.edit().putString("dict_$language", json).apply() }

    var installedPacks: Map<String, String>
        get() = readStringMap("installedPacks")
        set(v) = edit { putString("installedPacks", buildJsonObject { v.forEach { (k, s) -> put(k, s) } }.toString()) }
    var savedPredictionVersions: Map<String, Int>
        get() = readIntMap("predictionVersions") ?: emptyMap()
        set(v) = edit { putString("predictionVersions", buildJsonObject { v.forEach { (k, n) -> put(k, n) } }.toString()) }

    var remoteConfigCache: Map<String, String>
        get() = readStringMap("remoteConfigCache")
        set(v) = edit { putString("remoteConfigCache", buildJsonObject { v.forEach { (k, s) -> put(k, s) } }.toString()) }

    var notificationAsked: Boolean
        get() = sp.getBoolean("notificationAsked", false)
        set(v) = edit { putBoolean("notificationAsked", v) }
    var lastInterstitialAt: Long
        get() = sp.getLong("lastInterstitialAt", 0)
        set(v) { sp.edit().putLong("lastInterstitialAt", v).apply() }

    private fun readObject(key: String): JsonObject? =
        sp.getString(key, null)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
    private fun readIntMap(key: String): Map<String, Int>? =
        readObject(key)?.mapNotNull { (k, v) -> runCatching { k to v.jsonPrimitive.int }.getOrNull() }?.toMap()
    private fun readStringMap(key: String): Map<String, String> =
        readObject(key)?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
}
