package com.example.data.notifications

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight, fire-and-forget client for the free Cloudflare Worker FCM Push Relay.
 *
 * Security invariants:
 * - Strictly requires an HTTPS endpoint URL (no plaintext HTTP).
 * - Authenticates every request with the caller's Firebase Auth ID token (Bearer JWT).
 * - Never sends decrypted message text over the push relay (only generic encrypted labels).
 * - Zero secrets are stored inside the APK; the Firebase Service Account lives only in
 *   Cloudflare Worker Secrets.
 */
object PushRelayClient {
    private const val TAG = "PushRelayClient"
    const val DEFAULT_WORKER_URL = "https://lingering-math-47fd.lankeshaat89.workers.dev"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeWorkerUrl: String = DEFAULT_WORKER_URL

    @Volatile
    private var relayEnabled: Boolean = true

    fun updateConfig(workerUrl: String, enabled: Boolean) {
        val normalized = normalizeUrl(workerUrl)
        if (normalized.isEmpty()) {
            // Fall back to the built-in live Worker URL when Firestore /appConfig/push is not yet saved
            activeWorkerUrl = DEFAULT_WORKER_URL
            relayEnabled = true
        } else {
            activeWorkerUrl = normalized
            relayEnabled = enabled
        }
    }

    fun isConfigured(): Boolean = relayEnabled && activeWorkerUrl.startsWith("https://")

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("https://")) trimmed else ""
    }

    fun notifyMessageSent(
        chatId: String,
        recipientUids: List<String>,
        title: String,
        messageType: String,
        viewOnce: Boolean
    ) {
        if (!isConfigured() || chatId.isBlank() || recipientUids.isEmpty()) return
        val preview = when {
            viewOnce && messageType != "SYSTEM" -> "New view-once message"
            messageType == "IMAGE" -> "New encrypted photo"
            messageType == "VIDEO" -> "New encrypted video"
            messageType == "VOICE" -> "New voice note"
            else -> "New encrypted message"
        }
        val payload = JSONObject().apply {
            put("type", "message")
            put("chatId", chatId)
            put("recipientUids", JSONArray(recipientUids.distinct().take(20)))
            put("title", title.ifBlank { "BaatCheet" }.take(100))
            put("body", preview)
        }
        sendAsync(payload)
    }

    fun notifyCallStarted(
        callId: String,
        chatId: String,
        recipientUids: List<String>,
        callerName: String,
        callType: String
    ) {
        if (!isConfigured() || callId.isBlank() || chatId.isBlank() || recipientUids.isEmpty()) return
        val payload = JSONObject().apply {
            put("type", "call")
            put("callId", callId)
            put("chatId", chatId)
            put("recipientUids", JSONArray(recipientUids.distinct().take(20)))
            put("callerName", callerName.ifBlank { "Incoming caller" }.take(80))
            put("callType", if (callType.equals("VIDEO", ignoreCase = true)) "VIDEO" else "VOICE")
        }
        sendAsync(payload)
    }

    suspend fun testHealth(workerUrl: String): Result<Boolean> {
        val clean = normalizeUrl(workerUrl)
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a valid https:// Cloudflare Worker URL"))
        }
        return try {
            val conn = (URL("$clean/health").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            val code = conn.responseCode
            val text = try {
                conn.inputStream.bufferedReader().use { it.readText() }
            } catch (_: Exception) {
                ""
            } finally {
                conn.disconnect()
            }
            if (code in 200..299) {
                val json = JSONObject(text.ifBlank { "{}" })
                Result.success(json.optBoolean("configured", false))
            } else {
                Result.failure(IllegalStateException("Worker returned HTTP $code"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sendAsync(payload: JSONObject) {
        val baseUrl = activeWorkerUrl
        if (!baseUrl.startsWith("https://")) return
        scope.launch {
            try {
                val user = Firebase.auth.currentUser ?: return@launch
                val idToken = user.getIdToken(false).await().token
                if (idToken.isNullOrBlank()) return@launch

                val conn = (URL("$baseUrl/push").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 5000
                    readTimeout = 6000
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
                try {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(payload.toString())
                    }
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        Log.w(TAG, "Push relay returned HTTP $code")
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Push relay request failed: ${e.message}")
            }
        }
    }
}
