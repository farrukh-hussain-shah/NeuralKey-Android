package com.neuralkey.core.rules

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Every Remote Config key the Android app reads (top-level parameters of the Android Firebase
 * project, never remote_config_ios), each with a default. A missing or empty value uses the default.
 */
class RemoteSettings(private val values: Map<String, String> = emptyMap()) {
    enum class Key(val key: String, val default: String) {
        ADS_ENABLED("ads_enabled", "true"),
        AD_INTERVAL_TIME("ad_interval_time", "60"),
        BANNER_AD_ID("banner_ad_id", "ca-app-pub-3940256099942544/6300978111"),
        INTERSTITIAL_AD_ID("interstitial_ad_id", ""),
        REWARDED_AD_ID("rewarded_ad_id", ""),
        NATIVE_AD_ID("native_ad_id", ""),
        NATIVE_AD_OLD("native_ad", ""),
        AI_API_KEY("ai_api_key", ""),
        AI_MODEL_NAME("ai_model_name", "gemini-3.1-flash-lite"),
        AI_FALLBACK_MODELS("ai_fallback_models", "gemini-2.5-flash-lite,gemini-2.5-flash"),
        INITIAL_FREE_WORDS("initial_free_words", "200"),
        REWARDED_AD_WORDS("rewarded_ad_words", "100"),
        MINIMUM_REWRITE("minimum_rewrite", "20"),
        IS_FREE_MODE("is_free_mode", "false"),
        LATEST_VERSION_CODE("latest_version_code", "1"),
        LATEST_VERSION_NAME("latest_version_name", "1.0.0"),
        IS_UPDATE_AVAILABLE("is_update_available", "false"),
        IS_FORCE_UPDATE("is_force_update", "false"),
        PLAY_STORE_URL("playStoreUrl", "https://play.google.com/store/apps/details?id=com.neuralkey.aikeyboard"),
        PRIVACY_POLICY_URL("privacy_policy_url", "https://sites.google.com/view/neuralkey-ai-privacy-policy/home"),
        TERMS_URL("terms_url", "https://sites.google.com/view/neuralkey-ai-privacy-policy/home"),
        SUPPORT_EMAIL("support_email", "neuralkeyboard1@gmail.com"),
        PREDICTION_DATA_VERSION("prediction_data_version", "25"),
        PREDICTION_VERSIONS("prediction_versions", "{}"),
        DB_COLLECTION("db_collection", "training_data_set_sept"),
    }

    private fun string(key: Key): String = values[key.key]?.trim()?.takeIf { it.isNotEmpty() } ?: key.default
    private fun int(key: Key): Int = string(key).toDoubleOrNull()?.toInt() ?: key.default.toIntOrNull() ?: 0
    private fun bool(key: Key): Boolean = when (string(key).lowercase()) {
        "true", "1", "yes", "on" -> true
        "false", "0", "no", "off" -> false
        else -> key.default == "true"
    }

    val adsEnabled get() = bool(Key.ADS_ENABLED)
    val adIntervalSeconds get() = int(Key.AD_INTERVAL_TIME).coerceAtLeast(0)
    val interstitialAdId get() = string(Key.INTERSTITIAL_AD_ID)
    val rewardedAdId get() = string(Key.REWARDED_AD_ID)
    /** native_ad_id first, then the old app's native_ad. */
    val nativeAdId get() = values[Key.NATIVE_AD_ID.key]?.trim()?.takeIf { it.isNotEmpty() } ?: string(Key.NATIVE_AD_OLD)

    val aiApiKey: String?
        get() = string(Key.AI_API_KEY).trim().trim('"', '\'').trim().takeIf { it.isNotEmpty() }
    val aiModelName get() = string(Key.AI_MODEL_NAME)
    val aiModels: List<String>
        get() = (listOf(aiModelName) + string(Key.AI_FALLBACK_MODELS).split(',').map { it.trim() })
            .filter { it.isNotEmpty() }.distinct()

    val initialFreeWords get() = int(Key.INITIAL_FREE_WORDS).coerceAtLeast(0)
    val rewardedAdWords get() = int(Key.REWARDED_AD_WORDS).coerceAtLeast(0)
    val minimumRewrite get() = int(Key.MINIMUM_REWRITE)
    val isFreeMode get() = bool(Key.IS_FREE_MODE)

    val latestVersionCode get() = int(Key.LATEST_VERSION_CODE)
    val latestVersionName get() = string(Key.LATEST_VERSION_NAME)
    val isUpdateAvailable get() = bool(Key.IS_UPDATE_AVAILABLE)
    val isForceUpdate get() = bool(Key.IS_FORCE_UPDATE)

    val playStoreUrl get() = string(Key.PLAY_STORE_URL)
    val privacyPolicyUrl get() = string(Key.PRIVACY_POLICY_URL)
    val termsUrl get() = string(Key.TERMS_URL)
    val supportEmail get() = string(Key.SUPPORT_EMAIL)
    val dbCollection get() = string(Key.DB_COLLECTION)

    /** {"en": 2}: raising a language's number forces its pack to download again. */
    val predictionVersions: Map<String, Int>
        get() = runCatching {
            Json.parseToJsonElement(string(Key.PREDICTION_VERSIONS)).jsonObject.mapNotNull { (k, v) ->
                val n = (v as? JsonPrimitive)?.let { it.intOrNull ?: it.content.trim().toIntOrNull() }
                n?.let { k.lowercase() to it }
            }.toMap()
        }.getOrDefault(emptyMap())

    /** Whether the update dialog should show for this build, and whether it blocks the app. */
    fun update(build: Int): Pair<Boolean, Boolean> {
        val newer = latestVersionCode > build
        return (newer && (isUpdateAvailable || isForceUpdate)) to (newer && isForceUpdate)
    }

    companion object {
        val DEFAULTS: Map<String, String> = Key.entries.associate { it.key to it.default }
        val KEYS: List<String> = Key.entries.map { it.key }
    }
}
