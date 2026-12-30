package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class PublicProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val username: String = "",
    val displayName: String = "",
    val displayNameLower: String = "",
    val about: String = "Hey there! I am using BaatCheet.",
    val photoUrl: String = "",
    val publicKey: String = "",
    val online: Boolean = false,
    val locationLabel: String = "",
    @ServerTimestamp val lastSeen: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PrivateProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val darkMode: Boolean = true,
    val toneLocked: Boolean = false,
    val lockedToneKey: String = "",
    val lockedToneTitle: String = "",
    val lockedToneUri: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val chatType: String = "DIRECT",
    val title: String = "",
    val description: String = "",
    val photoUrl: String = "",
    val createdBy: String = "",
    val encryptedGroupKeyHint: String = "",
    val safetyNumber: String = "",
    val memberCount: Long = 1L,
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMember(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val role: String = "MEMBER",
    val publicKey: String = "",
    val wrappedKey: String = "",
    val typing: Boolean = false,
    val recording: Boolean = false,
    val locationLabel: String = "",
    @ServerTimestamp val joinedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRef(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val chatType: String = "DIRECT",
    val title: String = "",
    val peerUid: String = "",
    val peerPublicKey: String = "",
    val photoUrl: String = "",
    val lastMessageCipher: String = "",
    val lastMessageIv: String = "",
    val lastMessageType: String = "SYSTEM",
    val lastMessageSenderId: String = "",
    val lastMessageSenderName: String = "",
    val lastMessageStatus: String = "READ",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val unreadCount: Long = 0L,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val memberCount: Long = 1L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val messageType: String = "TEXT",
    val ciphertext: String = "",
    val iv: String = "",
    val encryptionVersion: String = "AES-256-GCM",
    val mediaCipher: String = "",
    val mediaIv: String = "",
    val mediaChunkCount: Long = 0L,
    val mediaByteSize: Long = 0L,
    val voiceDurationSec: Long = 0L,
    val replyToId: String = "",
    val replyToPreview: String = "",
    val replyToPreviewIv: String = "",
    val status: String = "SENT",
    val starred: Boolean = false,
    val edited: Boolean = false,
    val deletedForAll: Boolean = false,
    val viewOnce: Boolean = false,
    val viewedOnce: Boolean = false,
    val reaction: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DecryptedMessage(
    val message: ChatMessage,
    val plainText: String,
    val replyPlainText: String = "",
    val mediaBytes: ByteArray? = null
)

@Keep
@IgnoreExtraProperties
data class DecryptedChatRef(
    val ref: ChatRef,
    val previewText: String
)

data class MessageSearchHit(
    val chatId: String,
    val chatTitle: String,
    val chatPhotoUrl: String,
    val isGroup: Boolean,
    val messageId: String,
    val senderName: String,
    val messageType: String,
    val snippet: String,
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusUpdate(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val authorPhotoUrl: String = "",
    val contentType: String = "TEXT",
    val text: String = "",
    val bgColorHex: String = "#005C4B",
    val imageData: String = "",
    val imageChunkCount: Long = 0L,
    val imageByteSize: Long = 0L,
    val viewerCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    val expiresAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusViewer(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    @ServerTimestamp val viewedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallLog(
    @DocumentId val id: String = "",
    val callerUid: String = "",
    val callerName: String = "",
    val callerPhotoUrl: String = "",
    val chatId: String = "",
    val chatTitle: String = "",
    val callType: String = "VOICE",
    val status: String = "RINGING",
    val participantUids: List<String> = emptyList(),
    val durationSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSignal(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val signalType: String = "",
    val participantUids: List<String> = emptyList(),
    val sdp: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val candidate: String = "",
    val videoEnabled: Boolean = true,
    val audioEnabled: Boolean = true,
    val qualityMode: String = "HD_720P",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppUpdateConfig(
    @DocumentId val id: String = "",
    val latestVersionCode: Int = 1,
    val latestVersionName: String = "1.0",
    val minSupportedVersionCode: Int = 1,
    val forceUpdate: Boolean = false,
    val releaseNotes: String = "",
    val downloadUrl: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface UsernameAvailability {
    data object Idle : UsernameAvailability
    data class Checking(val username: String) : UsernameAvailability
    data class Available(val username: String) : UsernameAvailability
    data class Taken(val username: String) : UsernameAvailability
    data class Invalid(val reason: String) : UsernameAvailability
    data class Error(val message: String) : UsernameAvailability
}

data class ToneOption(
    val key: String,
    val title: String,
    val subtitle: String,
    val uriString: String,
    val toneGeneratorType: Int,
    val durationMs: Int
)

data class LockedToneState(
    val isLocked: Boolean = false,
    val key: String = "",
    val title: String = "",
    val uriString: String = ""
)
