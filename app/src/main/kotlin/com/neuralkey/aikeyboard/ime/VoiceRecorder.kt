package com.neuralkey.aikeyboard.ime

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Records the voice as AAC in an .m4a file ("audio/mp4") for the AI to write down. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    fun start(): Boolean = try {
        val f = File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioChannels(1)
        r.setAudioSamplingRate(16_000)
        r.setAudioEncodingBitRate(32_000)
        r.setMaxDuration(MAX_MILLIS.toInt() + 1_000)
        r.setOutputFile(f.absolutePath)
        r.prepare()
        r.start()
        recorder = r
        file = f
        startedAt = System.currentTimeMillis()
        true
    } catch (e: Exception) {
        release()
        false
    }

    /** Stops and returns the recording, or null when it is too short or failed. */
    fun stop(): File? {
        val r = recorder ?: return null
        val f = file
        val ok = runCatching { r.stop() }.isSuccess
        release()
        if (!ok || f == null || !f.exists() || f.length() < 1_000 || System.currentTimeMillis() - startedAt < 500) { f?.delete(); return null }
        return f
    }

    fun cancel() {
        recorder?.let { runCatching { it.stop() } }
        release()
        file?.delete()
    }

    private fun release() {
        runCatching { recorder?.release() }
        recorder = null
    }

    companion object { const val MAX_MILLIS = 60_000L }
}
