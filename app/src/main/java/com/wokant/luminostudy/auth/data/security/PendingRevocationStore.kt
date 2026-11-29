package com.wokant.luminostudy.auth.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** A separate encrypted store for revocation-only credentials; never exposed to auth interceptors. */
interface PendingRevocationStore {
    fun enqueue(refreshToken: String, nowMillis: Long = System.currentTimeMillis()): Boolean
    fun pending(nowMillis: Long = System.currentTimeMillis()): List<String>
    fun remove(refreshToken: String)
}

@Singleton
class EncryptedPendingRevocationStore @Inject constructor(
    @ApplicationContext context: Context
) : PendingRevocationStore {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    override fun enqueue(refreshToken: String, nowMillis: Long): Boolean {
        require(refreshToken.isNotBlank())
        val entries = readEntries().filter { it.isFreshAt(nowMillis) }
        val tokenDigest = digest(refreshToken)
        if (entries.any { digest(it.token) == tokenDigest }) return true
        if (entries.size >= MAX_ENTRIES) {
            if (entries.size != readEntries().size) writeEntries(entries)
            return false
        }
        writeEntries(entries + PendingToken(nowMillis, refreshToken))
        return true
    }

    @Synchronized
    override fun pending(nowMillis: Long): List<String> {
        val persisted = readEntries()
        val valid = persisted.filter { it.isFreshAt(nowMillis) }
            .takeLast(MAX_ENTRIES)
        if (valid.size != persisted.size) writeEntries(valid)
        return valid.map(PendingToken::token)
    }

    @Synchronized
    override fun remove(refreshToken: String) {
        val tokenDigest = digest(refreshToken)
        writeEntries(readEntries().filterNot { digest(it.token) == tokenDigest })
    }

    private fun readEntries(): List<PendingToken> {
        val value = preferences.getString(DATA, null) ?: return emptyList()
        return runCatching {
            val (ivPart, ciphertextPart) = value.split(DELIMITER, limit = 2).also { require(it.size == 2) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, Base64.decode(ivPart, Base64.NO_WRAP)))
            cipher.doFinal(Base64.decode(ciphertextPart, Base64.NO_WRAP)).toString(Charsets.UTF_8)
                .lineSequence().filter(String::isNotBlank).map { row ->
                    val (createdAt, token) = row.split(ROW_DELIMITER, limit = 2).also { require(it.size == 2) }
                    PendingToken(createdAt.toLong(), Base64.decode(token, Base64.URL_SAFE or Base64.NO_WRAP).toString(Charsets.UTF_8))
                }.toList()
        }.getOrElse {
            preferences.edit().remove(DATA).commit()
            emptyList()
        }
    }

    private fun writeEntries(entries: List<PendingToken>) {
        if (entries.isEmpty()) {
            check(preferences.edit().remove(DATA).commit())
            return
        }
        val plain = entries.joinToString("\n") {
            "${it.createdAt}$ROW_DELIMITER${Base64.encodeToString(it.token.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)}"
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encoded = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + DELIMITER +
            Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(preferences.edit().putString(DATA, encoded).commit())
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            generateKey()
        }
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun PendingToken.isFreshAt(nowMillis: Long): Boolean =
        createdAt <= nowMillis && nowMillis - createdAt <= MAX_AGE_MILLIS

    private data class PendingToken(val createdAt: Long, val token: String)

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "lumino.mobile.pending-revocation.v1"
        const val PREFERENCES = "lumino_pending_revocations"
        const val DATA = "encrypted_refresh_tokens"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val DELIMITER = ":"
        const val ROW_DELIMITER = "|"
        const val MAX_AGE_MILLIS = 24L * 60 * 60 * 1000
        const val MAX_ENTRIES = 20
    }
}
