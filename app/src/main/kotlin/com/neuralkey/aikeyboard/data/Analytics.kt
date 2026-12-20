package com.neuralkey.aikeyboard.data

import android.content.Context
import android.os.Bundle
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.neuralkey.aikeyboard.BuildConfig

/** Firebase Analytics events (no user text, ever). Silent when Firebase is not set up. */
class Analytics(context: Context) {
    private val fa: FirebaseAnalytics? = if (BuildConfig.HAS_FIREBASE && FirebaseApp.getApps(context).isNotEmpty())
        runCatching { FirebaseAnalytics.getInstance(context) }.getOrNull() else null

    fun log(event: String, vararg params: Pair<String, Any?>) {
        val bundle = Bundle()
        params.forEach { (k, v) ->
            when (v) {
                is Int -> bundle.putLong(k, v.toLong())
                is Long -> bundle.putLong(k, v)
                is Boolean -> bundle.putString(k, v.toString())
                null -> {}
                else -> bundle.putString(k, v.toString().take(100))
            }
        }
        runCatching { fa?.logEvent(event, bundle) }
    }
}
