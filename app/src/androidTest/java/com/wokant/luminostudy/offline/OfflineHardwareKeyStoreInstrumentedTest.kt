package com.wokant.luminostudy.offline

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.RequiresDevice
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPublicKeySpec
import java.security.AlgorithmParameters

/** Must run on a physical device; emulator success is not evidence for hardware-backed keys. */
@RunWith(AndroidJUnit4::class)
@RequiresDevice
class OfflineHardwareKeyStoreInstrumentedTest {
    @Test
    fun hardwareBackedKeysEncryptAndDeviceProofVerifies() {
        val store = AndroidOfflineKeyStore()
        assertTrue("Offline persistence requires a hardware-backed device key", store.isDeviceKeyHardwareBacked())

        val plaintext = "synthetic-hardware-key-canary".toByteArray()
        val aad = "schema=1;purpose=acceptance".toByteArray()
        val (alias, encrypted) = store.encryptNewRecord(plaintext, aad)
        try {
            assertArrayEquals(plaintext, store.decryptRecord(alias, encrypted.nonce, encrypted.bytes, aad))

            val jwk = store.devicePublicJwk()
            val publicKey = KeyFactory.getInstance("EC").generatePublic(
                ECPublicKeySpec(
                    java.security.spec.ECPoint(
                        java.math.BigInteger(1, decode(jwk.x)),
                        java.math.BigInteger(1, decode(jwk.y)),
                    ),
                    AlgorithmParameters.getInstance("EC").apply {
                        init(ECGenParameterSpec("secp256r1"))
                    }.getParameterSpec(ECParameterSpec::class.java),
                ),
            )
            val challenge = "synthetic-device-possession-challenge"
            val signatureBytes = decode(store.signDeviceChallenge(challenge))
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(publicKey)
            verifier.update(challenge.toByteArray(Charsets.UTF_8))
            assertTrue("PoP must verify with the public key only", verifier.verify(rawToDer(signatureBytes)))
            assertTrue(jwk.thumbprint.isNotBlank())
        } finally {
            // Delete only the ephemeral snapshot key. The device PoP identity key is
            // intentionally retained: it may predate this test and can anchor a grant.
            store.deleteRecordKey(alias)
        }
    }

    private fun decode(value: String): ByteArray = Base64.decode(
        value,
        Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
    )

    private fun rawToDer(raw: ByteArray): ByteArray {
        require(raw.size == 64)
        fun integer(bytes: ByteArray): ByteArray {
            var first = 0
            while (first < bytes.lastIndex && bytes[first] == 0.toByte()) first++
            val part = bytes.copyOfRange(first, bytes.size)
            val prefix = if (part[0].toInt() and 0x80 != 0) byteArrayOf(0) else byteArrayOf()
            return byteArrayOf(0x02, (part.size + prefix.size).toByte()) + prefix + part
        }
        val r = integer(raw.copyOfRange(0, 32))
        val s = integer(raw.copyOfRange(32, 64))
        val body = r + s
        return byteArrayOf(0x30, body.size.toByte()) + body
    }
}
