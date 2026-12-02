package com.wokant.luminostudy.network

import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

class AuthTokenInterceptor @Inject constructor(
    private val tokenManager: SessionTokenManager
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val access = tokenManager.currentAccessToken()
            ?: return chain.proceed(chain.request())
        val request = chain.request().newBuilder()
            .header("Authorization", "Bearer $access")
            .build()
        return chain.proceed(request)
    }
}
