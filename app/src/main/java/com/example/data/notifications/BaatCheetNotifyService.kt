package com.example.data.notifications

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.CallLog
import com.example.data.model.ChatRef
import com.example.data.model.LockedToneState
import com.example.data.preferences.ToneLockManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Foreground listener service (foregroundServiceType="remoteMessaging") that delivers
 * real-time message and incoming call notifications even when the app is closed/backgrounded
 * or the device screen is locked.
 */
class BaatCheetNotifyService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var serviceDestroyed = false
    private var chatRefsRegistration: ListenerRegistration? = null
    private var callsRegistration: ListenerRegistration? = null
    private var listeningUid: String? = null

    private var chatRefsInitialized = false
    private val lastUnreadCounts = mutableMapOf<String, Long>()
    private val alertedCallIds = mutableSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        serviceDestroyed = false
        ToneLockManager.createAllLockedChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            detachListeners()
            ToneLockManager.stopCallRingtone()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val user = Firebase.auth.currentUser
        if (user == null || user.uid.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        promoteToForeground()
        val uid = user.uid
        mainHandler.post {
            if (!serviceDestroyed) {
                attachListenersIfNeeded(uid)
            }
        }
        return START_STICKY
    }

    private fun promoteToForeground() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            this,
            SERVICE_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, ToneLockManager.BACKGROUND_SYNC_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Connected for encrypted messages & calls")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pending)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    SERVICE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
                )
            } else {
                startForeground(SERVICE_NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enter foreground: ${e.message}")
            stopSelf()
        }
    }

    private fun attachListenersIfNeeded(uid: String) {
        if (listeningUid == uid && chatRefsRegistration != null && callsRegistration != null) {
            return
        }
        detachListeners()
        listeningUid = uid
        chatRefsInitialized = false
        lastUnreadCounts.clear()
        alertedCallIds.clear()

        val db = try {
            FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        } catch (e: Exception) {
            Log.e(TAG, "Firestore init error in notify service", e)
            return
        }

        // 1. Incoming unread messages listener
        chatRefsRegistration = db.collection("users").document(uid)
            .collection("chatRefs")
            .addSnapshotListener { snap, error ->
                if (error != null || snap == null) return@addSnapshotListener
                val refs = snap.toObjects(ChatRef::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val currentIds = refs.map { it.chatId }.toSet()
                lastUnreadCounts.keys.retainAll(currentIds)

                if (!chatRefsInitialized) {
                    refs.forEach { lastUnreadCounts[it.chatId] = it.unreadCount }
                    chatRefsInitialized = true
                    return@addSnapshotListener
                }

                for (ref in refs) {
                    val prev = lastUnreadCounts[ref.chatId] ?: 0L
                    lastUnreadCounts[ref.chatId] = ref.unreadCount

                    if (ref.unreadCount > prev && !ref.muted && ref.lastMessageSenderId != uid) {
                        val suppressBecauseOpen = isAppForeground && activeOpenChatId == ref.chatId
                        if (!suppressBecauseOpen && !isAppForeground) {
                            val preview = when (ref.lastMessageType) {
                                "IMAGE" -> "New encrypted photo"
                                "VOICE" -> "New voice note"
                                "VIDEO" -> "New encrypted video"
                                else -> "New encrypted message"
                            }
                            val senderTitle = if (ref.chatType == "GROUP" && ref.lastMessageSenderName.isNotBlank()) {
                                "${ref.title} • ${ref.lastMessageSenderName}"
                            } else {
                                ref.title.ifBlank { ref.lastMessageSenderName.ifBlank { "BaatCheet" } }
                            }
                            ToneLockManager.postIncomingNotification(
                                context = this,
                                senderName = senderTitle,
                                messagePreview = preview,
                                lockedTone = LockedToneState(isLocked = true),
                                chatId = ref.chatId
                            )
                        }
                    }
                }
            }

        // 2. Incoming voice / video calls listener
        callsRegistration = db.collection("calls")
            .whereArrayContains("participantUids", uid)
            .addSnapshotListener { snap, error ->
                if (error != null || snap == null) return@addSnapshotListener
                val calls = snap.toObjects(CallLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val activeRinging = calls.firstOrNull {
                    it.status == "RINGING" && it.callerUid != uid && it.id.isNotBlank()
                }

                if (activeRinging != null) {
                    if (alertedCallIds.add(activeRinging.id) && !isAppForeground) {
                        ToneLockManager.startCallRingtoneLoop(this)
                        ToneLockManager.postIncomingCallNotification(
                            context = this,
                            callerName = activeRinging.callerName.ifBlank { "Incoming caller" },
                            callType = activeRinging.callType
                        )
                    }
                } else {
                    if (!isAppForeground) {
                        ToneLockManager.stopCallRingtone()
                        ToneLockManager.cancelIncomingCallNotification(this)
                    }
                }
            }
    }

    private fun detachListeners() {
        try {
            chatRefsRegistration?.remove()
        } catch (_: Exception) {}
        try {
            callsRegistration?.remove()
        } catch (_: Exception) {}
        chatRefsRegistration = null
        callsRegistration = null
        listeningUid = null
    }

    override fun onDestroy() {
        serviceDestroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        detachListeners()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BaatCheetNotifyService"
        private const val SERVICE_NOTIFICATION_ID = 9000
        private const val ACTION_STOP = "com.example.action.STOP_NOTIFY_SERVICE"

        @Volatile
        var isAppForeground: Boolean = false

        @Volatile
        var activeOpenChatId: String? = null

        fun start(context: Context) {
            if (Firebase.auth.currentUser == null) return
            val intent = Intent(context.applicationContext, BaatCheetNotifyService::class.java)
            try {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start BaatCheetNotifyService: ${e.message}")
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context.applicationContext, BaatCheetNotifyService::class.java).apply {
                    action = ACTION_STOP
                }
                context.applicationContext.startService(intent)
            } catch (_: Exception) {
                try {
                    context.applicationContext.stopService(
                        Intent(context.applicationContext, BaatCheetNotifyService::class.java)
                    )
                } catch (_: Exception) {}
            }
        }
    }
}
