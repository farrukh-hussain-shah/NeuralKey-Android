package com.neuralkey.aikeyboard.data

import com.neuralkey.core.ai.AiException
import com.neuralkey.core.ai.HttpTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** HTTPS through HttpURLConnection: no extra library, works in the keyboard service too. */
object AndroidHttp : HttpTransport {
    override suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMillis: Int): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val connection = (URL(url).openConnection() as HttpURLConnection)
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = timeoutMillis
                connection.readTimeout = timeoutMillis
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                status to text
            } catch (e: SocketTimeoutException) {
                throw AiException.Timeout()
            } catch (e: UnknownHostException) {
                throw AiException.Offline()
            } catch (e: IOException) {
                throw AiException.Offline()
            } finally {
                connection.disconnect()
            }
        }

    suspend fun get(url: String, timeoutMillis: Int = 20_000): String = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection)
        try {
            connection.connectTimeout = timeoutMillis
            connection.readTimeout = timeoutMillis
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun download(url: String, to: File, timeoutMillis: Int = 60_000) = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection)
        try {
            connection.connectTimeout = timeoutMillis
            connection.readTimeout = timeoutMillis
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            to.parentFile?.mkdirs()
            connection.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
    }
}
