package com.example.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stockage chiffré local de la session Supabase Auth (access_token + refresh_token).
 * Utilise Android Keystore (AES-256-GCM) sur appareil Android — aucun jeton en clair sur disque.
 * En environnement JVM sans AndroidKeyStore (tests unitaires Robolectric), utilise un stockage mémoire isolé.
 */
class AuthSessionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val inMemoryFallback = ConcurrentHashMap<String, String>()

    private val keystoreAvailable: Boolean by lazy {
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun saveSession(session: AuthSession) {
        val json = encodeSession(session)
        if (!keystoreAvailable) {
            // Environnement de test JVM uniquement : pas d'écriture en clair dans SharedPreferences
            inMemoryFallback[KEY_SESSION_BLOB] = json
            return
        }
        val encrypted = encryptWithKeystore(json.toByteArray(Charsets.UTF_8)) ?: return
        prefs.edit().putString(KEY_SESSION_BLOB, encrypted).apply()
    }

    @Synchronized
    fun loadSession(): AuthSession? {
        if (!keystoreAvailable) {
            val raw = inMemoryFallback[KEY_SESSION_BLOB] ?: return null
            return decodeSession(raw)
        }
        val encrypted = prefs.getString(KEY_SESSION_BLOB, null) ?: return null
        val decrypted = decryptWithKeystore(encrypted)
        if (decrypted == null) {
            // Données corrompues ou clé invalidée : on purge proprement pour forcer une reconnexion saine
            clearSession()
            return null
        }
        return decodeSession(String(decrypted, Charsets.UTF_8))
    }

    @Synchronized
    fun clearSession() {
        inMemoryFallback.remove(KEY_SESSION_BLOB)
        prefs.edit().remove(KEY_SESSION_BLOB).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptWithKeystore(plaintext: ByteArray): String? {
        return runCatching {
            val key = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext)
            val combined = ByteArray(1 + iv.size + ciphertext.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun decryptWithKeystore(encoded: String): ByteArray? {
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivSize = combined[0].toInt() and 0xFF
            if (ivSize < 12 || combined.size <= 1 + ivSize) return null
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val ciphertext = combined.copyOfRange(1 + ivSize, combined.size)
            val key = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            cipher.doFinal(ciphertext)
        }.getOrNull()
    }

    internal companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "geohunt_auth_session_aes256_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val PREFS_NAME = "manhunt_auth_secure"
        private const val KEY_SESSION_BLOB = "session_v1_enc"

        fun encodeSession(session: AuthSession): String {
            return JSONObject().apply {
                put("access_token", session.accessToken)
                put("refresh_token", session.refreshToken)
                put("expires_at", session.expiresAtEpochSec)
                put("user_id", session.userId)
                put("email", session.email)
                put("email_confirmed", session.emailConfirmed)
                put("callsign", session.callsign ?: JSONObject.NULL)
                put("is_anonymous", session.isAnonymous)
                put("pending_email", session.pendingEmail ?: JSONObject.NULL)
            }.toString()
        }

        fun decodeSession(json: String): AuthSession? {
            return runCatching {
                val obj = JSONObject(json)
                val accessToken = obj.optString("access_token", "").trim()
                val refreshToken = obj.optString("refresh_token", "").trim()
                val userId = obj.optString("user_id", "").trim()
                val email = obj.optString("email", "").trim()
                val isAnonymous = obj.optBoolean("is_anonymous", email.isBlank())
                val expiresAt = obj.optLong("expires_at", 0L)
                if (accessToken.isBlank() || refreshToken.isBlank() || userId.isBlank()) {
                    return null
                }
                if (!isAnonymous && email.isBlank()) {
                    return null
                }
                val callsign = if (obj.isNull("callsign")) null else obj.optString("callsign", "").ifBlank { null }
                val pendingEmail = if (obj.isNull("pending_email")) null else obj.optString("pending_email", "").ifBlank { null }
                AuthSession(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtEpochSec = expiresAt,
                    userId = userId,
                    email = email,
                    emailConfirmed = obj.optBoolean("email_confirmed", false),
                    callsign = callsign,
                    isAnonymous = isAnonymous,
                    pendingEmail = pendingEmail
                )
            }.getOrNull()
        }
    }
}
