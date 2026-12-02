package com.wokant.luminostudy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.auth.data.security.EncryptedRefreshTokenStore
import com.wokant.luminostudy.auth.data.security.EncryptedPendingRevocationStore
import com.wokant.luminostudy.auth.data.security.ValidatedNetworkRetryGate
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalApiConnectivityTest {
    @Test
    fun pendingRevocationsRetryWhenAvailableNetworkBecomesValidated() {
        var retries = 0
        val gate = ValidatedNetworkRetryGate { retries++ }
        val networkKey = 42
        gate.onAvailable(networkKey)
        assertEquals(0, retries)
        gate.onCapabilitiesChanged(networkKey, hasInternet = true, isValidated = false)
        assertEquals(0, retries)
        gate.onCapabilitiesChanged(networkKey, hasInternet = true, isValidated = true)
        assertEquals(1, retries)
        gate.onCapabilitiesChanged(networkKey, hasInternet = true, isValidated = true)
        assertEquals(1, retries)

        gate.onLost(networkKey)
        gate.onAvailable(networkKey)
        gate.onCapabilitiesChanged(networkKey, hasInternet = true, isValidated = false)
        assertEquals(1, retries)
        gate.onCapabilitiesChanged(networkKey, hasInternet = true, isValidated = true)
        assertEquals(2, retries)
    }

    @Test
    fun emulatorCanReadLocalBackendHealthEndpoint() {
        val connection = URL("http://10.0.2.2:3215/api/v1/health").openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        try {
            assertEquals(200, connection.responseCode)
            assertTrue(connection.inputStream.bufferedReader().use { it.readText() }.isNotBlank())
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun refreshTokenIsEncryptedAtRestAndCanBeCleared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = EncryptedRefreshTokenStore(context)
        val syntheticToken = "synthetic-refresh-token-for-android-test"
        store.clear()
        store.write(syntheticToken)
        val persisted = context.getSharedPreferences("lumino_secure_session", 0)
            .getString("refresh_token", null)
        assertTrue(persisted != null)
        assertFalse(persisted!!.contains(syntheticToken))
        assertEquals(syntheticToken, store.read())
        store.clear()
        assertEquals(null, store.read())
    }

    @Test
    fun pendingRevocationsAreEncryptedBoundedAndExpireAfterOneDay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedContext = context.createDeviceProtectedStorageContext()
        val store = EncryptedPendingRevocationStore(isolatedContext)
        val preferences = isolatedContext.getSharedPreferences("lumino_pending_revocations", 0)
        val now = System.currentTimeMillis()
        val samples = (0 until 25).map { "synthetic-pending-refresh-$it" }
        samples.forEachIndexed { index, token -> store.enqueue(token, now + index) }

        val persisted = preferences.getString("encrypted_refresh_tokens", null).orEmpty()
        assertFalse(samples.any(persisted::contains))
        assertEquals(20, store.pending(now + 30).size)
        assertEquals(samples.take(20), store.pending(now + 30))
        assertFalse(store.pending(now + 30).contains(samples.last()))

        samples.forEach(store::remove)
        val expiredToken = "synthetic-expired-pending-refresh"
        store.enqueue(expiredToken, now - 24L * 60 * 60 * 1000 - 1)
        assertTrue(store.pending(now).isEmpty())
        store.remove(expiredToken)
        assertEquals(null, preferences.getString("encrypted_refresh_tokens", null))
    }
}
