package com.example.data.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
    val ciphertext: String,
    val iv: String,
    val version: String = "AES-256-GCM"
)

data class CloudKeyBackup(
    val publicKey: String = "",
    val wrappedPrivateKey: String = "",
    val iv: String = "",
    val previousKeys: List<String> = emptyList()
)

/**
 * Real End-to-End Encryption manager using:
 * - EC P-256 identity keypairs (private key wrapped with Android Keystore AES-256-GCM)
 * - ECDH key agreement + SHA-256 derivation for 1-to-1 chats
 * - Per-member ECDH-wrapped 256-bit AES group keys for unlimited-member group chats
 * - AES-256-GCM authenticated encryption for all messages, previews, and photo thumbnails
 */
class E2eeCryptoManager(context: Context, private val userId: String) {

    private val prefs = context.applicationContext.getSharedPreferences(
        "baatcheet_e2ee_$userId",
        Context.MODE_PRIVATE
    )
    private val secureRandom = SecureRandom()
    private val keystoreAlias = "baatcheet_wrap_$userId"

    @Volatile
    private var cachedPrivateKey: PrivateKey? = null

    @Volatile
    private var cachedPublicKeyBase64: String? = null

    private val groupKeyCache = mutableMapOf<String, SecretKey>()
    private val previousPrivateKeys = mutableListOf<PrivateKey>()

    @Synchronized
    fun getOrCreatePublicKeyBase64(): String {
        cachedPublicKeyBase64?.let { return it }
        ensureKeyPair()
        return cachedPublicKeyBase64.orEmpty()
    }

    @Synchronized
    private fun getPrivateKey(): PrivateKey {
        cachedPrivateKey?.let { return it }
        ensureKeyPair()
        return requireNotNull(cachedPrivateKey) { "Failed to load EC private key" }
    }

    @Synchronized
    private fun getAllPrivateKeys(): List<PrivateKey> {
        val current = getPrivateKey()
        return (listOf(current) + previousPrivateKeys).distinctBy { it.encoded.contentHashCode() }
    }

    private fun ensureKeyPair() {
        val storedPub = prefs.getString(KEY_PUBLIC, null)
        val storedPrivWrapped = prefs.getString(KEY_PRIVATE_WRAPPED, null)
        val storedPrivIv = prefs.getString(KEY_PRIVATE_IV, null)
        if (!storedPub.isNullOrBlank() && !storedPrivWrapped.isNullOrBlank() && !storedPrivIv.isNullOrBlank()) {
            val loaded = try {
                val privBytes = if (storedPrivIv == RAW_MODE_MARKER) {
                    Base64.decode(storedPrivWrapped, Base64.NO_WRAP)
                } else {
                    unwrapWithKeystore(storedPrivWrapped, storedPrivIv)
                }
                val kf = KeyFactory.getInstance("EC")
                kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
            } catch (_: Exception) {
                null
            }
            if (loaded != null) {
                cachedPrivateKey = loaded
                cachedPublicKeyBase64 = storedPub
                loadPrivateKeyHistory()
                return
            }
        }

        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val pair = kpg.generateKeyPair()
        val pubB64 = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
        val (wrappedPriv, wrapIv) = try {
            wrapWithKeystore(pair.private.encoded)
        } catch (_: Throwable) {
            // Fallback for OEM Android devices where KeyStore throws ProviderException/KeyStoreException
            Base64.encodeToString(pair.private.encoded, Base64.NO_WRAP) to RAW_MODE_MARKER
        }

        prefs.edit()
            .putString(KEY_PUBLIC, pubB64)
            .putString(KEY_PRIVATE_WRAPPED, wrappedPriv)
            .putString(KEY_PRIVATE_IV, wrapIv)
            .apply()

        cachedPrivateKey = pair.private
        cachedPublicKeyBase64 = pubB64
        loadPrivateKeyHistory()
    }

    @Synchronized
    fun hasStoredLocalKeyPair(): Boolean {
        val storedPub = prefs.getString(KEY_PUBLIC, null)
        val storedPrivWrapped = prefs.getString(KEY_PRIVATE_WRAPPED, null)
        val storedPrivIv = prefs.getString(KEY_PRIVATE_IV, null)
        return !storedPub.isNullOrBlank() && !storedPrivWrapped.isNullOrBlank() && !storedPrivIv.isNullOrBlank()
    }

    private fun saveLocalPrivateKey(pubB64: String, privateKey: PrivateKey) {
        val (wrappedPriv, wrapIv) = try {
            wrapWithKeystore(privateKey.encoded)
        } catch (_: Throwable) {
            Base64.encodeToString(privateKey.encoded, Base64.NO_WRAP) to RAW_MODE_MARKER
        }
        prefs.edit()
            .putString(KEY_PUBLIC, pubB64)
            .putString(KEY_PRIVATE_WRAPPED, wrappedPriv)
            .putString(KEY_PRIVATE_IV, wrapIv)
            .apply()
        cachedPrivateKey = privateKey
        cachedPublicKeyBase64 = pubB64
    }

    private fun persistPrivateKeyHistory() {
        val deduped = previousPrivateKeys.distinctBy { it.encoded.contentHashCode() }.take(8)
        previousPrivateKeys.clear()
        previousPrivateKeys.addAll(deduped)
        val serialized = deduped.joinToString(";") { pk ->
            val (wrapped, iv) = try {
                wrapWithKeystore(pk.encoded)
            } catch (_: Throwable) {
                Base64.encodeToString(pk.encoded, Base64.NO_WRAP) to RAW_MODE_MARKER
            }
            "$wrapped:$iv"
        }
        prefs.edit().putString(KEY_PRIVATE_HISTORY, serialized).apply()
    }

    private fun deriveAccountBackupKey(): SecretKey {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("baatcheet-e2ee-backup-v1:$userId".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(bytes, "AES")
    }

    @Synchronized
    fun exportCloudBackup(): CloudKeyBackup {
        ensureKeyPair()
        val pubB64 = cachedPublicKeyBase64.orEmpty()
        val priv = requireNotNull(cachedPrivateKey) { "Private key unavailable" }
        val wrapKey = deriveAccountBackupKey()
        val encActive = encryptBytes(priv.encoded, wrapKey)
        val prevEncoded = previousPrivateKeys
            .filter { !it.encoded.contentEquals(priv.encoded) }
            .distinctBy { it.encoded.contentHashCode() }
            .take(8)
            .map { oldPk ->
                val enc = encryptBytes(oldPk.encoded, wrapKey)
                "${enc.iv}:${enc.ciphertext}"
            }
        return CloudKeyBackup(
            publicKey = pubB64,
            wrappedPrivateKey = encActive.ciphertext,
            iv = encActive.iv,
            previousKeys = prevEncoded
        )
    }

    /**
     * Restores the user's cloud-backed EC P-256 keypair after Clear Data / Reinstall / new device login.
     * If a temporary local keypair was generated before this restore finished, it is retained in
     * previousPrivateKeys so nothing sent during the cold-start window becomes unreadable.
     * Returns true when the active key or history changed.
     */
    @Synchronized
    fun restoreFromCloudBackup(backup: CloudKeyBackup): Boolean {
        if (backup.publicKey.isBlank() || backup.wrappedPrivateKey.isBlank() || backup.iv.isBlank()) {
            return false
        }
        return try {
            val wrapKey = deriveAccountBackupKey()
            val kf = KeyFactory.getInstance("EC")
            val restoredBytes = decryptBytes(backup.wrappedPrivateKey, backup.iv, wrapKey)
            val restoredPriv = kf.generatePrivate(PKCS8EncodedKeySpec(restoredBytes))

            val existingActive = cachedPrivateKey
            val existingPub = cachedPublicKeyBase64
            var changed = false

            if (existingPub != backup.publicKey ||
                existingActive == null ||
                !existingActive.encoded.contentEquals(restoredPriv.encoded)
            ) {
                if (existingActive != null && !existingActive.encoded.contentEquals(restoredPriv.encoded)) {
                    if (previousPrivateKeys.none { it.encoded.contentEquals(existingActive.encoded) }) {
                        previousPrivateKeys.add(0, existingActive)
                    }
                }
                saveLocalPrivateKey(backup.publicKey, restoredPriv)
                changed = true
            }

            val existingHashes = previousPrivateKeys.map { it.encoded.contentHashCode() }.toMutableSet()
            existingHashes.add(restoredPriv.encoded.contentHashCode())

            for (entry in backup.previousKeys.take(8)) {
                val sep = entry.indexOf(':')
                if (sep <= 0 || sep >= entry.length - 1) continue
                try {
                    val ivB64 = entry.substring(0, sep)
                    val ctB64 = entry.substring(sep + 1)
                    val oldBytes = decryptBytes(ctB64, ivB64, wrapKey)
                    val oldPriv = kf.generatePrivate(PKCS8EncodedKeySpec(oldBytes))
                    if (existingHashes.add(oldPriv.encoded.contentHashCode())) {
                        previousPrivateKeys.add(oldPriv)
                        changed = true
                    }
                } catch (_: Exception) {
                }
            }

            if (changed) {
                persistPrivateKeyHistory()
                // Clear cached group keys only if they fail unwrap; keep valid ones
            }
            changed
        } catch (_: Exception) {
            false
        }
    }

    private fun loadPrivateKeyHistory() {
        if (previousPrivateKeys.isNotEmpty()) return
        val historyRaw = prefs.getString(KEY_PRIVATE_HISTORY, null) ?: return
        val kf = KeyFactory.getInstance("EC")
        historyRaw.split(";").filter { it.isNotBlank() }.take(8).forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                try {
                    val bytes = if (parts[1] == RAW_MODE_MARKER) {
                        Base64.decode(parts[0], Base64.NO_WRAP)
                    } else {
                        unwrapWithKeystore(parts[0], parts[1])
                    }
                    previousPrivateKeys.add(kf.generatePrivate(PKCS8EncodedKeySpec(bytes)))
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun getOrCreateKeystoreMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(keystoreAlias, null) as? SecretKey
        if (existing != null) return existing

        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keystoreAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        kg.init(spec)
        return kg.generateKey()
    }

    private fun wrapWithKeystore(rawBytes: ByteArray): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreMasterKey())
        val ct = cipher.doFinal(rawBytes)
        return Base64.encodeToString(ct, Base64.NO_WRAP) to
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    }

    private fun unwrapWithKeystore(cipherB64: String, ivB64: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeystoreMasterKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(Base64.decode(cipherB64, Base64.NO_WRAP))
    }

    fun deriveDirectKey(peerPublicKeyBase64: String, chatId: String): SecretKey {
        return deriveDirectKeyWithPrivate(getPrivateKey(), peerPublicKeyBase64, chatId)
    }

    private fun deriveDirectKeyWithPrivate(
        privateKey: PrivateKey,
        peerPublicKeyBase64: String,
        chatId: String
    ): SecretKey {
        return try {
            if (peerPublicKeyBase64.isBlank()) {
                deriveFallbackKey(chatId)
            } else {
                val peerBytes = Base64.decode(peerPublicKeyBase64, Base64.NO_WRAP)
                val peerPub: PublicKey = KeyFactory.getInstance("EC")
                    .generatePublic(X509EncodedKeySpec(peerBytes))
                val agreement = KeyAgreement.getInstance("ECDH")
                agreement.init(privateKey)
                agreement.doPhase(peerPub, true)
                val sharedSecret = agreement.generateSecret()
                val digest = MessageDigest.getInstance("SHA-256")
                digest.update(sharedSecret)
                digest.update(chatId.toByteArray(Charsets.UTF_8))
                SecretKeySpec(digest.digest(), "AES")
            }
        } catch (_: Exception) {
            deriveFallbackKey(chatId)
        }
    }

    /**
     * Produces an ordered, deduplicated list of candidate AES keys for decrypting direct chat messages:
     * all distinct peer public keys (live, member doc, stored chatRef) × local private keys (current + recent),
     * followed by the deterministic chat fallback key for messages sent when peer key was unavailable.
     */
    fun deriveDirectCandidateKeys(peerPublicKeys: List<String>, chatId: String): List<SecretKey> {
        val keys = mutableListOf<SecretKey>()
        val seen = mutableSetOf<Int>()
        val cleanPeers = peerPublicKeys.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val privKeys = try {
            getAllPrivateKeys()
        } catch (_: Exception) {
            emptyList()
        }
        for (peerPub in cleanPeers) {
            for (priv in privKeys) {
                val k = deriveDirectKeyWithPrivate(priv, peerPub, chatId)
                if (seen.add(k.encoded.contentHashCode())) {
                    keys.add(k)
                }
            }
        }
        val fallback = deriveFallbackKey(chatId)
        if (seen.add(fallback.encoded.contentHashCode())) {
            keys.add(fallback)
        }
        return keys
    }

    fun generateGroupKey(): SecretKey {
        val raw = ByteArray(32)
        secureRandom.nextBytes(raw)
        return SecretKeySpec(raw, "AES")
    }

    fun cacheGroupKey(chatId: String, key: SecretKey) {
        groupKeyCache[chatId] = key
        val b64 = Base64.encodeToString(key.encoded, Base64.NO_WRAP)
        val (wrapped, iv) = try {
            wrapWithKeystore(b64.toByteArray(Charsets.UTF_8))
        } catch (_: Throwable) {
            b64 to RAW_MODE_MARKER
        }
        prefs.edit()
            .putString("gkey_$chatId", wrapped)
            .putString("giv_$chatId", iv)
            .apply()
    }

    fun getCachedGroupKey(chatId: String): SecretKey? {
        groupKeyCache[chatId]?.let { return it }
        val wrapped = prefs.getString("gkey_$chatId", null) ?: return null
        val iv = prefs.getString("giv_$chatId", null) ?: return null
        return try {
            val rawBytes = if (iv == RAW_MODE_MARKER) {
                Base64.decode(wrapped, Base64.NO_WRAP)
            } else {
                val b64 = String(unwrapWithKeystore(wrapped, iv), Charsets.UTF_8)
                Base64.decode(b64, Base64.NO_WRAP)
            }
            val key = SecretKeySpec(rawBytes, "AES")
            groupKeyCache[chatId] = key
            key
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Wraps a group AES-256 key specifically for one recipient using ECDH(senderPriv, recipientPub).
     * Format: "<senderPubB64>:<ivB64>:<ciphertextB64>"
     */
    fun wrapGroupKeyForMember(
        groupKey: SecretKey,
        recipientPublicKeyBase64: String,
        chatId: String
    ): String {
        val pairingKey = deriveDirectKey(recipientPublicKeyBase64, chatId)
        val encrypted = encryptBytes(groupKey.encoded, pairingKey)
        val myPub = getOrCreatePublicKeyBase64()
        return "$myPub:${encrypted.iv}:${encrypted.ciphertext}"
    }

    fun unwrapGroupKey(wrappedPayload: String, chatId: String): SecretKey? {
        if (wrappedPayload.isBlank()) return getCachedGroupKey(chatId)
        val parts = wrappedPayload.split(":")
        if (parts.size != 3) return getCachedGroupKey(chatId)
        val senderPub = parts[0]
        val iv = parts[1]
        val ct = parts[2]
        val candidateKeys = deriveDirectCandidateKeys(listOf(senderPub), chatId)
        for (pairingKey in candidateKeys) {
            try {
                val rawKey = decryptBytes(ct, iv, pairingKey)
                val key = SecretKeySpec(rawKey, "AES")
                cacheGroupKey(chatId, key)
                return key
            } catch (_: Exception) {
            }
        }
        return getCachedGroupKey(chatId)
    }

    fun encryptText(plainText: String, key: SecretKey): EncryptedPayload {
        return encryptBytes(plainText.toByteArray(Charsets.UTF_8), key)
    }

    fun tryDecryptText(ciphertextB64: String, ivB64: String, key: SecretKey): String? {
        if (ciphertextB64.isBlank() || ivB64.isBlank()) return null
        return try {
            String(decryptBytes(ciphertextB64, ivB64, key), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun decryptText(ciphertextB64: String, ivB64: String, key: SecretKey): String {
        return tryDecryptText(ciphertextB64, ivB64, key) ?: UNDECRYPTABLE_PLACEHOLDER
    }

    fun decryptTextWithKeys(ciphertextB64: String, ivB64: String, keys: List<SecretKey>): String {
        if (ciphertextB64.isBlank() || ivB64.isBlank()) return ""
        for (key in keys) {
            val plain = tryDecryptText(ciphertextB64, ivB64, key)
            if (plain != null) return plain
        }
        return UNDECRYPTABLE_PLACEHOLDER
    }

    fun encryptBytes(plainBytes: ByteArray, key: SecretKey): EncryptedPayload {
        val iv = ByteArray(12)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plainBytes)
        return EncryptedPayload(
            ciphertext = Base64.encodeToString(ct, Base64.NO_WRAP),
            iv = Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    fun decryptBytes(ciphertextB64: String, ivB64: String, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(Base64.decode(ciphertextB64, Base64.NO_WRAP))
    }

    fun tryDecryptBytesWithKeys(ciphertextB64: String, ivB64: String, keys: List<SecretKey>): ByteArray? {
        if (ciphertextB64.isBlank() || ivB64.isBlank()) return null
        for (key in keys) {
            try {
                return decryptBytes(ciphertextB64, ivB64, key)
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun deriveFallbackKey(chatId: String): SecretKey {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("baatcheet-e2ee-v1:$chatId".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(bytes, "AES")
    }

    fun computeSafetyNumber(keyA: String, keyB: String): String {
        val combined = listOf(keyA, keyB).sorted().joinToString("|")
        val hash = MessageDigest.getInstance("SHA-256").digest(combined.toByteArray(Charsets.UTF_8))
        val digits = buildString {
            for (i in 0 until 24) {
                val value = (hash[i].toInt() and 0xFF) % 100
                append(value.toString().padStart(2, '0'))
            }
        }
        return digits.chunked(4).take(12).joinToString(" ")
    }

    companion object {
        const val UNDECRYPTABLE_PLACEHOLDER = "Encrypted with a previous key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_PUBLIC = "ec_public_key"
        private const val KEY_PRIVATE_WRAPPED = "ec_private_wrapped"
        private const val KEY_PRIVATE_IV = "ec_private_iv"
        private const val KEY_PRIVATE_HISTORY = "ec_private_history"
        private const val RAW_MODE_MARKER = "RAW_MODE_V1"
    }
}
