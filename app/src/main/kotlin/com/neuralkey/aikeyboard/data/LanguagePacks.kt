package com.neuralkey.aikeyboard.data

import android.content.Context
import android.util.Log
import com.neuralkey.aikeyboard.BuildConfig
import com.neuralkey.core.keyboard.KeyboardLanguage
import com.neuralkey.core.prediction.Lexicon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Word lists for suggestions and autocorrect, the same packs as iOS: a public manifest in
 * Firebase Storage lists one zip per locale; each zip is checked against its sha256, then
 * unpacked into files/packs/<locale>. Raising prediction_versions in Remote Config downloads again.
 */
class LanguagePacks(private val context: Context, private val prefs: Prefs, private val remote: RemoteConfigRepo) {
    private val mutex = Mutex()
    private val root get() = File(context.filesDir, "packs")

    fun isInstalled(locale: String): Boolean = prefs.installedPacks.containsKey(locale) && File(root, locale).isDirectory

    /** Downloads the packs of every keyboard language turned on; quiet on failure (tried next time). */
    suspend fun sync(): Map<String, String> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val wanted = prefs.keyboardLanguages.mapNotNull { it.packLocale }.distinct()
            val versions = remote.current.predictionVersions
            val saved = prefs.savedPredictionVersions.toMutableMap()
            val outcome = LinkedHashMap<String, String>()
            val manifest = runCatching { Json.parseToJsonElement(AndroidHttp.get(MANIFEST_URL)).jsonObject }
                .getOrElse { Log.w(TAG, "manifest: ${it.javaClass.simpleName}"); return@withContext emptyMap() }
            val packs = manifest["packs"]?.jsonObject ?: return@withContext emptyMap()
            for (locale in wanted) {
                val remoteVersion = versions[locale.lowercase()] ?: versions[locale.substringBefore('-').lowercase()] ?: 0
                val raised = (saved[locale] ?: remoteVersion) < remoteVersion
                val pack = packs[locale]?.jsonObject
                if (pack == null) { outcome[locale] = "unavailable"; continue }
                val version = pack["version"]?.jsonPrimitive?.content.orEmpty()
                if (!raised && prefs.installedPacks[locale] == version && File(root, locale).isDirectory) {
                    outcome[locale] = "current"; saved[locale] = remoteVersion; continue
                }
                outcome[locale] = runCatching { install(locale, pack); "installed" }
                    .getOrElse { Log.w(TAG, "$locale: ${it.message}"); "failed" }
                if (outcome[locale] == "installed") {
                    prefs.installedPacks = prefs.installedPacks + (locale to version)
                    saved[locale] = remoteVersion
                }
            }
            prefs.savedPredictionVersions = saved
            outcome
        }
    }

    private suspend fun install(locale: String, pack: JsonObject) {
        val storagePath = pack["storagePath"]!!.jsonPrimitive.content
        val sha = pack["sha256"]!!.jsonPrimitive.content.lowercase()
        val zip = File(context.cacheDir, "pack-$locale.zip")
        AndroidHttp.download(fileUrl(storagePath), zip)
        val digest = MessageDigest.getInstance("SHA-256").digest(zip.readBytes()).joinToString("") { "%02x".format(it) }
        if (digest != sha) { zip.delete(); error("checksum mismatch") }
        val target = File(root, "$locale.tmp").apply { deleteRecursively(); mkdirs() }
        val files = pack["files"]?.jsonObject ?: JsonObject(emptyMap())
        val wanted = files.mapValues { it.value.jsonPrimitive.content }
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                val role = wanted.entries.firstOrNull { it.value == entry.name || entry.name.endsWith("/" + it.value) }?.key
                if (!entry.isDirectory && role != null) File(target, "$role.txt").outputStream().use { zin.copyTo(it) }
            }
        }
        zip.delete()
        if (!File(target, "unigram.txt").exists()) { target.deleteRecursively(); error("no word list in pack") }
        val final = File(root, locale)
        final.deleteRecursively()
        if (!target.renameTo(final)) error("could not move pack")
    }

    /** Loads a language's word lists (null when its pack is not downloaded yet). Call off the main thread. */
    fun load(language: KeyboardLanguage, onWordsReady: (Lexicon) -> Unit = {}): Lexicon? {
        val locale = language.packLocale ?: return null
        val dir = File(root, locale)
        val words = File(dir, "unigram.txt").takeIf { it.exists() } ?: return null
        val start = System.nanoTime()
        fun log(what: String) { if (BuildConfig.DEBUG) Log.i(TAG, "$locale $what after ${(System.nanoTime() - start) / 1_000_000} ms") }
        return runCatching {
            Lexicon.load(
                words.readText(),
                File(dir, "bigram.txt").takeIf { it.exists() }?.readText().orEmpty(),
                File(dir, "trigram.txt").takeIf { it.exists() }?.readText().orEmpty(),
                File(dir, "supplement.txt").takeIf { it.exists() }?.readText().orEmpty(),
                language.code,
            ) { log("words"); onWordsReady(it) }.also { log("everything") }
        }.onFailure { Log.w(TAG, "load $locale: ${it.javaClass.simpleName}") }.getOrNull()
    }

    companion object {
        private const val TAG = "LanguagePacks"
        private const val BUCKET = "find-my-phone-46f77.firebasestorage.app"
        fun fileUrl(path: String) =
            "https://firebasestorage.googleapis.com/v0/b/$BUCKET/o/${URLEncoder.encode(path, "UTF-8").replace("+", "%20")}?alt=media"
        val MANIFEST_URL = fileUrl("neural-key-language-packs/manifest.json")
    }
}
