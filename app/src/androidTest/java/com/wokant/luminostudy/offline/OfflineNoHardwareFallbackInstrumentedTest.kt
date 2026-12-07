package com.wokant.luminostudy.offline

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineNoHardwareFallbackInstrumentedTest {
    @Test
    fun persistenceUsesHardwareOrFailsClosedWithoutPlaintextFallback() {
        val store = AndroidOfflineKeyStore()
        val supported = store.isDeviceKeyHardwareBacked()
        if (supported) {
            val clear = "synthetic-device-canary".toByteArray()
            val (alias, encrypted) = store.encryptNewRecord(clear, "aad".toByteArray())
            try {
                assertArrayEquals(clear, store.decryptRecord(alias, encrypted.nonce, encrypted.bytes, "aad".toByteArray()))
            } finally {
                store.deleteRecordKey(alias)
                store.deleteAllOfflineKeys()
            }
        } else {
            assertThrows(OfflinePersistenceUnavailableException::class.java) {
                store.encryptNewRecord("must-not-persist".toByteArray(), "aad".toByteArray())
            }
        }
    }
}
