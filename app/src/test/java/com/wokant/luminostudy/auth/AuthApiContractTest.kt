package com.wokant.luminostudy.auth

import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.LoginRequestDto
import com.wokant.luminostudy.auth.data.remote.RefreshRequestDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class AuthApiContractTest {
    private val server = MockWebServer()
    private lateinit var api: AuthApi

    @Before fun setUp() {
        server.start()
        api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AuthApi::class.java)
    }

    @After fun tearDown() = server.shutdown()

    @Test
    fun mobileLoginUsesOnlyEmailAndPasswordAndExpectsMobileScope() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(
            """{"accessToken":"access-test","refreshToken":"refresh-test","expiresIn":"15m","sessionScope":"MOBILE"}"""
        ))
        val response = api.mobileLogin(LoginRequestDto("student@example.edu", "synthetic-test-password"))
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/auth/mobile/login", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"email\""))
        assertTrue(body.contains("\"password\""))
        assertFalse(body.contains("sessionScope"))
        assertFalse(body.contains("schoolId"))
        assertFalse(body.contains("role"))
        assertEquals("MOBILE", response.body()?.sessionScope)
    }

    @Test
    fun refreshContractCarriesOpaqueRefreshAndMobileScope() {
        server.enqueue(MockResponse().setResponseCode(200).setBody(
            """{"accessToken":"next-access","refreshToken":"next-refresh","expiresIn":"15m","sessionId":"c4b36142-9fe4-4ed4-87bc-269644f3e32c","sessionScope":"MOBILE"}"""
        ))
        val response = api.refresh(RefreshRequestDto("opaque-synthetic-refresh-token-0123456789")).execute()
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/auth/refresh", request.path)
        assertTrue(request.body.readUtf8().contains("refreshToken"))
        assertEquals("MOBILE", response.body()?.sessionScope)
    }

    @Test
    fun mobileLogoutUsesOnlyRefreshBodyAndIsRepeatable() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        val requestBody = RefreshRequestDto("opaque-synthetic-refresh-token-0123456789")
        assertTrue(api.mobileLogout(requestBody).isSuccessful)
        assertTrue(api.mobileLogout(requestBody).isSuccessful)
        repeat(2) {
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/auth/mobile/logout", request.path)
            assertFalse(request.getHeader("Authorization") != null)
            assertTrue(request.body.readUtf8().contains("refreshToken"))
        }
    }

    @Test
    fun legacyLogoutAndLogoutAllContractsRemainUnchanged() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        assertTrue(api.logout("Bearer test-access", RefreshRequestDto("opaque-synthetic-refresh-token-0123456789")).isSuccessful)
        assertTrue(api.logoutAll("Bearer test-access").isSuccessful)
        val logout = server.takeRequest()
        assertEquals("/api/v1/auth/logout", logout.path)
        assertEquals("Bearer test-access", logout.getHeader("Authorization"))
        assertTrue(logout.body.readUtf8().contains("refreshToken"))
        val logoutAll = server.takeRequest()
        assertEquals("/api/v1/auth/logout-all", logoutAll.path)
        assertEquals("Bearer test-access", logoutAll.getHeader("Authorization"))
        assertEquals(0, logoutAll.body.size)
    }
}
