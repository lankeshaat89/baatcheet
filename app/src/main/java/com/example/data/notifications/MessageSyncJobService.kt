package com.example.data.notifications

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.CallLog
import com.example.data.model.ChatRef
import com.example.data.model.LockedToneState
import com.example.data.preferences.ToneLockManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared preference & state coordinator for BaatCheet's two background alert modes:
 *
 * 1. Battery Saver / Private Mode (DEFAULT):
 *    - NO foreground service runs when the app is closed (zero "Active app" / background indicator).
 *    - Uses Android's lightweight JobScheduler (periodic ~15 min check) to notify about new messages.
 *
 * 2. Real-time Calls & Messages Mode (OPT-IN):
 *    - Keeps BaatCheetNotifyService (remoteMessaging) active when closed so incoming calls ring
 *      immediately and messages arrive instantaneously.
 *    - Never accesses microphone, camera, or location unless inside an active call.
 */
object BackgroundAlertsPrefs {
    private const val PREFS_NAME = "baatcheet_bg_alerts"
    private const val KEY_REALTIME_BG_ENABLED = "realtime_background_enabled"
    private const val KEY_INIT_PREFIX = "unread_init_"
    private const val KEY_UNREAD_PREFIX = "unread_"
    private const val KEY_ALERTED_CALL_PREFIX = "alerted_call_"

    private val _realtimeEnabledFlow = MutableStateFlow(false)
    val realtimeEnabledFlow: StateFlow<Boolean> = _realtimeEnabledFlow.asStateFlow()

    @Volatile
    private var loaded = false

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isRealtimeBackgroundEnabled(context: Context): Boolean {
        val enabled = prefs(context).getBoolean(KEY_REALTIME_BG_ENABLED, false)
        if (!loaded || _realtimeEnabledFlow.value != enabled) {
            _realtimeEnabledFlow.value = enabled
            loaded = true
        }
        return enabled
    }

    fun setRealtimeBackgroundEnabled(
        context: Context,
        enabled: Boolean,
        canStartForeground: Boolean = true
    ) {
        prefs(context).edit().putBoolean(KEY_REALTIME_BG_ENABLED, enabled).apply()
        _realtimeEnabledFlow.value = enabled
        loaded = true
        applyCurrentMode(context, canStartForeground)
    }

    fun applyCurrentMode(context: Context, canStartForeground: Boolean) {
        val appCtx = context.applicationContext
        val signedIn = try {
            Firebase.auth.currentUser != null
        } catch (_: Exception) {
            false
        }
        if (!signedIn) {
            BaatCheetNotifyService.stop(appCtx)
            MessageSyncJobService.cancel(appCtx)
            return
        }

        val realtime = isRealtimeBackgroundEnabled(appCtx)
        if (realtime) {
            MessageSyncJobService.cancel(appCtx)
            if (canStartForeground) {
                BaatCheetNotifyService.start(appCtx)
            }
        } else {
            BaatCheetNotifyService.stop(appCtx)
            MessageSyncJobService.schedule(appCtx)
        }
    }

    fun stopAllAndReset(context: Context) {
        val appCtx = context.applicationContext
        BaatCheetNotifyService.stop(appCtx)
        MessageSyncJobService.cancel(appCtx)
        val keepRealtimePref = prefs(appCtx).getBoolean(KEY_REALTIME_BG_ENABLED, false)
        prefs(appCtx).edit().clear().putBoolean(KEY_REALTIME_BG_ENABLED, keepRealtimePref).apply()
        _realtimeEnabledFlow.value = keepRealtimePref
    }

    /**
     * Updates the shared unread snapshot baseline from the foreground app so neither
     * JobScheduler nor BaatCheetNotifyService re-notifies for messages already seen.
     */
    fun recordUnreadSnapshot(context: Context, uid: String, refs: List<ChatRef>) {
        if (uid.isBlank()) return
        val sp = prefs(context)
        val editor = sp.edit()
        val prefix = "$KEY_UNREAD_PREFIX${uid}_"
        val currentKeys = refs.map { "$prefix${it.chatId}" }.toSet()
        for (existingKey in sp.all.keys) {
            if (existingKey.startsWith(prefix) && existingKey !in currentKeys) {
                editor.remove(existingKey)
            }
        }
        for (ref in refs) {
            editor.putLong("$prefix${ref.chatId}", ref.unreadCount)
        }
        editor.putBoolean("$KEY_INIT_PREFIX$uid", true)
        editor.apply()
    }

    /**
     * Compares incoming chatRefs against the shared baseline and returns any chatRefs
     * whose unread count increased since the last check (from another sender, unmuted).
     */
    fun consumeNewUnreadRefs(context: Context, uid: String, refs: List<ChatRef>): List<ChatRef> {
        if (uid.isBlank()) return emptyList()
        val sp = prefs(context)
        val initialized = sp.getBoolean("$KEY_INIT_PREFIX$uid", false)
        val prefix = "$KEY_UNREAD_PREFIX${uid}_"
        val newlyUnread = mutableListOf<ChatRef>()
        val editor = sp.edit()
        val currentKeys = refs.map { "$prefix${it.chatId}" }.toSet()

        for (existingKey in sp.all.keys) {
            if (existingKey.startsWith(prefix) && existingKey !in currentKeys) {
                editor.remove(existingKey)
            }
        }

        for (ref in refs) {
            val key = "$prefix${ref.chatId}"
            val prev = sp.getLong(key, 0L)
            editor.putLong(key, ref.unreadCount)
            if (initialized && ref.unreadCount > prev && !ref.muted && ref.lastMessageSenderId != uid) {
                newlyUnread.add(ref)
            }
        }
        editor.putBoolean("$KEY_INIT_PREFIX$uid", true)
        editor.apply()
        return newlyUnread
    }

    fun markCallAlerted(context: Context, callId: String): Boolean {
        if (callId.isBlank()) return false
        val sp = prefs(context)
        val key = "$KEY_ALERTED_CALL_PREFIX$callId"
        if (sp.getBoolean(key, false)) return false
        val editor = sp.edit()
        // Keep only recent call alert flags to avoid preference bloat
        val existingCallKeys = sp.all.keys.filter { it.startsWith(KEY_ALERTED_CALL_PREFIX) }
        if (existingCallKeys.size > 25) {
            existingCallKeys.take(existingCallKeys.size - 20).forEach { editor.remove(it) }
        }
        editor.putBoolean(key, true).apply()
        return true
    }
}

/**
 * Invisible, battery-friendly periodic JobService (no foreground service, no ongoing notification,
 * no "Active App" indicator). Runs briefly on network availability every ~15 minutes when Real-time
 * Background Mode is OFF to check for new unread messages and ringing calls.
 */
class MessageSyncJobService : JobService() {

    @Volatile
    private var stopped = false

    override fun onStartJob(params: JobParameters?): Boolean {
        stopped = false
        if (BackgroundAlertsPrefs.isRealtimeBackgroundEnabled(this) || BaatCheetNotifyService.isAppForeground) {
            return false
        }
        val uid = try {
            Firebase.auth.currentUser?.uid
        } catch (_: Exception) {
            null
        }
        if (uid.isNullOrBlank()) return false

        val db = try {
            FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        } catch (e: Exception) {
            Log.w(TAG, "Firestore unavailable in sync job: ${e.message}")
            return false
        }

        val finished = AtomicBoolean(false)
        val pendingChecks = java.util.concurrent.atomic.AtomicInteger(2)

        fun completeOne() {
            if (pendingChecks.decrementAndGet() <= 0 && !stopped && finished.compareAndSet(false, true)) {
                jobFinished(params, false)
            }
        }

        db.collection("users").document(uid)
            .collection("chatRefs")
            .get(Source.SERVER)
            .addOnSuccessListener { snap ->
                if (!stopped && !BaatCheetNotifyService.isAppForeground && snap != null) {
                    val refs = snap.toObjects(ChatRef::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    val newOnes = BackgroundAlertsPrefs.consumeNewUnreadRefs(this, uid, refs)
                    for (ref in newOnes) {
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
                completeOne()
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "ChatRef sync job failed: ${e.message}")
                completeOne()
            }

        db.collection("calls")
            .whereArrayContains("participantUids", uid)
            .get(Source.SERVER)
            .addOnSuccessListener { snap ->
                if (!stopped && !BaatCheetNotifyService.isAppForeground && snap != null) {
                    val calls = snap.toObjects(CallLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    val ringing = calls.firstOrNull {
                        it.status == "RINGING" && it.callerUid != uid && it.id.isNotBlank()
                    }
                    if (ringing != null && BackgroundAlertsPrefs.markCallAlerted(this, ringing.id)) {
                        ToneLockManager.postIncomingCallNotification(
                            context = this,
                            callerName = ringing.callerName.ifBlank { "Incoming caller" },
                            callType = ringing.callType
                        )
                    }
                }
                completeOne()
            }
            .addOnFailureListener {
                completeOne()
            }

        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        stopped = true
        return false
    }

    companion object {
        private const val TAG = "MessageSyncJob"
        private const val JOB_ID = 9102
        private const val PERIOD_MS = 15L * 60L * 1000L

        fun schedule(context: Context) {
            try {
                val scheduler = context.applicationContext.getSystemService(JobScheduler::class.java) ?: return
                val alreadyScheduled = scheduler.allPendingJobs.any { it.id == JOB_ID }
                if (alreadyScheduled) return

                val component = ComponentName(context.applicationContext, MessageSyncJobService::class.java)
                val info = JobInfo.Builder(JOB_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(PERIOD_MS)
                    .setPersisted(false)
                    .build()
                scheduler.schedule(info)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to schedule MessageSyncJob: ${e.message}")
            }
        }

        fun cancel(context: Context) {
            try {
                context.applicationContext.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
            } catch (_: Exception) {
            }
        }
    }
}
