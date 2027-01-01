package com.example.data.preferences

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.MainActivity
import com.example.R
import com.example.data.model.LockedToneState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.baatCheetDataStore by preferencesDataStore(name = "baatcheet_prefs")

class AppPreferences(private val context: Context) {

    private val darkModeKey = booleanPreferencesKey("dark_mode")
    private val toneLockedKey = booleanPreferencesKey("tone_locked")
    private val lockedToneIdKey = stringPreferencesKey("locked_tone_key")
    private val lockedToneTitleKey = stringPreferencesKey("locked_tone_title")
    private val lockedToneUriKey = stringPreferencesKey("locked_tone_uri")

    val darkModeFlow: Flow<Boolean> = context.baatCheetDataStore.data.map { prefs ->
        prefs[darkModeKey] ?: true
    }

    /**
     * Always enforces the bundled global tone everywhere (calls, messages & all alerts).
     */
    val lockedToneFlow: Flow<LockedToneState> = context.baatCheetDataStore.data.map {
        LockedToneState(
            isLocked = true,
            key = ToneLockManager.GLOBAL_TONE_KEY,
            title = ToneLockManager.GLOBAL_TONE_TITLE,
            uriString = ToneLockManager.globalToneUri(context).toString()
        )
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.baatCheetDataStore.edit { prefs ->
            prefs[darkModeKey] = enabled
        }
    }

    suspend fun lockNotificationToneOnce(key: String, title: String, uriString: String): Boolean {
        val globalUri = ToneLockManager.globalToneUri(context).toString()
        var didLock = false
        context.baatCheetDataStore.edit { prefs ->
            val alreadyLocked = prefs[toneLockedKey] ?: false
            if (!alreadyLocked || prefs[lockedToneIdKey] != ToneLockManager.GLOBAL_TONE_KEY) {
                prefs[toneLockedKey] = true
                prefs[lockedToneIdKey] = ToneLockManager.GLOBAL_TONE_KEY
                prefs[lockedToneTitleKey] = ToneLockManager.GLOBAL_TONE_TITLE
                prefs[lockedToneUriKey] = globalUri
                didLock = true
            }
        }
        ToneLockManager.createAllLockedChannels(context)
        return didLock
    }

    suspend fun syncLockedToneFromCloud(key: String, title: String, uriString: String) {
        val globalUri = ToneLockManager.globalToneUri(context).toString()
        context.baatCheetDataStore.edit { prefs ->
            prefs[toneLockedKey] = true
            prefs[lockedToneIdKey] = ToneLockManager.GLOBAL_TONE_KEY
            prefs[lockedToneTitleKey] = ToneLockManager.GLOBAL_TONE_TITLE
            prefs[lockedToneUriKey] = globalUri
        }
        ToneLockManager.createAllLockedChannels(context)
    }
}

object ToneLockManager {
    const val GLOBAL_TONE_KEY = "global_faaahhhh_locked"
    const val GLOBAL_TONE_TITLE = "Faaahhhh (Global Locked)"

    // Distinct v3 channel IDs apply lock-screen public visibility & heads-up behavior cleanly on Android 8+
    const val LOCKED_MESSAGES_CHANNEL_ID = "baatcheet_locked_messages_v3"
    const val LOCKED_CALLS_CHANNEL_ID = "baatcheet_locked_calls_v3"
    const val LOCKED_ALERTS_CHANNEL_ID = "baatcheet_locked_alerts_v3"
    const val BACKGROUND_SYNC_CHANNEL_ID = "baatcheet_bg_sync_silent_v1"

    const val INCOMING_CALL_NOTIFICATION_ID = 9001
    const val EXTRA_OPEN_CHAT_ID = "extra_open_chat_id"
    const val EXTRA_IS_INCOMING_CALL = "extra_is_incoming_call"

    @Volatile
    private var ringtonePlayer: MediaPlayer? = null

    @Volatile
    private var lastPlayedMs: Long = 0L

    @Volatile
    private var channelsCreated: Boolean = false

    fun globalToneUri(context: Context): Uri =
        Uri.parse("android.resource://${context.packageName}/${R.raw.baatcheet_global_tone}")

    /**
     * Creates all immutable OS NotificationChannels (messages, calls, alerts) bound to
     * the single bundled global audio tone R.raw.baatcheet_global_tone with lock-screen visibility,
     * plus a silent minimum-importance channel for the background message/call listener service.
     */
    fun createAllLockedChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || channelsCreated) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val soundUri = globalToneUri(context)

        if (nm.getNotificationChannel(LOCKED_MESSAGES_CHANNEL_ID) == null) {
            val msgAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            nm.createNotificationChannel(
                NotificationChannel(
                    LOCKED_MESSAGES_CHANNEL_ID,
                    "Messages (Locked Tone)",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Permanently locked global tone for all BaatCheet messages."
                    enableVibration(true)
                    setSound(soundUri, msgAttrs)
                    setShowBadge(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setBypassDnd(false)
                }
            )
        }

        if (nm.getNotificationChannel(LOCKED_CALLS_CHANNEL_ID) == null) {
            val callAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            nm.createNotificationChannel(
                NotificationChannel(
                    LOCKED_CALLS_CHANNEL_ID,
                    "Calls (Locked Ringtone)",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Permanently locked global ringtone for all BaatCheet calls."
                    enableVibration(true)
                    setSound(soundUri, callAttrs)
                    setShowBadge(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }

        if (nm.getNotificationChannel(LOCKED_ALERTS_CHANNEL_ID) == null) {
            val alertAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            nm.createNotificationChannel(
                NotificationChannel(
                    LOCKED_ALERTS_CHANNEL_ID,
                    "Alerts & Updates (Locked Tone)",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Permanently locked global tone for screenshots and all other alerts."
                    enableVibration(true)
                    setSound(soundUri, alertAttrs)
                    setShowBadge(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }

        if (nm.getNotificationChannel(BACKGROUND_SYNC_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    BACKGROUND_SYNC_CHANNEL_ID,
                    "Background Connection",
                    NotificationManager.IMPORTANCE_MIN
                ).apply {
                    description = "Keeps BaatCheet connected for real-time notifications when closed or locked."
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_SECRET
                }
            )
        }
        channelsCreated = true
    }

    /**
     * Plays the bundled global MP3 tone once (debounced to prevent overlap bursts).
     */
    fun playTonePreview(context: Context, key: String = GLOBAL_TONE_KEY, uriString: String = "") {
        playGlobalToneOnce(context, bypassDebounce = true)
    }

    fun playGlobalToneOnce(context: Context, bypassDebounce: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!bypassDebounce && now - lastPlayedMs < 600L) return
        lastPlayedMs = now
        vibrateLight(context)
        try {
            val appCtx = context.applicationContext
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val player = MediaPlayer()
            player.setAudioAttributes(attrs)
            appCtx.resources.openRawResourceFd(R.raw.baatcheet_global_tone).use { afd ->
                player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            player.setOnCompletionListener { mp ->
                try { mp.release() } catch (_: Exception) {}
            }
            player.setOnErrorListener { mp, _, _ ->
                try { mp.release() } catch (_: Exception) {}
                true
            }
            player.prepare()
            player.start()
        } catch (_: Exception) {
            try {
                MediaPlayer.create(context.applicationContext, R.raw.baatcheet_global_tone)?.apply {
                    setOnCompletionListener { mp -> try { mp.release() } catch (_: Exception) {} }
                    start()
                }
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Loops the bundled global tone continuously while an incoming voice/video call is ringing.
     */
    fun startCallRingtoneLoop(context: Context) {
        stopCallRingtone()
        try {
            val appCtx = context.applicationContext
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val player = MediaPlayer().apply {
                setAudioAttributes(attrs)
                appCtx.resources.openRawResourceFd(R.raw.baatcheet_global_tone).use { afd ->
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                isLooping = true
                setOnErrorListener { mp, _, _ ->
                    try { mp.release() } catch (_: Exception) {}
                    true
                }
                prepare()
                start()
            }
            ringtonePlayer = player
            vibrateLight(context)
        } catch (_: Exception) {
            playGlobalToneOnce(context, bypassDebounce = true)
        }
    }

    fun stopCallRingtone() {
        val player = ringtonePlayer
        ringtonePlayer = null
        try {
            if (player?.isPlaying == true) player.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
    }

    fun postIncomingNotification(
        context: Context,
        senderName: String,
        messagePreview: String,
        lockedTone: LockedToneState,
        chatId: String = ""
    ) {
        createAllLockedChannels(context)
        val hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!hasNotifPerm) {
            playGlobalToneOnce(context)
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            playGlobalToneOnce(context)
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = if (chatId.isNotBlank()) "com.example.action.OPEN_CHAT_${chatId.hashCode()}" else Intent.ACTION_MAIN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (chatId.isNotBlank()) putExtra(EXTRA_OPEN_CHAT_ID, chatId)
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentPending = PendingIntent.getActivity(
            context,
            (chatId.ifBlank { senderName }).hashCode(),
            openIntent,
            pendingFlags
        )
        wakeScreenBriefly(context)
        val notif = NotificationCompat.Builder(context, LOCKED_MESSAGES_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_baatcheet)
            .setContentTitle(senderName)
            .setContentText(messagePreview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(messagePreview))
            .setSound(globalToneUri(context))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .build()
        nm.notify((chatId.ifBlank { senderName }).hashCode(), notif)
    }

    fun cancelChatNotification(context: Context, chatId: String) {
        try {
            if (chatId.isNotBlank()) {
                context.getSystemService(NotificationManager::class.java)?.cancel(chatId.hashCode())
            }
        } catch (_: Exception) {
        }
    }

    fun postIncomingCallNotification(
        context: Context,
        callerName: String,
        callType: String
    ) {
        createAllLockedChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val callIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_IS_INCOMING_CALL, true)
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val fullScreenPending = PendingIntent.getActivity(
            context,
            INCOMING_CALL_NOTIFICATION_ID,
            callIntent,
            pendingFlags
        )
        wakeScreenBriefly(context, durationMs = 6000L)
        val notif = NotificationCompat.Builder(context, LOCKED_CALLS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_baatcheet)
            .setContentTitle("Incoming ${callType.lowercase()} call")
            .setContentText(callerName)
            .setSound(globalToneUri(context))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(fullScreenPending)
            .setFullScreenIntent(fullScreenPending, true)
            .setOngoing(true)
            .setAutoCancel(true)
            .build()
        nm.notify(INCOMING_CALL_NOTIFICATION_ID, notif)
    }

    fun cancelIncomingCallNotification(context: Context) {
        try {
            context.getSystemService(NotificationManager::class.java)?.cancel(INCOMING_CALL_NOTIFICATION_ID)
        } catch (_: Exception) {
        }
    }

    fun postSystemAlertNotification(
        context: Context,
        title: String,
        body: String
    ) {
        createAllLockedChannels(context)
        val hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!hasNotifPerm) {
            playGlobalToneOnce(context)
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            playGlobalToneOnce(context)
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            (title + body).hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        wakeScreenBriefly(context)
        val notif = NotificationCompat.Builder(context, LOCKED_ALERTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_baatcheet)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSound(globalToneUri(context))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .build()
        nm.notify((title + body).hashCode(), notif)
    }

    private fun wakeScreenBriefly(context: Context, durationMs: Long = 3500L) {
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (!pm.isInteractive) {
                @Suppress("DEPRECATION")
                val wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "baatcheet:notif_wake"
                )
                wl.acquire(durationMs)
            }
        } catch (_: Exception) {
        }
    }

    private fun vibrateLight(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(70)
                }
            }
        } catch (_: Exception) {
        }
    }
}
