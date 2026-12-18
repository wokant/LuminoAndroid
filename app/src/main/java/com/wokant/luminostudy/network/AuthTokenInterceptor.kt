package com.wokant.luminostudy.network

import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.CancellationException
import javax.inject.Inject

/** Identifies the session that initiated a request, including its authentication retries. */
internal data class SessionRequestGeneration(val value: Long)

class AuthTokenInterceptor @Inject constructor(
    private val tokenManager: SessionTokenManager
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val session = tokenManager.snapshot()
        val access = session.access ?: return chain.proceed(chain.request())
        val request = chain.request().newBuilder()
            .header("Authorization", "Bearer $access")
            .tag(SessionRequestGeneration::class.java, SessionRequestGeneration(session.generation))
            .build()
        val response = chain.proceed(request)
        if (!tokenManager.isGenerationCurrent(session.generation)) {
            // Preserve the terminal 401 when refresh itself cleared the session.
            if (response.code == 401 && tokenManager.currentAccessToken() == null) return response
            response.close()
            throw CancellationException("Session changed while the request was in progress")
        }
        return response
    }
}
