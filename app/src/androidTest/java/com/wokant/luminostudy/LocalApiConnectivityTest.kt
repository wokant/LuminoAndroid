package com.wokant.luminostudy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.auth.data.security.EncryptedRefreshTokenStore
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
    fun emulatorCanReadLocalBackendHealthEndpoint() {
        val connection = URL("http://10.0.2.2:3212/api/v1/health").openConnection() as HttpURLConnection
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
}
