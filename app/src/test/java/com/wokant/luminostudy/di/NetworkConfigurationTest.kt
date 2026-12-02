package com.wokant.luminostudy.di

import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.auth.data.remote.ConfiguredAuthApi
import com.wokant.luminostudy.auth.data.remote.ConfiguredSessionApi
import com.wokant.luminostudy.auth.data.remote.LoginRequestDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Provider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NetworkConfigurationTest {
    @Test
    fun configuredBaseUrlIsUsedWithoutFallback() {
        assertEquals("https://api.example.invalid/api/v1/", ApiBaseUrl.requireConfigured("https://api.example.invalid/api/v1/"))
    }

    @Test
    fun blankBaseUrlFailsBeforeRetrofitCanBeConstructed() {
        assertThrows(ApiFailure.NotConfigured::class.java) {
            ApiBaseUrl.requireConfigured(null)
        }
    }

    @Test
    fun unconfiguredApiDoesNotBuildRetrofitOrSendTraffic() {
        runBlocking {
            val api = ConfiguredAuthApi(null, Json { ignoreUnknownKeys = true }, OkHttpClient())
            assertThrows(ApiFailure.NotConfigured::class.java) {
                runBlocking { api.mobileLogin(LoginRequestDto("synthetic@example.test", "synthetic-password")) }
            }
        }
    }

    @Test
    fun unconfiguredSessionApiDoesNotResolveAuthenticatedClient() {
        val api = ConfiguredSessionApi(null, Json { ignoreUnknownKeys = true }, Provider {
            throw AssertionError("The authenticated client must remain lazy when the endpoint is absent")
        })

        assertThrows(ApiFailure.NotConfigured::class.java) {
            kotlinx.coroutines.runBlocking { api.me() }
        }
    }
}
