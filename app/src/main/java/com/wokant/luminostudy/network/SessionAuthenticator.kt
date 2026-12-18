package com.wokant.luminostudy.network

import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.offline.OfflineSnapshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject

class SessionAuthenticator @Inject constructor(
    private val tokenManager: SessionTokenManager,
    private val offlineSnapshotStore: OfflineSnapshotStore? = null,
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val generation = response.request.tag(SessionRequestGeneration::class.java)?.value ?: return null
        val current = tokenManager.runIfGenerationCurrent(generation) {
            // The store never calls the session manager while holding its mutex.
            offlineSnapshotStore?.let { store ->
                runBlocking(Dispatchers.IO) { store.blockAfterUnauthorizedDurably() }
            }
        }
        if (!current || responseCount(response) >= MAX_AUTH_ATTEMPTS) return null
        val failedAuthorization = response.request.header("Authorization")
        val newAccessToken = tokenManager.refreshBlocking(failedAuthorization, generation) ?: return null
        if (failedAuthorization == "Bearer $newAccessToken") return null
        return response.request.newBuilder()
            .header("Authorization", "Bearer $newAccessToken")
            .build()
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) { count++; prior = prior.priorResponse }
        return count
    }

    private companion object { const val MAX_AUTH_ATTEMPTS = 2 }
}
