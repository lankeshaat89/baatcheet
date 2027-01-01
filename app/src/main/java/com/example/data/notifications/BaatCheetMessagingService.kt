package com.example.data.notifications

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.LockedToneState
import com.example.data.preferences.ToneLockManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Zero-background-service Firebase Cloud Messaging (FCM) receiver.
 * Wakes up via Google Play Services only when a push message or incoming call arrives —
 * no persistent service and no "Active app" indicator.
 *
 * Supported FCM data payload keys:
 * - Message: type="message", chatId, title, body
 * - Call:    type="call", callId, callerName, callType ("VOICE" | "VIDEO")
 */
class BaatCheetMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        uploadToken(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        ToneLockManager.createAllLockedChannels(applicationContext)

        val data = message.data
        val type = data["type"]?.lowercase().orEmpty()

        if (type == "call") {
            val callId = data["callId"].orEmpty()
            val callerName = data["callerName"].orEmpty().ifBlank { "Incoming caller" }
            val callType = data["callType"].orEmpty().ifBlank { "VOICE" }
            if (BaatCheetNotifyService.isAppForeground) return
            if (callId.isBlank() || BackgroundAlertsPrefs.markCallAlerted(applicationContext, callId)) {
                ToneLockManager.startCallRingtoneLoop(applicationContext)
                ToneLockManager.postIncomingCallNotification(
                    context = applicationContext,
                    callerName = callerName,
                    callType = callType
                )
            }
            return
        }

        val chatId = data["chatId"].orEmpty()
        if (BaatCheetNotifyService.isAppForeground && chatId.isNotBlank() && BaatCheetNotifyService.activeOpenChatId == chatId) {
            return
        }

        val title = data["title"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.title?.takeIf { it.isNotBlank() }
            ?: getString(R.string.app_name)
        val body = data["body"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.body?.takeIf { it.isNotBlank() }
            ?: "New encrypted message"

        ToneLockManager.postIncomingNotification(
            context = applicationContext,
            senderName = title,
            messagePreview = body,
            lockedTone = LockedToneState(isLocked = true),
            chatId = chatId
        )
    }

    companion object {
        private const val TAG = "BaatCheetFCM"

        fun syncCurrentToken(context: Context) {
            val appCtx = context.applicationContext
            val uid = try {
                Firebase.auth.currentUser?.uid
            } catch (_: Exception) {
                null
            }
            if (uid.isNullOrBlank()) return

            try {
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        if (!token.isNullOrBlank()) {
                            uploadToken(appCtx, token)
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "FCM token fetch failed: ${e.message}")
                    }
            } catch (e: Exception) {
                Log.w(TAG, "FCM unavailable: ${e.message}")
            }
        }

        fun uploadToken(context: Context, token: String) {
            val appCtx = context.applicationContext
            if (token.isBlank()) return
            val uid = try {
                Firebase.auth.currentUser?.uid
            } catch (_: Exception) {
                null
            } ?: return

            try {
                val db = FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
                val payload = mapOf(
                    "uid" to uid,
                    "token" to token,
                    "platform" to "android",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("users").document(uid)
                    .collection("private").document("fcm")
                    .set(payload)
                    .addOnFailureListener { e ->
                        Log.w(TAG, "FCM token upload failed: ${e.message}")
                    }
            } catch (e: Exception) {
                Log.w(TAG, "FCM token Firestore init failed: ${e.message}")
            }
        }

        fun clearTokenOnSignOut(context: Context) {
            val appCtx = context.applicationContext
            val uid = try {
                Firebase.auth.currentUser?.uid
            } catch (_: Exception) {
                null
            } ?: return
            try {
                val db = FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
                db.collection("users").document(uid)
                    .collection("private").document("fcm")
                    .delete()
            } catch (_: Exception) {
            }
        }
    }
}
