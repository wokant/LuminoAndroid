package com.wokant.luminostudy.offline

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import android.os.Build
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

data class OfflineCiphertext(val nonce: ByteArray, val bytes: ByteArray)
data class OfflineDevicePublicKey(val kty: String, val crv: String, val x: String, val y: String, val thumbprint: String)

interface OfflineCryptoKeyProvider {
    fun encryptNewRecord(plainText: ByteArray, aad: ByteArray): Pair<String, OfflineCiphertext>
    fun decryptRecord(alias: String, nonce: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray
    fun opaquePartitionTag(canonicalPartition: ByteArray): String
    fun deleteRecordKey(alias: String)
    /** Destroys all snapshot and grant encryption keys without touching the device identity. */
    fun deleteAllRecordKeys()
    fun deleteAllOfflineKeys()
}

/** Android Keystore provider. Software-backed keys are rejected, never used as fallback. */
class AndroidOfflineKeyStore : OfflineCryptoKeyProvider {
    @Synchronized
    override fun encryptNewRecord(plainText: ByteArray, aad: ByteArray): Pair<String, OfflineCiphertext> {
        val alias = "$DATA_KEY_PREFIX${randomId()}"
        try {
            val key = generateAesKey(alias)
            requireHardwareBacked(key)
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(aad)
            return alias to OfflineCiphertext(cipher.iv, cipher.doFinal(plainText))
        } catch (error: Exception) {
            deleteAlias(alias)
            throw OfflinePersistenceUnavailableException()
        }
    }

    @Synchronized
    override fun decryptRecord(alias: String, nonce: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray {
        if (!alias.startsWith(DATA_KEY_PREFIX)) throw OfflinePersistenceUnavailableException()
        try {
            val key = loadAesKey(alias) ?: throw OfflinePersistenceUnavailableException()
            requireHardwareBacked(key)
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(cipherText)
        } catch (_: Exception) {
            throw OfflinePersistenceUnavailableException()
        }
    }

    @Synchronized
    override fun opaquePartitionTag(canonicalPartition: ByteArray): String {
        try {
            val key = loadOrCreateHmacKey()
            val mac = Mac.getInstance(HMAC_SHA256)
            mac.init(key)
            return Base64.encodeToString(
                mac.doFinal(canonicalPartition),
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
            )
        } catch (_: Exception) {
            throw OfflinePersistenceUnavailableException()
        }
    }

    @Synchronized
    fun devicePublicJwk(): OfflineDevicePublicKey {
        val pair = loadOrCreateDeviceKeyPair()
        val publicKey = pair.public as? ECPublicKey ?: throw OfflinePersistenceUnavailableException()
        val x = coordinate(publicKey.w.affineX)
        val y = coordinate(publicKey.w.affineY)
        val x64 = base64Url(x)
        val y64 = base64Url(y)
        val canonical = "{\"crv\":\"P-256\",\"kty\":\"EC\",\"x\":\"$x64\",\"y\":\"$y64\"}"
        val thumbprint = base64Url(java.security.MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8)))
        return OfflineDevicePublicKey(kty = "EC", crv = "P-256", x = x64, y = y64, thumbprint = thumbprint)
    }

    @Synchronized
    fun signDeviceChallenge(payloadToSign: String): String {
        try {
            val privateKey = loadOrCreateDeviceKeyPair().private
            val signer = Signature.getInstance("SHA256withECDSA")
            signer.initSign(privateKey)
            signer.update(payloadToSign.toByteArray(Charsets.UTF_8))
            return base64Url(derEcdsaToRaw(signer.sign()))
        } catch (_: Exception) {
            throw OfflinePersistenceUnavailableException()
        }
    }

    @Synchronized
    override fun deleteRecordKey(alias: String) {
        if (alias.startsWith(DATA_KEY_PREFIX)) deleteAlias(alias)
    }

    @Synchronized
    override fun deleteAllRecordKeys() = deleteOfflineAliases(includeIdentityKeys = false)

    /** Invalidates access first; callers close the cache gate before invoking this method. */
    @Synchronized
    override fun deleteAllOfflineKeys() = deleteOfflineAliases(includeIdentityKeys = true)

    private fun deleteOfflineAliases(includeIdentityKeys: Boolean) {
        try {
            val store = keyStore()
            val aliases = store.aliases()
            val owned = mutableListOf<String>()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (alias.startsWith(DATA_KEY_PREFIX) ||
                    (includeIdentityKeys && (alias == INDEX_KEY_ALIAS || alias == DEVICE_KEY_ALIAS))
                ) owned += alias
            }
            var failed = false
            owned.forEach { alias ->
                try { store.deleteEntry(alias) } catch (_: Exception) { failed = true }
                if (runCatching { store.containsAlias(alias) }.getOrDefault(true)) failed = true
            }
            if (failed) throw OfflinePersistenceUnavailableException()
        } catch (_: Exception) {
            throw OfflinePersistenceUnavailableException()
        }
    }

    @Synchronized
    fun isDeviceKeyHardwareBacked(): Boolean = runCatching {
        val pair = loadOrCreateDeviceKeyPair()
        val factory = java.security.KeyFactory.getInstance(pair.private.algorithm, ANDROID_KEY_STORE)
        val info = factory.getKeySpec(pair.private, KeyInfo::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            info.getSecurityLevel() == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                info.getSecurityLevel() == KeyProperties.SECURITY_LEVEL_STRONGBOX
        } else {
            info.isInsideSecureHardware()
        }
    }.getOrDefault(false)

    private fun generateAesKey(alias: String): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun loadAesKey(alias: String): SecretKey? {
        val key = keyStore().getKey(alias, null) as? SecretKey ?: return null
        requireHardwareBacked(key)
        return key
    }

    private fun loadOrCreateHmacKey(): SecretKey {
        val store = keyStore()
        (store.getKey(INDEX_KEY_ALIAS, null) as? SecretKey)?.let { requireHardwareBacked(it); return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(INDEX_KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        val key = generator.generateKey()
        try {
            requireHardwareBacked(key)
            return key
        } catch (error: Exception) {
            deleteAlias(INDEX_KEY_ALIAS)
            throw error
        }
    }

    private fun loadOrCreateDeviceKeyPair(): KeyPair {
        val store = keyStore()
        if (store.containsAlias(DEVICE_KEY_ALIAS)) {
            val privateKey = store.getKey(DEVICE_KEY_ALIAS, null) as? java.security.PrivateKey
                ?: throw OfflinePersistenceUnavailableException()
            val publicKey = store.getCertificate(DEVICE_KEY_ALIAS)?.publicKey
                ?: throw OfflinePersistenceUnavailableException()
            try {
                requireHardwareBacked(privateKey)
                return KeyPair(publicKey, privateKey)
            } catch (error: Exception) {
                deleteAlias(DEVICE_KEY_ALIAS)
                throw error
            }
        }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEY_STORE)
        generator.initialize(
            KeyGenParameterSpec.Builder(
                DEVICE_KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        val pair = generator.generateKeyPair()
        try {
            requireHardwareBacked(pair.private)
            return pair
        } catch (error: Exception) {
            deleteAlias(DEVICE_KEY_ALIAS)
            throw error
        }
    }

    private fun requireHardwareBacked(key: java.security.Key) {
        val info: KeyInfo = when (key) {
            is SecretKey -> SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEY_STORE)
                .getKeySpec(key, KeyInfo::class.java) as KeyInfo
            else -> java.security.KeyFactory.getInstance(key.algorithm, ANDROID_KEY_STORE)
                .getKeySpec(key, KeyInfo::class.java) as KeyInfo
        }
        val hardwareBacked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            info.getSecurityLevel() == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                info.getSecurityLevel() == KeyProperties.SECURITY_LEVEL_STRONGBOX
        } else {
            info.isInsideSecureHardware()
        }
        if (!hardwareBacked) throw OfflinePersistenceUnavailableException()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
    private fun deleteAlias(alias: String) {
        val store = keyStore()
        if (store.containsAlias(alias)) store.deleteEntry(alias)
        if (store.containsAlias(alias)) throw OfflinePersistenceUnavailableException()
    }
    private fun randomId(): String = ByteArray(16).also(SecureRandom()::nextBytes).let(::base64Url)
    private fun coordinate(value: BigInteger): ByteArray {
        val bytes = value.toByteArray().let { if (it.size == 33 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        require(bytes.size <= 32)
        return ByteArray(32 - bytes.size) + bytes
    }
    private fun base64Url(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    private fun derEcdsaToRaw(der: ByteArray): ByteArray {
        var index = 2
        if (der[1].toInt() and 0x80 != 0) index += (der[1].toInt() and 0x7f)
        require(der[index++] == 0x02.toByte())
        val rLength = der[index++].toInt() and 0xff
        val r = der.copyOfRange(index, index + rLength)
        index += rLength
        require(der[index++] == 0x02.toByte())
        val sLength = der[index++].toInt() and 0xff
        val s = der.copyOfRange(index, index + sLength)
        fun fixed(value: ByteArray): ByteArray {
            val magnitude = value.dropWhile { it == 0.toByte() }.toByteArray()
            require(magnitude.size <= 32)
            return ByteArray(32 - magnitude.size) + magnitude
        }
        return fixed(r) + fixed(s)
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val DATA_KEY_PREFIX = "lumino.offline.data.v1."
        const val INDEX_KEY_ALIAS = "lumino.offline.index.v1"
        const val DEVICE_KEY_ALIAS = "lumino.offline.device.v1"
        const val HMAC_SHA256 = "HmacSHA256"
        const val AES_GCM = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}

class OfflinePersistenceUnavailableException : IllegalStateException("Encrypted offline storage is unavailable")
