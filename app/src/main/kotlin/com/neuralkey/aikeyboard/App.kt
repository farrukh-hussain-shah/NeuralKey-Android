package com.neuralkey.aikeyboard

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.neuralkey.aikeyboard.data.Ads
import com.neuralkey.aikeyboard.data.Analytics
import com.neuralkey.aikeyboard.data.AndroidHttp
import com.neuralkey.aikeyboard.data.Billing
import com.neuralkey.aikeyboard.data.LanguagePacks
import com.neuralkey.aikeyboard.data.Prefs
import com.neuralkey.aikeyboard.data.RemoteConfigRepo
import com.neuralkey.aikeyboard.data.RewriteBalance
import com.neuralkey.core.ai.AiService
import com.neuralkey.core.ai.AiSettings
import com.neuralkey.core.ai.GeminiClient
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** The app's shared objects, made once per process (the app and the keyboard share them). */
class Graph(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e ->
        Log.e("NeuralKey", "background task failed", e)
        runCatching { if (BuildConfig.HAS_FIREBASE) FirebaseCrashlytics.getInstance().recordException(e) }
    })
    val prefs = Prefs(app)
    val remote = RemoteConfigRepo(app, prefs)
    val balance = RewriteBalance(prefs, remote)
    val analytics = Analytics(app)
    val billing = Billing(app, prefs)
    val ads = Ads(app, remote, prefs)
    val packs = LanguagePacks(app, prefs, remote)
    /** The UI tests put an answer of their own here. */
    @Volatile internal var ai = AiService(GeminiClient(AndroidHttp, object : AiSettings {
        override val apiKey: String? get() = remote.current.aiApiKey
        override val models: List<String> get() = remote.current.aiModels
        override val packageName: String get() = app.packageName
    }))

    private var started = false

    /** Remote Config, Billing and language packs; safe to call from the app and the keyboard. */
    fun start() {
        if (started) return
        started = true
        billing.start()
        scope.launch {
            remote.refresh()
            packs.sync()
        }
    }
}

class App : Application() {
    lateinit var graph: Graph
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.HAS_FIREBASE) runCatching { FirebaseApp.initializeApp(this) }
        graph = Graph(this)
        instance = this
    }

    companion object {
        lateinit var instance: App
            private set
        val graph: Graph get() = instance.graph
    }
}
