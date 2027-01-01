package com.example.data.firebase

import android.content.Context
import android.util.Base64
import com.example.R
import com.example.data.crypto.E2eeCryptoManager
import com.example.data.model.AppUpdateConfig
import com.example.data.model.CallLog
import com.example.data.model.CallSignal
import com.example.data.model.ChatMember
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRef
import com.example.data.model.ChatRoom
import com.example.data.model.DecryptedChatRef
import com.example.data.model.DecryptedMessage
import com.example.data.model.MessageSearchHit
import com.example.data.model.PrivateProfile
import com.example.data.model.PublicProfile
import com.example.data.model.StatusUpdate
import com.example.data.model.StatusViewer
import com.example.data.notifications.PushRelayClient
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.UUID
import javax.crypto.SecretKey

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class BaatCheetRepository(
    private val db: FirebaseFirestore,
    private val crypto: E2eeCryptoManager,
    private val auth: FirebaseAuth = Firebase.auth,
    private val mediaDiskCacheDir: java.io.File? = null
) {
    constructor(context: Context, userId: String) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        crypto = E2eeCryptoManager(context.applicationContext, userId),
        mediaDiskCacheDir = java.io.File(context.applicationContext.cacheDir, "baatcheet_media_cache")
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun getMyPublicKeyBase64(): String {
        return try {
            crypto.getOrCreatePublicKeyBase64()
        } catch (_: Exception) {
            ""
        }
    }

    fun decryptChatRefPreview(
        ref: ChatRef,
        livePeerPublicKey: String = "",
        memberPeerPublicKey: String = ""
    ): String {
        if (ref.lastMessageCipher.isBlank() || ref.lastMessageIv.isBlank()) {
            return when (ref.lastMessageType) {
                "SYSTEM" -> "End-to-end encrypted chat ready"
                else -> ""
            }
        }
        val keys = buildCandidateKeys(
            chatId = ref.chatId,
            chatRef = ref,
            livePeerPublicKey = livePeerPublicKey,
            memberPeerPublicKey = memberPeerPublicKey
        )
        return crypto.decryptTextWithKeys(ref.lastMessageCipher, ref.lastMessageIv, keys)
    }

    // ---- 1. User Profile Initialization & Presence ----

    suspend fun ensureUserProfiles(
        user: FirebaseUser,
        onKeyRestored: () -> Unit = {}
    ): Result<PrivateProfile> {
        val uid = user.uid
        val publicPath = "publicProfiles/$uid"
        val privatePath = "users/$uid/private/profile"
        return try {
            val keyRestored = withContext(Dispatchers.IO) {
                syncOrRestoreCloudKeyBackup(uid)
            }
            if (keyRestored) {
                onKeyRestored()
            }
            val publicKey = withContext(Dispatchers.IO) { crypto.getOrCreatePublicKeyBase64() }
            val displayName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "BaatCheet User").take(80)
            val photoUrl = user.photoUrl?.toString().orEmpty().take(1000)

            val pubRef = db.collection("publicProfiles").document(uid)
            val pubSnap = try {
                pubRef.get().await()
            } catch (e: Exception) {
                pubRef.get(com.google.firebase.firestore.Source.CACHE).await()
            }
            if (!pubSnap.exists()) {
                val pubPayload = mapOf(
                    "uid" to uid,
                    "displayName" to displayName,
                    "displayNameLower" to displayName.lowercase(),
                    "about" to "Hey there! I am using BaatCheet.",
                    "photoUrl" to photoUrl,
                    "publicKey" to publicKey,
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                pubRef.set(pubPayload).await()
            } else {
                val oldKey = pubSnap.getString("publicKey").orEmpty()
                val existingHandle = normalizeUsername(pubSnap.getString("username").orEmpty())
                pubRef.update(
                    mapOf(
                        "publicKey" to publicKey,
                        "online" to true,
                        "lastSeen" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                if (oldKey != publicKey && publicKey.isNotBlank()) {
                    if (isValidUsernameFormat(existingHandle)) {
                        try {
                            db.collection("usernames").document(existingHandle)
                                .update(mapOf("publicKey" to publicKey))
                                .await()
                        } catch (_: Exception) {
                        }
                    }
                    propagateProfileToChats(uid = uid, publicKey = publicKey)
                }
            }

            val privRef = db.collection("users").document(uid)
                .collection("private").document("profile")
            val privSnap = privRef.get().await()
            val profile = if (!privSnap.exists()) {
                val privPayload = buildMap<String, Any> {
                    put("uid", uid)
                    user.email?.takeIf { it.isNotBlank() }?.let { put("email", it.take(254)) }
                    put("darkMode", true)
                    put("toneLocked", false)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                privRef.set(privPayload).await()
                PrivateProfile(uid = uid, email = user.email.orEmpty(), darkMode = true, toneLocked = false)
            } else {
                privSnap.toObject(PrivateProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: PrivateProfile(uid = uid)
            }
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$publicPath / $privatePath")
            Result.failure(e)
        }
    }

    /**
     * Restores the owner's encrypted EC P-256 keypair from users/{uid}/private/e2eeKey after
     * Clear Data / reinstall / new device login, or uploads the current keypair if no backup exists yet.
     */
    private suspend fun syncOrRestoreCloudKeyBackup(uid: String): Boolean {
        return try {
            val backupRef = db.collection("users").document(uid)
                .collection("private").document("e2eeKey")
            val snap = try {
                backupRef.get(com.google.firebase.firestore.Source.SERVER).await()
            } catch (_: Exception) {
                try {
                    backupRef.get().await()
                } catch (_: Exception) {
                    null
                }
            }
            if (snap != null && snap.exists()) {
                val backup = com.example.data.crypto.CloudKeyBackup(
                    publicKey = snap.getString("publicKey").orEmpty(),
                    wrappedPrivateKey = snap.getString("wrappedPrivateKey").orEmpty(),
                    iv = snap.getString("iv").orEmpty(),
                    previousKeys = (snap.get("previousKeys") as? List<*>)
                        ?.mapNotNull { it as? String }
                        .orEmpty()
                )
                val restored = crypto.restoreFromCloudBackup(backup)
                if (restored) {
                    // Persist merged previousKeys (e.g., if a temp key existed before restore finished)
                    val merged = crypto.exportCloudBackup()
                    if (merged.previousKeys.size > backup.previousKeys.size) {
                        try {
                            backupRef.set(
                                mapOf(
                                    "uid" to uid,
                                    "publicKey" to merged.publicKey.take(1024),
                                    "wrappedPrivateKey" to merged.wrappedPrivateKey.take(4096),
                                    "iv" to merged.iv.take(128),
                                    "previousKeys" to merged.previousKeys.take(8),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        } catch (_: Exception) {
                        }
                    }
                }
                restored
            } else {
                val exported = crypto.exportCloudBackup()
                if (exported.publicKey.isNotBlank() && exported.wrappedPrivateKey.isNotBlank()) {
                    try {
                        backupRef.set(
                            mapOf(
                                "uid" to uid,
                                "publicKey" to exported.publicKey.take(1024),
                                "wrappedPrivateKey" to exported.wrappedPrivateKey.take(4096),
                                "iv" to exported.iv.take(128),
                                "previousKeys" to exported.previousKeys.take(8),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    } catch (_: Exception) {
                    }
                }
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    fun observePublicProfile(userId: String): Flow<PublicProfile?> = flow {
        val path = "publicProfiles/$userId"
        emitAll(
            db.collection("publicProfiles").document(userId)
                .snapshots()
                .map { snap -> snap.toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> logFlowError(error, OperationType.GET, path, userId); throw error }
        )
    }

    suspend fun fetchPublicProfile(userId: String): PublicProfile? {
        if (userId.isBlank()) return null
        return try {
            val snap = db.collection("publicProfiles").document(userId).get().await()
            snap.toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "publicProfiles/$userId")
            null
        }
    }

    fun observePrivateProfile(userId: String): Flow<PrivateProfile?> = flow {
        val path = "users/$userId/private/profile"
        emitAll(
            db.collection("users").document(userId).collection("private").document("profile")
                .snapshots()
                .map { snap -> snap.toObject(PrivateProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> logFlowError(error, OperationType.GET, path, userId); throw error }
        )
    }

    suspend fun checkUsernameAvailability(rawUsername: String, currentUserId: String): Result<Boolean> {
        val candidate = normalizeUsername(rawUsername)
        val validationError = validateUsername(candidate)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val path = "usernames/$candidate"
        return try {
            val snap = db.collection("usernames").document(candidate).get().await()
            val available = !snap.exists() || snap.getString("uid") == currentUserId
            Result.success(available)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically reserves a unique lowercase @username in /usernames/{name}
     * and links it on /publicProfiles/{uid}. Concurrent claims for the same name
     * cannot both succeed — Firestore transaction + security rules guarantee uniqueness.
     */
    suspend fun claimUsername(me: PublicProfile, rawUsername: String): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val candidate = normalizeUsername(rawUsername)
        val validationError = validateUsername(candidate)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val publicKey = me.publicKey.ifBlank {
            withContext(Dispatchers.IO) { crypto.getOrCreatePublicKeyBase64() }
        }
        val newRef = db.collection("usernames").document(candidate)
        val pubRef = db.collection("publicProfiles").document(uid)
        return try {
            val claimed = db.runTransaction { transaction ->
                // All reads MUST precede writes in Firestore transactions
                val pubSnap = transaction.get(pubRef)
                val newSnap = transaction.get(newRef)
                if (newSnap.exists() && newSnap.getString("uid") != uid) {
                    throw IllegalStateException("@$candidate is already taken. Try another username.")
                }

                val oldUsername = normalizeUsername(pubSnap.getString("username").orEmpty())
                val oldSnap = if (oldUsername.isNotBlank() && oldUsername != candidate && isValidUsernameFormat(oldUsername)) {
                    transaction.get(db.collection("usernames").document(oldUsername))
                } else null

                if (oldSnap != null && oldSnap.exists() && oldSnap.getString("uid") == uid) {
                    transaction.delete(oldSnap.reference)
                }

                val freshDisplayName = pubSnap.getString("displayName")
                    ?.takeIf { it.isNotBlank() }
                    ?: me.displayName.ifBlank { candidate }
                val freshPhotoUrl = pubSnap.getString("photoUrl").orEmpty()
                    .ifBlank { me.photoUrl }

                if (!newSnap.exists()) {
                    val reservation = buildMap<String, Any> {
                        put("uid", uid)
                        put("displayName", freshDisplayName.take(80))
                        if (freshPhotoUrl.isNotBlank()) put("photoUrl", freshPhotoUrl.take(MAX_AVATAR_URL_CHARS))
                        put("publicKey", publicKey.take(1024))
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                    transaction.set(newRef, reservation)
                } else {
                    transaction.update(
                        newRef,
                        buildMap<String, Any> {
                            put("displayName", freshDisplayName.take(80))
                            put("photoUrl", freshPhotoUrl.take(MAX_AVATAR_URL_CHARS))
                        }
                    )
                }

                transaction.update(
                    pubRef,
                    mapOf(
                        "username" to candidate,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                candidate
            }.await()
            Result.success(claimed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "usernames/$candidate")
            }
            Result.failure(e)
        }
    }

    /**
     * O(1) exact lookup by @username (works even with 10M+ registered users without scanning).
     */
    suspend fun lookupProfileByUsername(rawUsername: String): Result<PublicProfile?> {
        val candidate = normalizeUsername(rawUsername)
        val validationError = validateUsername(candidate)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val path = "usernames/$candidate"
        return try {
            val resSnap = db.collection("usernames").document(candidate).get().await()
            if (!resSnap.exists()) {
                return Result.success(null)
            }
            val ownerUid = resSnap.getString("uid") ?: return Result.success(null)
            val profileSnap = db.collection("publicProfiles").document(ownerUid).get().await()
            val profile = profileSnap.toObject(
                PublicProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )?.copy(username = candidate) ?: PublicProfile(
                id = ownerUid,
                uid = ownerUid,
                username = candidate,
                displayName = resSnap.getString("displayName") ?: candidate,
                displayNameLower = (resSnap.getString("displayName") ?: candidate).lowercase(),
                photoUrl = resSnap.getString("photoUrl").orEmpty(),
                publicKey = resSnap.getString("publicKey").orEmpty()
            )
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun updatePublicProfile(
        displayName: String,
        about: String,
        currentUsername: String = ""
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "publicProfiles/$uid"
        return try {
            val cleanName = displayName.trim().take(80)
            require(cleanName.isNotEmpty()) { "Name cannot be empty" }
            val pubRef = db.collection("publicProfiles").document(uid)
            pubRef.update(
                mapOf(
                    "displayName" to cleanName,
                    "displayNameLower" to cleanName.lowercase(),
                    "about" to about.trim().take(200),
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val cleanHandle = normalizeUsername(currentUsername).ifBlank {
                try {
                    normalizeUsername(pubRef.get().await().getString("username").orEmpty())
                } catch (_: Exception) {
                    ""
                }
            }
            if (isValidUsernameFormat(cleanHandle)) {
                try {
                    db.collection("usernames").document(cleanHandle)
                        .update(mapOf("displayName" to cleanName))
                        .await()
                } catch (_: Exception) {
                    // Best-effort cached name refresh
                }
            }
            propagateProfileToChats(uid = uid, displayName = cleanName)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePhoto(
        photoUrl: String,
        currentUsername: String = ""
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "publicProfiles/$uid"
        return try {
            val cleanPhoto = photoUrl.trim()
            require(cleanPhoto.length <= MAX_AVATAR_URL_CHARS) { "Profile photo is too large" }
            val pubRef = db.collection("publicProfiles").document(uid)
            pubRef.update(
                mapOf(
                    "photoUrl" to cleanPhoto,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val cleanHandle = normalizeUsername(currentUsername).ifBlank {
                try {
                    normalizeUsername(pubRef.get().await().getString("username").orEmpty())
                } catch (_: Exception) {
                    ""
                }
            }
            if (isValidUsernameFormat(cleanHandle)) {
                try {
                    db.collection("usernames").document(cleanHandle)
                        .update(mapOf("photoUrl" to cleanPhoto))
                        .await()
                } catch (_: Exception) {
                }
            }

            propagateProfileToChats(uid = uid, photoUrl = cleanPhoto)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Immediately propagates display name and/or profile photo changes into all existing
     * chat member docs and direct-chat peer inbox references so peers see changes right away.
     */
    private suspend fun propagateProfileToChats(
        uid: String,
        displayName: String? = null,
        photoUrl: String? = null,
        publicKey: String? = null
    ) {
        if (displayName == null && photoUrl == null && publicKey == null) return
        try {
            val myRefs = db.collection("users").document(uid)
                .collection("chatRefs").limit(100).get().await()
            val memberUpdates = buildMap<String, Any> {
                if (displayName != null) put("displayName", displayName)
                if (photoUrl != null) put("photoUrl", photoUrl)
                if (publicKey != null) put("publicKey", publicKey.take(1024))
            }
            val peerRefUpdates = buildMap<String, Any> {
                if (displayName != null) put("title", displayName)
                if (photoUrl != null) put("photoUrl", photoUrl)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            for (doc in myRefs.documents) {
                val chatId = doc.getString("chatId") ?: doc.id
                val chatType = doc.getString("chatType").orEmpty()
                val peerUid = doc.getString("peerUid").orEmpty()
                try {
                    db.collection("chats").document(chatId)
                        .collection("members").document(uid)
                        .update(memberUpdates)
                        .await()
                } catch (_: Exception) {
                }
                if (chatType == "DIRECT" && peerUid.isNotBlank() && peerUid != uid &&
                    (displayName != null || photoUrl != null)
                ) {
                    try {
                        db.collection("users").document(peerUid)
                            .collection("chatRefs").document(chatId)
                            .update(peerRefUpdates)
                            .await()
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    suspend fun setOnlinePresence(online: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            db.collection("publicProfiles").document(uid).update(
                mapOf(
                    "online" to online,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "publicProfiles/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateDarkModeInCloud(darkMode: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/private/profile"
        return try {
            db.collection("users").document(uid).collection("private").document("profile")
                .update(mapOf("darkMode" to darkMode, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Permanently locks the notification tone in Firestore (security rules enforce immutability once toneLocked=true).
     */
    suspend fun lockNotificationToneInCloud(key: String, title: String, uriString: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/private/profile"
        return try {
            db.collection("users").document(uid).collection("private").document("profile")
                .update(
                    mapOf(
                        "toneLocked" to true,
                        "lockedToneKey" to key.take(120),
                        "lockedToneTitle" to title.take(120),
                        "lockedToneUri" to uriString.take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- 2. Chats & Unlimited Groups ----

    fun observeChatRefs(userId: String): Flow<List<DecryptedChatRef>> = flow {
        val path = "users/$userId/chatRefs"
        emitAll(
            db.collection("users").document(userId).collection("chatRefs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatRef::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { ref ->
                            DecryptedChatRef(ref = ref, previewText = decryptChatRefPreview(ref))
                        }
                        .sortedWith(
                            compareByDescending<DecryptedChatRef> { it.ref.pinned }
                                .thenByDescending { it.ref.lastMessageAt ?: it.ref.updatedAt ?: Timestamp(0, 0) }
                        )
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
                .flowOn(Dispatchers.Default)
        )
    }

    fun observeChatRoom(chatId: String, currentUserId: String): Flow<ChatRoom?> = flow {
        val path = "chats/$chatId"
        emitAll(
            db.collection("chats").document(chatId)
                .snapshots()
                .map { snap -> snap.toObject(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> logFlowError(error, OperationType.GET, path, currentUserId); throw error }
        )
    }

    fun observeChatMembers(
        chatId: String,
        currentUserId: String,
        onGroupKeyUnwrapped: () -> Unit = {}
    ): Flow<List<ChatMember>> = flow {
        val path = "chats/$chatId/members"
        emitAll(
            db.collection("chats").document(chatId).collection("members")
                .snapshots()
                .map { snap ->
                    val list = snap.toObjects(ChatMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    // Unwrap group key automatically from current user's member document if present
                    list.firstOrNull { it.uid == currentUserId }?.wrappedKey?.takeIf { it.isNotBlank() }?.let { wrapped ->
                        val hadKey = crypto.getCachedGroupKey(chatId) != null
                        val unwrapped = crypto.unwrapGroupKey(wrapped, chatId)
                        if (!hadKey && unwrapped != null) {
                            onGroupKeyUnwrapped()
                        }
                    }
                    list.sortedWith(compareByDescending<ChatMember> { it.role == "ADMIN" }.thenBy { it.displayName })
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, currentUserId); throw error }
                .flowOn(Dispatchers.Default)
        )
    }

    suspend fun createOrGetDirectChat(
        me: PublicProfile,
        peer: PublicProfile
    ): Result<String> {
        return try {
            val uid = requireUserId()
            if (peer.uid.isBlank()) {
                return Result.failure(IllegalArgumentException("Invalid user profile"))
            }
            if (peer.uid == uid) {
                return Result.failure(IllegalArgumentException("You cannot start a chat with yourself"))
            }

            val sortedIds = listOf(uid, peer.uid).sorted()
            val chatId = "dm_${sortedIds[0].take(20)}_${sortedIds[1].take(20)}"
            val existingRef = db.collection("users").document(uid).collection("chatRefs").document(chatId).get().await()
            if (existingRef.exists()) {
                return Result.success(chatId)
            }

            val safeMyName = me.displayName.ifBlank { me.username.ifBlank { "BaatCheet User" } }.trim().take(80)
            val safePeerName = peer.displayName.ifBlank { peer.username.ifBlank { "BaatCheet User" } }.trim().take(80)
            val safeMyKey = me.publicKey.ifBlank {
                withContext(Dispatchers.IO) { crypto.getOrCreatePublicKeyBase64() }
            }.take(1024)
            val fetchedPeerKey = try {
                db.collection("publicProfiles").document(peer.uid).get().await()
                    .getString("publicKey").orEmpty()
            } catch (_: Exception) {
                ""
            }
            val safePeerKey = fetchedPeerKey.ifBlank { peer.publicKey }.take(1024)
            val safeMyPhoto = me.photoUrl.take(MAX_AVATAR_URL_CHARS)
            val safePeerPhoto = peer.photoUrl.take(MAX_AVATAR_URL_CHARS)

            val safetyNumber = crypto.computeSafetyNumber(safeMyKey, safePeerKey)
            val chatDoc = db.collection("chats").document(chatId)
            val chatSnap = try {
                chatDoc.get().await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) null else throw e
            }
            val chatCreated = chatSnap == null || !chatSnap.exists()
            if (chatCreated) {
                chatDoc.set(
                    mapOf(
                        "chatType" to "DIRECT",
                        "title" to safePeerName.take(100),
                        "createdBy" to uid,
                        "safetyNumber" to safetyNumber.ifBlank { "E2EE-VERIFIED" }.take(128),
                        "memberCount" to 2L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // Create member documents only when absent so rules never reject an immutable joinedAt/role overwrite
            val membersCol = chatDoc.collection("members")
            val myMemberExists = try {
                membersCol.document(uid).get().await().exists()
            } catch (_: FirebaseFirestoreException) {
                false
            }
            if (!myMemberExists) {
                membersCol.document(uid).set(
                    mapOf(
                        "uid" to uid,
                        "displayName" to safeMyName,
                        "photoUrl" to safeMyPhoto,
                        "role" to if (chatCreated) "ADMIN" else "MEMBER",
                        "publicKey" to safeMyKey,
                        "typing" to false,
                        "joinedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val peerMemberExists = try {
                membersCol.document(peer.uid).get().await().exists()
            } catch (_: FirebaseFirestoreException) {
                false
            }
            if (!peerMemberExists) {
                membersCol.document(peer.uid).set(
                    mapOf(
                        "uid" to peer.uid,
                        "displayName" to safePeerName,
                        "photoUrl" to safePeerPhoto,
                        "role" to "MEMBER",
                        "publicKey" to safePeerKey,
                        "typing" to false,
                        "joinedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val myChatRefPayload = mapOf(
                "chatId" to chatId,
                "chatType" to "DIRECT",
                "title" to safePeerName.take(100),
                "peerUid" to peer.uid,
                "peerPublicKey" to safePeerKey,
                "photoUrl" to safePeerPhoto,
                "lastMessageType" to "SYSTEM",
                "lastMessageStatus" to "READ",
                "unreadCount" to 0L,
                "pinned" to false,
                "muted" to false,
                "memberCount" to 2L,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("chatRefs").document(chatId).set(myChatRefPayload).await()

            if (chatCreated || !peerMemberExists) {
                val peerChatRefPayload = mapOf(
                    "chatId" to chatId,
                    "chatType" to "DIRECT",
                    "title" to safeMyName.take(100),
                    "peerUid" to uid,
                    "peerPublicKey" to safeMyKey,
                    "photoUrl" to safeMyPhoto,
                    "lastMessageType" to "SYSTEM",
                    "lastMessageStatus" to "READ",
                    "unreadCount" to 0L,
                    "pinned" to false,
                    "muted" to false,
                    "memberCount" to 2L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                try {
                    db.collection("users").document(peer.uid).collection("chatRefs").document(chatId)
                        .set(peerChatRefPayload)
                        .await()
                } catch (e: FirebaseFirestoreException) {
                    if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                }
            }

            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats")
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        me: PublicProfile,
        groupTitle: String,
        description: String,
        selectedMembers: List<PublicProfile>
    ): Result<String> {
        return try {
            val uid = requireUserId()
            val cleanTitle = groupTitle.trim().take(100)
            require(cleanTitle.isNotEmpty()) { "Group name is required" }

            val chatId = "grp_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val myPubKey = me.publicKey.ifBlank {
                withContext(Dispatchers.IO) { crypto.getOrCreatePublicKeyBase64() }
            }
            val meWithKey = me.copy(publicKey = myPubKey)
            val allMembers = (listOf(meWithKey) + selectedMembers).distinctBy { it.uid }
            val groupKey = crypto.generateGroupKey()
            crypto.cacheGroupKey(chatId, groupKey)

            val safetyNumber = crypto.computeSafetyNumber(chatId, myPubKey)
            val chatDoc = db.collection("chats").document(chatId)
            chatDoc.set(
                mapOf(
                    "chatType" to "GROUP",
                    "title" to cleanTitle,
                    "description" to description.trim().take(300),
                    "createdBy" to uid,
                    "encryptedGroupKeyHint" to "v1",
                    "safetyNumber" to safetyNumber,
                    "memberCount" to allMembers.size.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val encryptedIntro = crypto.encryptText("Group \"$cleanTitle\" created (E2EE)", groupKey)

            for (member in allMembers) {
                val role = if (member.uid == uid) "ADMIN" else "MEMBER"
                val freshPub = member.publicKey.ifBlank {
                    try {
                        db.collection("publicProfiles").document(member.uid).get().await()
                            .getString("publicKey").orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                }
                val wrappedKey = crypto.wrapGroupKeyForMember(groupKey, freshPub, chatId)
                chatDoc.collection("members").document(member.uid).set(
                    mapOf(
                        "uid" to member.uid,
                        "displayName" to member.displayName.take(80),
                        "photoUrl" to member.photoUrl.take(MAX_AVATAR_URL_CHARS),
                        "role" to role,
                        "publicKey" to freshPub.take(1024),
                        "wrappedKey" to wrappedKey,
                        "typing" to false,
                        "joinedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                db.collection("users").document(member.uid).collection("chatRefs").document(chatId).set(
                    mapOf(
                        "chatId" to chatId,
                        "chatType" to "GROUP",
                        "title" to cleanTitle,
                        "lastMessageCipher" to encryptedIntro.ciphertext,
                        "lastMessageIv" to encryptedIntro.iv,
                        "lastMessageType" to "SYSTEM",
                        "lastMessageSenderId" to uid,
                        "lastMessageSenderName" to me.displayName.take(80),
                        "lastMessageStatus" to "READ",
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "unreadCount" to if (member.uid == uid) 0L else 1L,
                        "pinned" to false,
                        "muted" to false,
                        "memberCount" to allMembers.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats")
            Result.failure(e)
        }
    }

    suspend fun addMemberToGroup(
        chatRoom: ChatRoom,
        newMember: PublicProfile,
        currentMemberCount: Long
    ): Result<Unit> {
        return try {
            val myUid = requireUserId()
            val chatDoc = db.collection("chats").document(chatRoom.id)
            val existingKey = ensureGroupKeyLoaded(chatRoom.id, myUid) ?: crypto.deriveFallbackKey(chatRoom.id)
            val freshNewMemberKey = newMember.publicKey.ifBlank {
                try {
                    db.collection("publicProfiles").document(newMember.uid).get().await()
                        .getString("publicKey").orEmpty()
                } catch (_: Exception) {
                    ""
                }
            }
            val wrappedKey = crypto.wrapGroupKeyForMember(existingKey, freshNewMemberKey, chatRoom.id)

            chatDoc.collection("members").document(newMember.uid).set(
                mapOf(
                    "uid" to newMember.uid,
                    "displayName" to newMember.displayName.take(80),
                    "photoUrl" to newMember.photoUrl.take(MAX_AVATAR_URL_CHARS),
                    "role" to "MEMBER",
                    "publicKey" to freshNewMemberKey.take(1024),
                    "wrappedKey" to wrappedKey,
                    "typing" to false,
                    "joinedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val updatedCount = currentMemberCount + 1L
            chatDoc.update(
                mapOf(
                    "memberCount" to updatedCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("users").document(newMember.uid).collection("chatRefs").document(chatRoom.id).set(
                mapOf(
                    "chatId" to chatRoom.id,
                    "chatType" to "GROUP",
                    "title" to chatRoom.title.take(100),
                    "lastMessageType" to "SYSTEM",
                    "lastMessageStatus" to "READ",
                    "unreadCount" to 1L,
                    "pinned" to false,
                    "muted" to false,
                    "memberCount" to updatedCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "chats/${chatRoom.id}/members/${newMember.uid}")
            Result.failure(e)
        }
    }

    suspend fun toggleChatPin(chatId: String, pinned: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            db.collection("users").document(uid).collection("chatRefs").document(chatId)
                .update(mapOf("pinned" to pinned, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/chatRefs/$chatId")
            Result.failure(e)
        }
    }

    suspend fun toggleChatMute(chatId: String, muted: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            db.collection("users").document(uid).collection("chatRefs").document(chatId)
                .update(mapOf("muted" to muted, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/chatRefs/$chatId")
            Result.failure(e)
        }
    }

    suspend fun deleteChat(chatId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            db.collection("users").document(uid).collection("chatRefs").document(chatId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/chatRefs/$chatId")
            Result.failure(e)
        }
    }

    suspend fun markChatRead(chatId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            db.collection("users").document(uid).collection("chatRefs").document(chatId)
                .update(mapOf("unreadCount" to 0L, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/chatRefs/$chatId")
            Result.failure(e)
        }
    }

    /**
     * Marks a batch of incoming messages as READ and syncs the sender's inbox chatRef
     * so double blue ticks appear live both inside the chat room and on the chats list.
     */
    suspend fun markMessagesAsRead(
        chatId: String,
        messageIds: List<String>,
        senderChatRefUids: List<String> = emptyList()
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val distinctIds = messageIds.distinct().take(50)
        val distinctSenders = senderChatRefUids.distinct().filter { it.isNotBlank() && it != uid }.take(30)
        if (distinctIds.isEmpty() && distinctSenders.isEmpty()) return Result.success(Unit)

        return try {
            if (distinctIds.isNotEmpty()) {
                val batch = db.batch()
                val messagesRef = db.collection("chats").document(chatId).collection("messages")
                for (msgId in distinctIds) {
                    batch.update(
                        messagesRef.document(msgId),
                        mapOf(
                            "status" to "READ",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            for (senderUid in distinctSenders) {
                try {
                    db.collection("users").document(senderUid).collection("chatRefs").document(chatId)
                        .update(
                            mapOf(
                                "lastMessageStatus" to "READ",
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                } catch (_: Exception) {
                    // Best-effort inbox tick sync
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages")
            Result.failure(e)
        }
    }

    suspend fun setTypingStatus(chatId: String, typing: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        try {
            db.collection("chats").document(chatId).collection("members").document(uid)
                .update(mapOf("typing" to typing))
                .await()
        } catch (_: CancellationException) {
        } catch (_: Exception) {
        }
    }

    suspend fun setRecordingStatus(chatId: String, recording: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        try {
            db.collection("chats").document(chatId).collection("members").document(uid)
                .update(mapOf("recording" to recording))
                .await()
        } catch (_: CancellationException) {
        } catch (_: Exception) {
        }
    }

    suspend fun updateMyLocationLabel(locationLabel: String, activeChatId: String?) {
        val uid = auth.currentUser?.uid ?: return
        val clean = locationLabel.trim().take(80)
        try {
            db.collection("publicProfiles").document(uid)
                .update(
                    mapOf(
                        "locationLabel" to clean,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
        } catch (_: CancellationException) {
        } catch (_: Exception) {
        }
        if (!activeChatId.isNullOrBlank()) {
            try {
                db.collection("chats").document(activeChatId).collection("members").document(uid)
                    .update(mapOf("locationLabel" to clean))
                    .await()
            } catch (_: CancellationException) {
            } catch (_: Exception) {
            }
        }
    }

    // ---- 3. End-to-End Encrypted Messages ----

    fun observeMessages(
        chatId: String,
        chatRef: ChatRef?,
        currentUserId: String,
        livePeerPublicKey: String = "",
        memberPeerPublicKey: String = ""
    ): Flow<List<DecryptedMessage>> = flow {
        val path = "chats/$chatId/messages"
        val isDirect = (chatRef?.chatType == "DIRECT") || chatId.startsWith("dm_")
        var resolvedPeerKey = livePeerPublicKey.ifBlank { memberPeerPublicKey }.ifBlank { chatRef?.peerPublicKey.orEmpty() }
        if (isDirect && resolvedPeerKey.isBlank() && !chatRef?.peerUid.isNullOrBlank()) {
            resolvedPeerKey = try {
                db.collection("publicProfiles").document(chatRef!!.peerUid).get().await()
                    .getString("publicKey").orEmpty()
            } catch (_: Exception) {
                ""
            }
        } else if (!isDirect) {
            ensureGroupKeyLoaded(chatId, currentUserId)
        }
        var serverRefreshAttempted = false
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(200)
                .snapshots()
                .map { snap ->
                    val rawMessages = snap.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    var candidateKeys = buildCandidateKeys(
                        chatId = chatId,
                        chatRef = chatRef,
                        livePeerPublicKey = livePeerPublicKey.ifBlank { resolvedPeerKey },
                        memberPeerPublicKey = memberPeerPublicKey
                    )
                    var decoded = rawMessages.map { msg ->
                        val plain = when {
                            msg.deletedForAll && msg.viewedOnce -> "Viewed • Auto-deleted"
                            msg.deletedForAll -> "This message was deleted"
                            else -> crypto.decryptTextWithKeys(msg.ciphertext, msg.iv, candidateKeys)
                        }
                        val replyPlain = if (msg.replyToPreview.isNotBlank() && msg.replyToPreviewIv.isNotBlank()) {
                            crypto.decryptTextWithKeys(msg.replyToPreview, msg.replyToPreviewIv, candidateKeys)
                        } else ""
                        val mediaBytes = if (!msg.deletedForAll && msg.mediaCipher.isNotBlank() && msg.mediaIv.isNotBlank()) {
                            crypto.tryDecryptBytesWithKeys(msg.mediaCipher, msg.mediaIv, candidateKeys)
                        } else null
                        DecryptedMessage(
                            message = msg,
                            plainText = plain,
                            replyPlainText = replyPlain,
                            mediaBytes = mediaBytes
                        )
                    }
                    // If any direct message couldn't decrypt, fetch peer's latest server key once and retry
                    if (isDirect && !serverRefreshAttempted &&
                        decoded.any { !it.message.deletedForAll && it.plainText == E2eeCryptoManager.UNDECRYPTABLE_PLACEHOLDER }
                    ) {
                        serverRefreshAttempted = true
                        val peerUid = chatRef?.peerUid?.takeIf { it.isNotBlank() }
                            ?: rawMessages.firstOrNull { it.senderId.isNotBlank() && it.senderId != currentUserId }?.senderId.orEmpty()
                        if (peerUid.isNotBlank()) {
                            val freshServerKey = try {
                                db.collection("publicProfiles").document(peerUid)
                                    .get(com.google.firebase.firestore.Source.SERVER).await()
                                    .getString("publicKey").orEmpty()
                            } catch (_: Exception) {
                                ""
                            }
                            if (freshServerKey.isNotBlank() && freshServerKey != resolvedPeerKey) {
                                resolvedPeerKey = freshServerKey
                                candidateKeys = buildCandidateKeys(
                                    chatId = chatId,
                                    chatRef = chatRef,
                                    livePeerPublicKey = freshServerKey,
                                    memberPeerPublicKey = memberPeerPublicKey
                                )
                                if (chatRef != null && chatRef.peerPublicKey != freshServerKey) {
                                    try {
                                        db.collection("users").document(currentUserId)
                                            .collection("chatRefs").document(chatId)
                                            .update(mapOf("peerPublicKey" to freshServerKey.take(1024)))
                                            .await()
                                    } catch (_: Exception) {
                                    }
                                }
                                decoded = rawMessages.map { msg ->
                                    val plain = when {
                                        msg.deletedForAll && msg.viewedOnce -> "Viewed • Auto-deleted"
                                        msg.deletedForAll -> "This message was deleted"
                                        else -> crypto.decryptTextWithKeys(msg.ciphertext, msg.iv, candidateKeys)
                                    }
                                    val replyPlain = if (msg.replyToPreview.isNotBlank() && msg.replyToPreviewIv.isNotBlank()) {
                                        crypto.decryptTextWithKeys(msg.replyToPreview, msg.replyToPreviewIv, candidateKeys)
                                    } else ""
                                    val mediaBytes = if (!msg.deletedForAll && msg.mediaCipher.isNotBlank() && msg.mediaIv.isNotBlank()) {
                                        crypto.tryDecryptBytesWithKeys(msg.mediaCipher, msg.mediaIv, candidateKeys)
                                    } else null
                                    DecryptedMessage(
                                        message = msg,
                                        plainText = plain,
                                        replyPlainText = replyPlain,
                                        mediaBytes = mediaBytes
                                    )
                                }
                            }
                        }
                    }
                    decoded
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, currentUserId); throw error }
                .flowOn(Dispatchers.Default)
        )
    }

    suspend fun sendEncryptedMessage(
        chatId: String,
        chatRef: ChatRef,
        senderName: String,
        text: String,
        messageType: String = "TEXT",
        mediaBytes: ByteArray? = null,
        voiceDurationSec: Long = 0L,
        replyToId: String = "",
        replyToPlainText: String = "",
        memberUids: List<String> = emptyList(),
        viewOnce: Boolean = false,
        livePeerPublicKey: String = "",
        memberPeerPublicKey: String = ""
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val isDirect = chatRef.chatType == "DIRECT" || chatId.startsWith("dm_")
            val peerUid = chatRef.peerUid.ifBlank {
                if (isDirect) memberUids.firstOrNull { it.isNotBlank() && it != uid }.orEmpty() else ""
            }
            val key = if (isDirect) {
                var freshPeerKey = livePeerPublicKey.ifBlank { memberPeerPublicKey }.ifBlank { chatRef.peerPublicKey }
                if (peerUid.isNotBlank()) {
                    val serverKey = try {
                        db.collection("publicProfiles").document(peerUid)
                            .get(com.google.firebase.firestore.Source.SERVER).await()
                            .getString("publicKey").orEmpty()
                    } catch (_: Exception) {
                        try {
                            db.collection("publicProfiles").document(peerUid).get().await()
                                .getString("publicKey").orEmpty()
                        } catch (_: Exception) {
                            ""
                        }
                    }
                    if (serverKey.isNotBlank()) {
                        freshPeerKey = serverKey
                        if (chatRef.peerPublicKey != serverKey) {
                            try {
                                db.collection("users").document(uid).collection("chatRefs").document(chatId)
                                    .update(mapOf("peerPublicKey" to serverKey.take(1024)))
                                    .await()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
                crypto.deriveDirectKey(freshPeerKey, chatId)
            } else {
                ensureGroupKeyLoaded(chatId, uid) ?: crypto.deriveFallbackKey(chatId)
            }
            val bodyText = text.trim().ifEmpty {
                when (messageType) {
                    "IMAGE" -> "Photo"
                    "VOICE" -> "Voice message (${voiceDurationSec}s)"
                    "VIDEO" -> if (voiceDurationSec > 0L) "Video (${voiceDurationSec}s)" else "Video"
                    else -> ""
                }
            }.take(4000)
            require(bodyText.isNotEmpty()) { "Message cannot be empty" }

            val encBody = crypto.encryptText(bodyText, key)
            val msgId = "m_${UUID.randomUUID().toString().replace("-", "").take(18)}"
            val payload = buildMap<String, Any> {
                put("senderId", uid)
                put("senderName", senderName.take(80))
                put("messageType", messageType)
                put("ciphertext", encBody.ciphertext.take(16000))
                put("iv", encBody.iv)
                put("encryptionVersion", encBody.version)
                if (mediaBytes != null && mediaBytes.isNotEmpty()) {
                    put("mediaByteSize", mediaBytes.size.toLong())
                    if (mediaBytes.size <= INLINE_MEDIA_MAX_BYTES) {
                        val encMedia = crypto.encryptBytes(mediaBytes, key)
                        require(encMedia.ciphertext.length <= 890000) {
                            "Media file is too large for inline encrypted send"
                        }
                        put("mediaCipher", encMedia.ciphertext)
                        put("mediaIv", encMedia.iv)
                        put("mediaChunkCount", 0L)
                    } else {
                        val totalChunks = (mediaBytes.size + MEDIA_CHUNK_BYTES - 1) / MEDIA_CHUNK_BYTES
                        require(totalChunks <= MAX_MEDIA_CHUNKS) {
                            "File is too large (max 15 MB original quality)"
                        }
                        // Store chunks encrypted in subcollection; parent doc stays tiny
                        val chunksCol = db.collection("chats").document(chatId)
                            .collection("messages").document(msgId).collection("chunks")
                        // Parent message must exist before chunk creation satisfies security rules cleanly
                        put("mediaCipher", "")
                        put("mediaIv", "")
                        put("mediaChunkCount", totalChunks.toLong())
                        // Marker handled right after parent set() below
                    }
                }
                if (voiceDurationSec > 0L) {
                    put("voiceDurationSec", voiceDurationSec.coerceAtMost(3600L))
                }
                if (replyToId.isNotBlank() && replyToPlainText.isNotBlank()) {
                    val encReply = crypto.encryptText(replyToPlainText.take(160), key)
                    put("replyToId", replyToId)
                    put("replyToPreview", encReply.ciphertext)
                    put("replyToPreviewIv", encReply.iv)
                }
                put("status", "DELIVERED")
                put("starred", false)
                put("edited", false)
                put("deletedForAll", false)
                if (viewOnce && messageType != "SYSTEM") {
                    put("viewOnce", true)
                    put("viewedOnce", false)
                }
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            db.collection("chats").document(chatId).collection("messages").document(msgId)
                .set(payload).await()

            if (mediaBytes != null && mediaBytes.size > INLINE_MEDIA_MAX_BYTES) {
                val chunksCol = db.collection("chats").document(chatId)
                    .collection("messages").document(msgId).collection("chunks")
                val totalChunks = (mediaBytes.size + MEDIA_CHUNK_BYTES - 1) / MEDIA_CHUNK_BYTES
                for (i in 0 until totalChunks) {
                    val start = i * MEDIA_CHUNK_BYTES
                    val end = minOf(start + MEDIA_CHUNK_BYTES, mediaBytes.size)
                    val slice = mediaBytes.copyOfRange(start, end)
                    val encChunk = crypto.encryptBytes(slice, key)
                    chunksCol.document("c_$i").set(
                        mapOf(
                            "chunkIndex" to i.toLong(),
                            "ciphertext" to encChunk.ciphertext,
                            "iv" to encChunk.iv,
                            "senderId" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                cacheMediaBytes("msg_${chatId}_$msgId", mediaBytes)
            } else if (mediaBytes != null && mediaBytes.isNotEmpty()) {
                cacheMediaBytes("msg_${chatId}_$msgId", mediaBytes)
            }

            // Update chat timestamp
            db.collection("chats").document(chatId)
                .update(
                    mapOf(
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            // Fan-out encrypted preview to up to 30 member inbox refs (never leak view-once body in preview)
            val previewSource = if (viewOnce && messageType != "SYSTEM") {
                "1× View-once message"
            } else {
                bodyText.take(140)
            }
            val previewEnc = crypto.encryptText(previewSource, key)
            val targets = (memberUids + uid + listOfNotNull(chatRef.peerUid.takeIf { it.isNotBlank() }))
                .distinct()
                .take(30)
            for (targetUid in targets) {
                val updates = mutableMapOf<String, Any>(
                    "lastMessageCipher" to previewEnc.ciphertext.take(4000),
                    "lastMessageIv" to previewEnc.iv,
                    "lastMessageType" to messageType,
                    "lastMessageSenderId" to uid,
                    "lastMessageSenderName" to senderName.take(80),
                    "lastMessageStatus" to "DELIVERED",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (targetUid != uid) {
                    updates["unreadCount"] = FieldValue.increment(1L)
                }
                try {
                    db.collection("users").document(targetUid).collection("chatRefs").document(chatId)
                        .update(updates).await()
                } catch (_: Exception) {
                    // Best-effort fan-out for inbox badge
                }
            }

            val pushRecipients = targets.filter { it != uid }
            if (pushRecipients.isNotEmpty()) {
                val pushTitle = if (chatRef.chatType == "GROUP" && chatRef.title.isNotBlank()) {
                    "${chatRef.title} • ${senderName.ifBlank { "BaatCheet" }}"
                } else {
                    senderName.ifBlank { "BaatCheet" }
                }
                PushRelayClient.notifyMessageSent(
                    chatId = chatId,
                    recipientUids = pushRecipients,
                    title = pushTitle,
                    messageType = messageType,
                    viewOnce = viewOnce
                )
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats/$chatId/messages")
            Result.failure(e)
        }
    }

    suspend fun reactToMessage(chatId: String, messageId: String, emoji: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chatId).collection("messages").document(messageId)
                .update(
                    mapOf(
                        "reaction" to emoji.take(16),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun toggleStarMessage(chatId: String, messageId: String, starred: Boolean): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chatId).collection("messages").document(messageId)
                .update(mapOf("starred" to starred, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun editMessage(chatId: String, chatRef: ChatRef, messageId: String, newText: String): Result<Unit> {
        return try {
            requireUserId()
            val key = resolveKeyForChatRef(chatRef)
            val enc = crypto.encryptText(newText.trim().take(4000), key)
            db.collection("chats").document(chatId).collection("messages").document(messageId)
                .update(
                    mapOf(
                        "ciphertext" to enc.ciphertext,
                        "iv" to enc.iv,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForEveryone(chatId: String, messageId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chatId).collection("messages").document(messageId)
                .update(mapOf("deletedForAll" to true, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    /**
     * Permanently wipes a view-once message after the recipient opens/sees it.
     * Clears mediaCipher/mediaIv and overwrites ciphertext with an encrypted tombstone.
     */
    suspend fun consumeViewOnceMessage(chatId: String, chatRef: ChatRef, messageId: String): Result<Unit> {
        return try {
            requireUserId()
            val key = resolveKeyForChatRef(chatRef)
            val tombstone = crypto.encryptText("Viewed • Auto-deleted", key)
            // Delete any encrypted original-quality chunks before wiping parent message
            try {
                val chunks = db.collection("chats").document(chatId)
                    .collection("messages").document(messageId)
                    .collection("chunks").get().await()
                for (chunk in chunks.documents) {
                    try { chunk.reference.delete().await() } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            }
            evictMediaBytes("msg_${chatId}_$messageId", mediaDiskCacheDir)

            db.collection("chats").document(chatId).collection("messages").document(messageId)
                .update(
                    mapOf(
                        "ciphertext" to tombstone.ciphertext,
                        "iv" to tombstone.iv,
                        "mediaCipher" to "",
                        "mediaIv" to "",
                        "mediaChunkCount" to 0L,
                        "mediaByteSize" to 0L,
                        "deletedForAll" to true,
                        "viewedOnce" to true,
                        "status" to "READ",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            val ref = db.collection("chats").document(chatId).collection("messages").document(messageId).get().await()
            val senderUid = ref.getString("senderId").orEmpty()
            if (senderUid.isNotBlank() && senderUid != auth.currentUser?.uid) {
                try {
                    db.collection("users").document(senderUid).collection("chatRefs").document(chatId)
                        .update(
                            mapOf(
                                "lastMessageStatus" to "READ",
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                } catch (_: Exception) {
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun sendScreenshotAlert(
        chatId: String,
        chatRef: ChatRef,
        senderName: String,
        isViewOnce: Boolean,
        memberUids: List<String>
    ): Result<Unit> {
        val label = if (isViewOnce) {
            "📸 $senderName took a screenshot of a view-once message"
        } else {
            "📸 $senderName took a screenshot of this chat"
        }
        return sendEncryptedMessage(
            chatId = chatId,
            chatRef = chatRef,
            senderName = senderName,
            text = label,
            messageType = "SYSTEM",
            memberUids = memberUids,
            viewOnce = false
        )
    }

    // ---- 4. Status Updates (24h Stories) ----

    fun observeStatuses(currentUserId: String): Flow<List<StatusUpdate>> = flow {
        val path = "statuses"
        emitAll(
            db.collection("statuses")
                .limit(50)
                .snapshots()
                .map { snap ->
                    val nowMillis = System.currentTimeMillis()
                    snap.toObjects(StatusUpdate::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { (it.expiresAt?.toDate()?.time ?: Long.MAX_VALUE) > nowMillis }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, currentUserId); throw error }
        )
    }

    suspend fun postTextStatus(
        me: PublicProfile,
        text: String,
        bgColorHex: String
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val statusId = "st_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val expires = Timestamp(Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L))
            db.collection("statuses").document(statusId).set(
                mapOf(
                    "authorUid" to uid,
                    "authorName" to me.displayName.take(80),
                    "authorPhotoUrl" to me.photoUrl.take(MAX_AVATAR_URL_CHARS),
                    "contentType" to "TEXT",
                    "text" to text.trim().take(700),
                    "bgColorHex" to bgColorHex,
                    "viewerCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "expiresAt" to expires
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "statuses")
            Result.failure(e)
        }
    }

    suspend fun postImageStatus(
        me: PublicProfile,
        caption: String,
        imageBytes: ByteArray
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val statusId = "st_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val expires = Timestamp(Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L))
            require(imageBytes.isNotEmpty()) { "Selected image is empty" }

            if (imageBytes.size <= INLINE_MEDIA_MAX_BYTES) {
                val b64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
                require(b64.length <= 890000) { "Image is too large for inline status" }
                db.collection("statuses").document(statusId).set(
                    mapOf(
                        "authorUid" to uid,
                        "authorName" to me.displayName.take(80),
                        "authorPhotoUrl" to me.photoUrl.take(MAX_AVATAR_URL_CHARS),
                        "contentType" to "IMAGE",
                        "text" to caption.trim().take(700),
                        "bgColorHex" to "#0B141A",
                        "imageData" to b64,
                        "imageChunkCount" to 0L,
                        "imageByteSize" to imageBytes.size.toLong(),
                        "viewerCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "expiresAt" to expires
                    )
                ).await()
            } else {
                val totalChunks = (imageBytes.size + MEDIA_CHUNK_BYTES - 1) / MEDIA_CHUNK_BYTES
                require(totalChunks <= MAX_MEDIA_CHUNKS) {
                    "Status photo exceeds max size (15 MB original quality)"
                }
                val statusRef = db.collection("statuses").document(statusId)
                statusRef.set(
                    mapOf(
                        "authorUid" to uid,
                        "authorName" to me.displayName.take(80),
                        "authorPhotoUrl" to me.photoUrl.take(MAX_AVATAR_URL_CHARS),
                        "contentType" to "IMAGE",
                        "text" to caption.trim().take(700),
                        "bgColorHex" to "#0B141A",
                        "imageData" to "",
                        "imageChunkCount" to totalChunks.toLong(),
                        "imageByteSize" to imageBytes.size.toLong(),
                        "viewerCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "expiresAt" to expires
                    )
                ).await()
                val chunksCol = statusRef.collection("chunks")
                for (i in 0 until totalChunks) {
                    val start = i * MEDIA_CHUNK_BYTES
                    val end = minOf(start + MEDIA_CHUNK_BYTES, imageBytes.size)
                    val b64 = Base64.encodeToString(imageBytes.copyOfRange(start, end), Base64.NO_WRAP)
                    chunksCol.document("c_$i").set(
                        mapOf(
                            "chunkIndex" to i.toLong(),
                            "data" to b64,
                            "authorUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            cacheMediaBytes("status_$statusId", imageBytes)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "statuses")
            Result.failure(e)
        }
    }

    suspend fun loadMessageMediaBytes(
        chatId: String,
        chatRef: ChatRef?,
        message: ChatMessage,
        livePeerPublicKey: String = "",
        memberPeerPublicKey: String = ""
    ): ByteArray? = coroutineScope {
        if (message.deletedForAll) return@coroutineScope null
        val cacheKey = "msg_${chatId}_${message.id}"
        getCachedMediaBytes(cacheKey, mediaDiskCacheDir)?.let { return@coroutineScope it }
        inFlightMedia[cacheKey]?.let { existing ->
            return@coroutineScope try { existing.await() } catch (_: Exception) { null }
        }
        val deferred = async(Dispatchers.IO) {
            try {
                var keys = buildCandidateKeys(
                    chatId = chatId,
                    chatRef = chatRef,
                    livePeerPublicKey = livePeerPublicKey,
                    memberPeerPublicKey = memberPeerPublicKey
                )
                val result = when {
                    message.mediaCipher.isNotBlank() && message.mediaIv.isNotBlank() -> {
                        crypto.tryDecryptBytesWithKeys(message.mediaCipher, message.mediaIv, keys)
                    }
                    message.mediaChunkCount > 0L -> {
                        val total = message.mediaChunkCount.toInt().coerceIn(1, MAX_MEDIA_CHUNKS)
                        val chunksCol = db.collection("chats").document(chatId)
                            .collection("messages").document(message.id)
                            .collection("chunks")
                        // Parallel chunk fetch + parallel AES-GCM decrypt for 3x–6x faster load
                        val fetchedDocs = (0 until total).map { idx ->
                            async(Dispatchers.IO) {
                                try {
                                    idx to chunksCol.document("c_$idx").get().await()
                                } catch (_: Exception) {
                                    idx to null
                                }
                            }
                        }.awaitAll()

                        val allDocs = if (fetchedDocs.all { it.second != null && it.second!!.exists() }) {
                            fetchedDocs.sortedBy { it.first }.mapNotNull { it.second }
                        } else {
                            chunksCol.orderBy("chunkIndex", Query.Direction.ASCENDING)
                                .get().await().documents
                        }

                        var slices = allDocs.map { doc ->
                            async(Dispatchers.Default) {
                                val cipher = doc.getString("ciphertext").orEmpty()
                                val iv = doc.getString("iv").orEmpty()
                                if (cipher.isNotBlank() && iv.isNotBlank()) {
                                    crypto.tryDecryptBytesWithKeys(cipher, iv, keys)
                                } else null
                            }
                        }.awaitAll()

                        // One-shot server key refresh if decryption fails on a direct chat
                        if (slices.any { it == null } &&
                            ((chatRef?.chatType == "DIRECT") || chatId.startsWith("dm_"))
                        ) {
                            val peerUid = chatRef?.peerUid?.takeIf { it.isNotBlank() }
                                ?: message.senderId.takeIf { it.isNotBlank() && it != auth.currentUser?.uid }.orEmpty()
                            if (peerUid.isNotBlank()) {
                                val serverKey = try {
                                    db.collection("publicProfiles").document(peerUid)
                                        .get(com.google.firebase.firestore.Source.SERVER).await()
                                        .getString("publicKey").orEmpty()
                                } catch (_: Exception) {
                                    ""
                                }
                                if (serverKey.isNotBlank()) {
                                    keys = buildCandidateKeys(
                                        chatId = chatId,
                                        chatRef = chatRef,
                                        livePeerPublicKey = serverKey,
                                        memberPeerPublicKey = memberPeerPublicKey
                                    )
                                    slices = allDocs.map { doc ->
                                        async(Dispatchers.Default) {
                                            val cipher = doc.getString("ciphertext").orEmpty()
                                            val iv = doc.getString("iv").orEmpty()
                                            if (cipher.isNotBlank() && iv.isNotBlank()) {
                                                crypto.tryDecryptBytesWithKeys(cipher, iv, keys)
                                            } else null
                                        }
                                    }.awaitAll()
                                }
                            }
                        }

                        if (slices.any { it == null }) {
                            null
                        } else {
                            val totalBytes = slices.sumOf { it?.size ?: 0 }
                            val merged = ByteArray(totalBytes)
                            var offset = 0
                            for (slice in slices) {
                                if (slice != null) {
                                    System.arraycopy(slice, 0, merged, offset, slice.size)
                                    offset += slice.size
                                }
                            }
                            merged.takeIf { it.isNotEmpty() }
                        }
                    }
                    else -> null
                }
                if (result != null && result.isNotEmpty()) {
                    cacheMediaBytes(cacheKey, result, mediaDiskCacheDir)
                }
                result
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        inFlightMedia[cacheKey] = deferred
        try {
            deferred.await()
        } finally {
            inFlightMedia.remove(cacheKey, deferred)
        }
    }

    suspend fun loadStatusImageBytes(status: StatusUpdate): ByteArray? = coroutineScope {
        val cacheKey = "status_${status.id}"
        getCachedMediaBytes(cacheKey, mediaDiskCacheDir)?.let { return@coroutineScope it }
        inFlightMedia[cacheKey]?.let { existing ->
            return@coroutineScope try { existing.await() } catch (_: Exception) { null }
        }
        val deferred = async(Dispatchers.IO) {
            try {
                val result = when {
                    status.imageData.isNotBlank() -> {
                        Base64.decode(status.imageData, Base64.NO_WRAP)
                    }
                    status.imageChunkCount > 0L -> {
                        val total = status.imageChunkCount.toInt().coerceIn(1, MAX_MEDIA_CHUNKS)
                        val chunksCol = db.collection("statuses").document(status.id).collection("chunks")
                        val fetchedDocs = (0 until total).map { idx ->
                            async(Dispatchers.IO) {
                                try {
                                    idx to chunksCol.document("c_$idx").get().await()
                                } catch (_: Exception) {
                                    idx to null
                                }
                            }
                        }.awaitAll()
                        val allDocs = if (fetchedDocs.all { it.second != null && it.second!!.exists() }) {
                            fetchedDocs.sortedBy { it.first }.mapNotNull { it.second }
                        } else {
                            chunksCol.orderBy("chunkIndex", Query.Direction.ASCENDING)
                                .get().await().documents
                        }
                        val decodedSlices = allDocs.map { doc ->
                            async(Dispatchers.Default) {
                                val data = doc.getString("data").orEmpty()
                                if (data.isNotBlank()) Base64.decode(data, Base64.NO_WRAP) else null
                            }
                        }.awaitAll()
                        val totalBytes = decodedSlices.sumOf { it?.size ?: 0 }
                        val merged = ByteArray(totalBytes)
                        var offset = 0
                        for (slice in decodedSlices) {
                            if (slice != null) {
                                System.arraycopy(slice, 0, merged, offset, slice.size)
                                offset += slice.size
                            }
                        }
                        merged.takeIf { it.isNotEmpty() }
                    }
                    else -> null
                }
                if (result != null && result.isNotEmpty()) {
                    cacheMediaBytes(cacheKey, result, mediaDiskCacheDir)
                }
                result
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        inFlightMedia[cacheKey] = deferred
        try {
            deferred.await()
        } finally {
            inFlightMedia.remove(cacheKey, deferred)
        }
    }

    suspend fun markStatusViewed(
        statusId: String,
        viewerName: String,
        viewerPhotoUrl: String = ""
    ) {
        val uid = auth.currentUser?.uid ?: return
        try {
            val viewerRef = db.collection("statuses").document(statusId).collection("viewers").document(uid)
            if (!viewerRef.get().await().exists()) {
                val payload = buildMap<String, Any> {
                    put("uid", uid)
                    put("displayName", viewerName.ifBlank { "BaatCheet User" }.take(80))
                    if (viewerPhotoUrl.isNotBlank()) {
                        put("photoUrl", viewerPhotoUrl.take(MAX_AVATAR_URL_CHARS))
                    }
                    put("viewedAt", FieldValue.serverTimestamp())
                }
                viewerRef.set(payload).await()
                db.collection("statuses").document(statusId)
                    .update(mapOf("viewerCount" to FieldValue.increment(1L)))
                    .await()
            }
        } catch (_: CancellationException) {
        } catch (_: Exception) {
        }
    }

    fun observeStatusViewers(
        statusId: String,
        currentUserId: String
    ): Flow<List<StatusViewer>> = flow {
        val path = "statuses/$statusId/viewers"
        emitAll(
            db.collection("statuses").document(statusId).collection("viewers")
                .orderBy("viewedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StatusViewer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.viewedAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, currentUserId); throw error }
        )
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> {
        return try {
            requireUserId()
            try {
                val chunks = db.collection("statuses").document(statusId)
                    .collection("chunks").get().await()
                for (chunk in chunks.documents) {
                    try { chunk.reference.delete().await() } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            }
            try {
                val viewers = db.collection("statuses").document(statusId)
                    .collection("viewers").get().await()
                for (v in viewers.documents) {
                    try { v.reference.delete().await() } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            }
            evictMediaBytes("status_$statusId")
            db.collection("statuses").document(statusId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "statuses/$statusId")
            Result.failure(e)
        }
    }

    // ---- 5. Voice & Video Calls Signaling + History ----

    fun observeCalls(userId: String): Flow<List<CallLog>> = flow {
        val path = "calls"
        emitAll(
            db.collection("calls")
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    suspend fun startCall(
        me: PublicProfile,
        chatId: String,
        chatTitle: String,
        callType: String,
        participantUids: List<String>
    ): Result<CallLog> {
        return try {
            val uid = requireUserId()
            val callId = "call_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val participants = (listOf(uid) + participantUids).distinct().take(20)
            val payload = mapOf(
                "callerUid" to uid,
                "callerName" to me.displayName.take(80),
                "callerPhotoUrl" to me.photoUrl.take(MAX_AVATAR_URL_CHARS),
                "chatId" to chatId.take(128),
                "chatTitle" to chatTitle.take(100),
                "callType" to callType,
                "status" to "RINGING",
                "participantUids" to participants,
                "durationSeconds" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("calls").document(callId).set(payload).await()
            val callRecipients = participants.filter { it != uid }
            if (callRecipients.isNotEmpty()) {
                PushRelayClient.notifyCallStarted(
                    callId = callId,
                    chatId = chatId,
                    recipientUids = callRecipients,
                    callerName = me.displayName.ifBlank { "Incoming caller" },
                    callType = callType
                )
            }
            Result.success(
                CallLog(
                    id = callId,
                    callerUid = uid,
                    callerName = me.displayName,
                    callerPhotoUrl = me.photoUrl,
                    chatId = chatId,
                    chatTitle = chatTitle,
                    callType = callType,
                    status = "RINGING",
                    participantUids = participants,
                    durationSeconds = 0L,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "calls")
            Result.failure(e)
        }
    }

    suspend fun updateCallStatus(callId: String, status: String, durationSeconds: Long = 0L): Result<Unit> {
        return try {
            requireUserId()
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to status,
                        "durationSeconds" to durationSeconds.coerceIn(0L, 86400L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "calls/$callId")
            Result.failure(e)
        }
    }

    fun observeCall(callId: String, userId: String): Flow<CallLog?> = flow {
        val path = "calls/$callId"
        emitAll(
            db.collection("calls").document(callId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(CallLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logFlowError(error, OperationType.GET, path, userId); emit(null) }
        )
    }

    fun observeCallSignals(callId: String, userId: String): Flow<List<CallSignal>> = flow {
        val path = "calls/$callId/signals"
        emitAll(
            db.collection("calls").document(callId).collection("signals")
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallSignal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); emit(emptyList()) }
        )
    }

    suspend fun sendCallSignal(
        callId: String,
        participantUids: List<String>,
        signalType: String,
        fields: Map<String, Any>
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val participants = if (uid in participantUids) {
                participantUids.distinct().take(20)
            } else {
                (listOf(uid) + participantUids).distinct().take(20)
            }
            val signalId = "sig_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
            val payload = mutableMapOf<String, Any>(
                "senderUid" to uid,
                "signalType" to signalType,
                "participantUids" to participants,
                "createdAt" to FieldValue.serverTimestamp()
            )
            fields["sdp"]?.let { if (it is String && it.isNotEmpty()) payload["sdp"] = it.take(65000) }
            fields["sdpMid"]?.let { if (it is String) payload["sdpMid"] = it.take(128) }
            fields["sdpMLineIndex"]?.let { if (it is Number) payload["sdpMLineIndex"] = it.toInt().coerceIn(0, 64) }
            fields["candidate"]?.let { if (it is String && it.isNotEmpty()) payload["candidate"] = it.take(2048) }
            fields["videoEnabled"]?.let { if (it is Boolean) payload["videoEnabled"] = it }
            fields["audioEnabled"]?.let { if (it is Boolean) payload["audioEnabled"] = it }
            fields["qualityMode"]?.let { if (it is String) payload["qualityMode"] = it.take(24) }

            db.collection("calls").document(callId)
                .collection("signals").document(signalId)
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "calls/$callId/signals")
            Result.failure(e)
        }
    }

    suspend fun cleanupCallSignals(callId: String, userId: String) {
        try {
            val snap = db.collection("calls").document(callId)
                .collection("signals")
                .whereArrayContains("participantUids", userId)
                .get()
                .await()
            for (doc in snap.documents) {
                try {
                    doc.reference.delete().await()
                } catch (_: Exception) {}
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {}
    }

    /**
     * Searches recent decrypted message history across the user's own chats on Dispatchers.Default.
     * Respects privacy by skipping deleted and unopened view-once messages.
     */
    suspend fun searchMessageHistory(
        query: String,
        chatRefs: List<ChatRef>,
        maxChats: Int = 15,
        msgsPerChat: Long = 50L
    ): List<MessageSearchHit> {
        val needle = query.trim().lowercase()
        if (needle.length < 2 || chatRefs.isEmpty()) return emptyList()
        val uid = auth.currentUser?.uid ?: return emptyList()

        val hits = mutableListOf<MessageSearchHit>()
        for (ref in chatRefs.take(maxChats)) {
            if (ref.chatId.isBlank()) continue
            try {
                val snap = db.collection("chats").document(ref.chatId).collection("messages")
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(msgsPerChat)
                    .get()
                    .await()
                val msgs = snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val keys = buildCandidateKeys(chatId = ref.chatId, chatRef = ref)
                val matched = withContext(Dispatchers.Default) {
                    msgs.mapNotNull { msg ->
                        if (msg.deletedForAll || (msg.viewOnce && !msg.deletedForAll)) return@mapNotNull null
                        val plain = crypto.decryptTextWithKeys(msg.ciphertext, msg.iv, keys)
                        if (plain.isBlank() || plain == E2eeCryptoManager.UNDECRYPTABLE_PLACEHOLDER) return@mapNotNull null
                        if (plain.lowercase().contains(needle) || msg.senderName.lowercase().contains(needle)) {
                            MessageSearchHit(
                                chatId = ref.chatId,
                                chatTitle = ref.title,
                                chatPhotoUrl = ref.photoUrl,
                                isGroup = ref.chatType == "GROUP",
                                messageId = msg.id,
                                senderName = if (msg.senderId == uid) "You" else msg.senderName,
                                messageType = msg.messageType,
                                snippet = plain.take(120),
                                createdAt = msg.createdAt
                            )
                        } else null
                    }
                }
                hits.addAll(matched)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Skip individual inaccessible chat without breaking search
            }
        }
        return hits.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }.take(25)
    }

    private suspend fun ensureGroupKeyLoaded(chatId: String, currentUserId: String): SecretKey? {
        crypto.getCachedGroupKey(chatId)?.let { return it }
        return try {
            val memberSnap = db.collection("chats").document(chatId)
                .collection("members").document(currentUserId).get().await()
            val wrapped = memberSnap.getString("wrappedKey").orEmpty()
            if (wrapped.isNotBlank()) {
                crypto.unwrapGroupKey(wrapped, chatId)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildCandidateKeys(
        chatId: String,
        chatRef: ChatRef?,
        livePeerPublicKey: String = "",
        memberPeerPublicKey: String = ""
    ): List<SecretKey> {
        val isDirect = (chatRef?.chatType == "DIRECT") || chatId.startsWith("dm_")
        return if (isDirect) {
            crypto.deriveDirectCandidateKeys(
                peerPublicKeys = listOf(
                    livePeerPublicKey,
                    memberPeerPublicKey,
                    chatRef?.peerPublicKey.orEmpty()
                ),
                chatId = chatId
            )
        } else {
            val keys = mutableListOf<SecretKey>()
            crypto.getCachedGroupKey(chatId)?.let { keys.add(it) }
            keys.add(crypto.deriveFallbackKey(chatId))
            keys
        }
    }

    private fun resolveKeyForChatRef(ref: ChatRef): SecretKey {
        return if (ref.chatType == "DIRECT" || ref.chatId.startsWith("dm_")) {
            crypto.deriveDirectKey(ref.peerPublicKey, ref.chatId)
        } else {
            crypto.getCachedGroupKey(ref.chatId) ?: crypto.deriveFallbackKey(ref.chatId)
        }
    }

    private fun logFlowError(error: Throwable, op: OperationType, path: String, expectedUid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: (error as? Exception)
        if (toLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(toLog, op, path)
        }
    }

    // ---- 7. Live In-App Update Control (appConfig/version) ----

    fun observeAppUpdateConfig(userId: String): Flow<AppUpdateConfig?> = flow {
        val path = "appConfig/version"
        emitAll(
            db.collection("appConfig").document("version")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(AppUpdateConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logFlowError(error, OperationType.GET, path, userId)
                    emit(null)
                }
        )
    }

    suspend fun fetchAppUpdateConfig(): AppUpdateConfig? {
        return try {
            requireUserId()
            val snap = db.collection("appConfig").document("version").get().await()
            if (!snap.exists()) null
            else snap.toObject(AppUpdateConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun publishAppUpdateConfig(
        latestVersionCode: Int,
        latestVersionName: String,
        minSupportedVersionCode: Int,
        forceUpdate: Boolean,
        releaseNotes: String,
        downloadUrl: String
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val cleanLatest = latestVersionCode.coerceIn(1, 100_000)
            val cleanMin = minSupportedVersionCode.coerceIn(1, cleanLatest)
            val cleanUrl = downloadUrl.trim().take(500)
            if (cleanUrl.isNotEmpty() && !cleanUrl.startsWith("https://")) {
                return Result.failure(IllegalArgumentException("Download URL must start with https://"))
            }
            val cleanName = latestVersionName.trim().take(32)
            if (cleanName.isEmpty()) {
                return Result.failure(IllegalArgumentException("Enter a valid version name (e.g. 2.1)"))
            }
            val payload = mapOf(
                "latestVersionCode" to cleanLatest,
                "latestVersionName" to cleanName,
                "minSupportedVersionCode" to cleanMin,
                "forceUpdate" to forceUpdate,
                "releaseNotes" to releaseNotes.trim().take(600),
                "downloadUrl" to cleanUrl,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("appConfig").document("version").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "appConfig/version")
            Result.failure(e)
        }
    }

    // ---- 8. Live Push Relay Config (appConfig/push — owner-write only, HTTPS URL only) ----

    fun observePushRelayConfig(userId: String): Flow<PushRelayConfig> = flow {
        val path = "appConfig/push"
        emitAll(
            db.collection("appConfig").document("push")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) {
                        PushRelayConfig()
                    } else {
                        val url = snap.getString("workerUrl").orEmpty().trim()
                        if (url.isBlank()) {
                            PushRelayConfig()
                        } else {
                            PushRelayConfig(
                                workerUrl = url,
                                enabled = snap.getBoolean("enabled") ?: true
                            )
                        }
                    }
                }
                .catch { error ->
                    logFlowError(error, OperationType.GET, path, userId)
                    emit(PushRelayConfig())
                }
        )
    }

    suspend fun savePushRelayConfig(workerUrl: String, enabled: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val trimmed = workerUrl.trim().trimEnd('/').take(300)
            if (trimmed.isNotEmpty() && !trimmed.startsWith("https://")) {
                return Result.failure(IllegalArgumentException("Worker URL must start with https://"))
            }
            if (enabled && trimmed.isEmpty()) {
                return Result.failure(IllegalArgumentException("Enter your Cloudflare Worker URL first"))
            }
            val payload = mapOf(
                "workerUrl" to trimmed,
                "enabled" to enabled,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("appConfig").document("push").set(payload).await()
            PushRelayClient.updateConfig(trimmed, enabled)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "appConfig/push")
            Result.failure(e)
        }
    }

    companion object {
        const val MAX_AVATAR_URL_CHARS = 95_000
        const val INLINE_MEDIA_MAX_BYTES = 520_000
        const val MEDIA_CHUNK_BYTES = 520_000
        const val MAX_MEDIA_CHUNKS = 32 // ~16 MB original uncompressed
        private val USERNAME_REGEX = Regex("^[a-z0-9_]{3,24}$")

        private const val MAX_DISK_MEDIA_CACHE_BYTES = 120L * 1024L * 1024L
        private val inFlightMedia = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<ByteArray?>>()
        private val mediaCacheLock = Any()
        private val mediaCache = object : LinkedHashMap<String, ByteArray>(20, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean {
                return size > 18
            }
        }

        private fun safeDiskFile(dir: java.io.File, key: String): java.io.File {
            if (!dir.exists()) dir.mkdirs()
            val safe = key.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(120)
            return java.io.File(dir, "$safe.bin")
        }

        private fun cacheMediaBytes(key: String, bytes: ByteArray, diskDir: java.io.File? = null) {
            synchronized(mediaCacheLock) { mediaCache[key] = bytes }
            if (diskDir != null && bytes.isNotEmpty()) {
                try {
                    val file = safeDiskFile(diskDir, key)
                    file.writeBytes(bytes)
                    trimDiskCache(diskDir)
                } catch (_: Exception) {
                }
            }
        }

        private fun getCachedMediaBytes(key: String, diskDir: java.io.File? = null): ByteArray? {
            synchronized(mediaCacheLock) { mediaCache[key] }?.let { return it }
            if (diskDir != null) {
                try {
                    val file = safeDiskFile(diskDir, key)
                    if (file.exists() && file.length() > 0L) {
                        val bytes = file.readBytes()
                        file.setLastModified(System.currentTimeMillis())
                        synchronized(mediaCacheLock) { mediaCache[key] = bytes }
                        return bytes
                    }
                } catch (_: Exception) {
                }
            }
            return null
        }

        private fun evictMediaBytes(key: String, diskDir: java.io.File? = null) {
            synchronized(mediaCacheLock) { mediaCache.remove(key) }
            if (diskDir != null) {
                try {
                    val file = safeDiskFile(diskDir, key)
                    if (file.exists()) file.delete()
                } catch (_: Exception) {
                }
            }
        }

        private fun trimDiskCache(diskDir: java.io.File) {
            try {
                val files = diskDir.listFiles() ?: return
                var total = files.sumOf { it.length() }
                if (total <= MAX_DISK_MEDIA_CACHE_BYTES) return
                for (f in files.sortedBy { it.lastModified() }) {
                    if (total <= (MAX_DISK_MEDIA_CACHE_BYTES * 0.75).toLong()) break
                    val sz = f.length()
                    if (f.delete()) total -= sz
                }
            } catch (_: Exception) {
            }
        }

        fun normalizeUsername(raw: String): String =
            raw.trim().removePrefix("@").lowercase()

        fun isValidUsernameFormat(username: String): Boolean =
            USERNAME_REGEX.matches(username)

        fun validateUsername(raw: String): String? {
            val u = normalizeUsername(raw)
            return when {
                u.isEmpty() -> "Enter a username"
                u.length < 3 -> "Use at least 3 characters"
                u.length > 24 -> "Maximum 24 characters allowed"
                !USERNAME_REGEX.matches(u) -> "Only lowercase letters, numbers & _ allowed"
                else -> null
            }
        }

        fun suggestUsername(displayName: String?, email: String?): String {
            val seed = email?.substringBefore("@")
                ?: displayName
                ?: "user"
            val cleaned = seed.lowercase()
                .replace(Regex("[^a-z0-9_]"), "_")
                .replace(Regex("_+"), "_")
                .trim('_')
                .take(20)
            return if (cleaned.length >= 3) cleaned else "${cleaned}_chat"
        }
    }
}

data class PushRelayConfig(
    val workerUrl: String = PushRelayClient.DEFAULT_WORKER_URL,
    val enabled: Boolean = true
)
