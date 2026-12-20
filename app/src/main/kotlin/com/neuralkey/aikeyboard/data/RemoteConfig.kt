package com.neuralkey.aikeyboard.data

import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import com.neuralkey.aikeyboard.BuildConfig
import com.neuralkey.core.rules.RemoteSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Remote Config (top-level Android parameters, never remote_config_ios). The last values are
 * cached so the keyboard has them at once, even offline; defaults cover a missing Firebase.
 */
class RemoteConfigRepo(private val context: android.content.Context, private val prefs: Prefs) {
    private val _settings = MutableStateFlow(RemoteSettings(prefs.remoteConfigCache))
    val settings: StateFlow<RemoteSettings> = _settings.asStateFlow()
    val current: RemoteSettings get() = _settings.value

    private val config: FirebaseRemoteConfig? by lazy {
        if (!BuildConfig.HAS_FIREBASE) return@lazy null
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) null
            else FirebaseRemoteConfig.getInstance().apply {
                setConfigSettingsAsync(remoteConfigSettings { minimumFetchIntervalInSeconds = if (BuildConfig.DEBUG) 60 else 3600 })
                setDefaultsAsync(RemoteSettings.DEFAULTS)
            }
        }.getOrNull()
    }

    /** Fetches and activates; returns within [timeoutMillis] whatever happens. */
    suspend fun refresh(timeoutMillis: Long = 6_000) {
        val rc = config ?: return
        withTimeoutOrNull(timeoutMillis) {
            runCatching { rc.fetchAndActivate().await() }.onFailure { Log.w(TAG, "fetch failed: ${it.javaClass.simpleName}") }
        }
        val values = RemoteSettings.KEYS.associateWith { key -> runCatching { rc.getString(key) }.getOrDefault("") }
            .filterValues { it.isNotEmpty() }
        prefs.remoteConfigCache = values
        _settings.value = RemoteSettings(values)
    }

    companion object { private const val TAG = "RemoteConfig" }
}
