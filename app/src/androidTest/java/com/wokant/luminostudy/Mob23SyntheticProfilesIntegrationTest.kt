package com.wokant.luminostudy

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.ConfiguredAuthApi
import com.wokant.luminostudy.auth.data.remote.ConfiguredSessionApi
import com.wokant.luminostudy.auth.data.remote.RefreshRequestDto
import com.wokant.luminostudy.auth.data.repository.AuthRepositoryImpl
import com.wokant.luminostudy.auth.data.security.AndroidPendingMobileLogoutRevoker
import com.wokant.luminostudy.auth.data.security.EncryptedPendingRevocationStore
import com.wokant.luminostudy.auth.data.security.EncryptedRefreshTokenStore
import com.wokant.luminostudy.auth.data.security.PreferencesMobileContextStore
import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.network.AuthTokenInterceptor
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.network.SessionAuthenticator
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Optional local integration: place the owner-provided synthetic credential JSON in target app files. */
@RunWith(AndroidJUnit4::class)
class Mob23SyntheticProfilesIntegrationTest {
    @Test
    fun syntheticAccountsLoginAndReturnTheAuthorizedMembershipRolePairs() {
        runBlocking {
            val appContext = InstrumentationRegistry.getInstrumentation().targetContext
            val fixture = File(appContext.getExternalFilesDir(null), FIXTURE_NAME)
            assumeTrue("Synthetic credential fixture is not installed on this emulator", fixture.isFile)
            try {
                runSyntheticProfileChecks(appContext, fixture)
            } finally {
                if (fixture.exists()) check(fixture.delete()) { "Synthetic fixture cleanup failed" }
            }
        }
    }

    private suspend fun runSyntheticProfileChecks(appContext: android.content.Context, fixture: File) {
        Log.i("MOB23_SMOKE", "fixtureLoaded=true")
        val root = Json.parseToJsonElement(fixture.readText()).jsonObject
        val baseUrl = root.getValue("apiBaseUrl").jsonPrimitive.content.trimEnd('/') + "/"
        val json = Json { ignoreUnknownKeys = true }
        val rawClient = OkHttpClient.Builder().retryOnConnectionFailure(false).build()
        val authApi = ConfiguredAuthApi(baseUrl, json, rawClient)
        val refreshStore = EncryptedRefreshTokenStore(appContext)
        val tokenManager = SessionTokenManager(refreshStore, authApi)
        val authenticatedClient = rawClient.newBuilder()
            .addInterceptor(AuthTokenInterceptor(tokenManager))
            .authenticator(SessionAuthenticator(tokenManager))
            .build()
        val sessionApi = ConfiguredSessionApi(baseUrl, json, javax.inject.Provider { authenticatedClient })
        val logoutRevoker = AndroidPendingMobileLogoutRevoker(
            appContext,
            authApi,
            EncryptedPendingRevocationStore(appContext)
        )
        val repository = AuthRepositoryImpl(
            authApi,
            sessionApi,
            tokenManager,
            logoutRevoker,
            json,
            PreferencesMobileContextStore(appContext)
        )
        val accounts = root.getValue("accounts").jsonArray
        assertEquals(6, accounts.size)
        val results = mutableListOf<String>()

        accounts.forEach { account ->
            val accountJson = account.jsonObject
            val accountType = accountJson.getValue("accountType").jsonPrimitive.content
            val email = accountJson.getValue("email").jsonPrimitive.content
            val password = accountJson.getValue("password").jsonPrimitive.content
            val expectedRoleLabels = accountJson.getValue("roles").jsonArray.mapNotNull { roleEntry ->
                val entry = roleEntry.jsonObject
                entry.getValue("role").jsonPrimitive.content
                    .takeIf { it in SUPPORTED_MOBILE_ROLES }
                    ?.let { entry.getValue("school").jsonPrimitive.content to it }
            }.toSet()

            if (accountType == ADMIN_ONLY) {
                val failure = runCatching { repository.login(email, password) }.exceptionOrNull()
                assertEquals("admin-only account must be rejected", 401, (failure as? ApiFailure.Http)?.statusCode)
                results += "$accountType login=401 me=not-called"
                return@forEach
            }

            val profile = repository.login(email, password)
            assertFalse("synthetic $accountType has no eligible mobile context", profile.memberships.isEmpty())
            val schoolIdsByFixtureLabel = profile.memberships.associate { it.schoolName to it.schoolId }
            val expectedRolePairs = expectedRoleLabels.map { (schoolLabel, role) ->
                val schoolId = schoolIdsByFixtureLabel[schoolLabel]
                    ?: error("Synthetic $accountType profile omitted an expected active institution")
                schoolId to role
            }.toSet()
            val actualRolePairs = profile.memberships.flatMap { membership ->
                membership.roles.map { membership.schoolId to it.name }
            }.toSet()
            assertEquals("synthetic $accountType authorized role/institution pairs", expectedRolePairs, actualRolePairs)
            assertEquals("synthetic $accountType membership count", accountJson.getValue("institutions").jsonArray.size,
                profile.memberships.size)

            val refreshBeforeLogout = checkNotNull(tokenManager.currentRefreshToken())
            val logoutOutcome = repository.logout()
            assertEquals(
                "synthetic $accountType logout must clear locally only after durable queueing",
                true,
                logoutOutcome != LogoutOutcome.SESSION_PRESERVED_REVOCATION_NOT_QUEUED
            )
            logoutRevoker.retryPending()
            val refreshAfterLogout = withContext(Dispatchers.IO) {
                authApi.refresh(RefreshRequestDto(refreshBeforeLogout)).execute()
            }
            assertEquals("synthetic $accountType refresh token revoked", 401, refreshAfterLogout.code())
            assertNull(tokenManager.currentRefreshToken())
            results += "$accountType login=200 me=200 memberships=${profile.memberships.size} rolePairs=${actualRolePairs.size} logoutOutcome=$logoutOutcome remoteRevocation=401"
        }
        Log.i("MOB23_SMOKE", results.joinToString("; "))
    }

    private companion object {
        const val FIXTURE_NAME = "mob23-synthetic-credentials.json"
        const val ADMIN_ONLY = "adminOnly"
        val SUPPORTED_MOBILE_ROLES = setOf("STUDENT", "GUARDIAN", "TEACHER")
    }
}
