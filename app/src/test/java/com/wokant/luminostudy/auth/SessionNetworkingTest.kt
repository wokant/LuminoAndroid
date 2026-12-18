package com.wokant.luminostudy.auth

import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.SessionApi
import com.wokant.luminostudy.auth.data.repository.AuthRepositoryImpl
import com.wokant.luminostudy.auth.data.security.RefreshTokenStore
import com.wokant.luminostudy.auth.data.security.PendingMobileLogoutRevoker
import com.wokant.luminostudy.auth.data.security.RevocationOutcome
import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.offline.OfflineContext
import com.wokant.luminostudy.offline.OfflineGrantRejectedException
import com.wokant.luminostudy.offline.issuedGrantStartWaitMillis
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardRemoteRepository
import com.wokant.luminostudy.studentdashboard.data.remote.StudentDashboardApi
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.network.SessionRefreshUnavailableException
import com.wokant.luminostudy.network.AuthTokenInterceptor
import com.wokant.luminostudy.network.SessionAuthenticator
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

class SessionNetworkingTest {
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var store: InMemoryRefreshTokenStore
    private lateinit var tokenManager: SessionTokenManager
    private lateinit var authApi: AuthApi
    private lateinit var logoutRevoker: TestPendingMobileLogoutRevoker

    @Before
    fun setUp() {
        server.start()
        store = InMemoryRefreshTokenStore()
        authApi = retrofit(
            server.url("/api/v1/").toString(),
            OkHttpClient.Builder().retryOnConnectionFailure(false).build()
        ).create(AuthApi::class.java)
        tokenManager = SessionTokenManager(store, authApi)
        logoutRevoker = TestPendingMobileLogoutRevoker(authApi)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun newlyIssuedGrantStartWaitCoversExactBoundaryWithoutChangingTime() {
        val nbf = 1_800_000_001L
        val expiry = nbf + 28_800L
        assertEquals(0L, issuedGrantStartWaitMillis(nbf, expiry, nbf * 1000))
        assertEquals(1L, issuedGrantStartWaitMillis(nbf, expiry, nbf * 1000 - 1))
        assertEquals(500L, issuedGrantStartWaitMillis(nbf, expiry, nbf * 1000 - 500))
        assertEquals(1000L, issuedGrantStartWaitMillis(nbf, expiry, nbf * 1000 - 1000))
        assertThrows(OfflineGrantRejectedException::class.java) {
            issuedGrantStartWaitMillis(nbf, expiry, nbf * 1000 - 1001)
        }
        assertThrows(OfflineGrantRejectedException::class.java) {
            issuedGrantStartWaitMillis(nbf, expiry, expiry * 1000)
        }
        assertThrows(OfflineGrantRejectedException::class.java) {
            issuedGrantStartWaitMillis(nbf, nbf, nbf * 1000 - 1)
        }
    }

    @Test
    fun delayedResponsesCannotRetryOrPublishUnderAnotherSession() {
        for (status in listOf(200, 401)) {
            val requestArrived = CountDownLatch(1)
            val releaseResponse = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requestArrived.countDown()
                    check(releaseResponse.await(5, TimeUnit.SECONDS))
                    return MockResponse().setResponseCode(status).setBody("synthetic")
                }
            }
            tokenManager.install("access-a", "refresh-a")
            val client = sessionClient()
            val executor = Executors.newSingleThreadExecutor()
            try {
                val before = server.requestCount
                val response = executor.submit<Boolean> {
                    try {
                        client.newCall(Request.Builder().url(server.url("/api/v1/synthetic")).build())
                            .execute().use { }
                        false
                    } catch (_: CancellationException) {
                        true
                    }
                }
                assertTrue(requestArrived.await(5, TimeUnit.SECONDS))
                tokenManager.clearForLogout()
                tokenManager.install("access-b", "refresh-b")
                releaseResponse.countDown()
                assertTrue("A late response must be discarded", response.get(5, TimeUnit.SECONDS))
                assertEquals(before + 1, server.requestCount)
                assertEquals("access-b", tokenManager.currentAccessToken())
            } finally {
                releaseResponse.countDown()
                executor.shutdownNow()
            }
        }
    }

    @Test
    fun staleUnauthorizedCannotRunOfflineDenialForNewIdentity() {
        tokenManager.install("access-a", "refresh-a")
        val previous = tokenManager.snapshot().generation
        tokenManager.clearForLogout()
        tokenManager.install("access-b", "refresh-b")
        val durableDenials = AtomicInteger()
        assertFalse(tokenManager.runIfGenerationCurrent(previous) { durableDenials.incrementAndGet() })
        assertEquals(0, durableDenials.get())
        assertTrue(tokenManager.runIfGenerationCurrent(tokenManager.snapshot().generation) { durableDenials.incrementAndGet() })
        assertEquals(1, durableDenials.get())
    }

    @Test
    fun concurrentExpiredRequestsShareOneRefreshAndStoreRotatedToken() {
        tokenManager.install("old-access", "old-refresh")
        server.enqueue(refreshResponse("new-access", "new-refresh").setBodyDelay(200, TimeUnit.MILLISECONDS))
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val calls = (1..2).map {
                executor.submit<String?> {
                    start.await()
                    tokenManager.refreshBlocking("Bearer old-access")
                }
            }
            start.countDown()
            assertEquals("new-access", calls[0].get(5, TimeUnit.SECONDS))
            assertEquals("new-access", calls[1].get(5, TimeUnit.SECONDS))
            assertEquals(1, server.requestCount)
            assertEquals("new-refresh", store.read())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun rejectedRefreshFromAcademicRequestInvalidatesRepositorySessionAndContext() = runBlocking {
        val contextStore = InMemoryMobileContextStore()
        server.enqueue(loginResponse("expired-access", "revoked-refresh"))
        server.enqueue(profileResponse("user-a", "student@example.test", "school-a"))
        val authRepository = repository(contextStore)
        val signedInUser = authRepository.login("student@example.test", "synthetic-password")
        assertNotNull(authRepository.session.value)
        assertEquals(signedInUser, authRepository.session.value)
        contextStore.write("user-a", MobileContext("school-a", MobileRole.STUDENT))

        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))
        val api = retrofit(server.url("/api/v1/").toString(), sessionClient()).create(StudentDashboardApi::class.java)
        val dashboardRepository = StudentDashboardRemoteRepository(api)

        val result = dashboardRepository.load(StudentDashboardContext("school-a"))

        assertTrue(result.isFailure)
        assertNull("Rejected refresh must clear the observable authenticated session", authRepository.session.value)
        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
        assertNull(contextStore.read("user-a"))
        assertEquals("/api/v1/auth/mobile/login", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/student-portal/dashboard", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun transientRefreshFailureFromAcademicRequestPreservesRepositorySessionAndContext() = runBlocking {
        val contextStore = InMemoryMobileContextStore()
        server.enqueue(loginResponse("access-a", "refresh-a"))
        server.enqueue(profileResponse("user-a", "student@example.test", "school-a"))
        val authRepository = repository(contextStore)
        val signedInUser = authRepository.login("student@example.test", "synthetic-password")
        val mobileContext = MobileContext("school-a", MobileRole.STUDENT)
        contextStore.write("user-a", mobileContext)

        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(503).setBody("temporarily unavailable"))
        val api = retrofit(server.url("/api/v1/").toString(), sessionClient()).create(StudentDashboardApi::class.java)
        val dashboardRepository = StudentDashboardRemoteRepository(api)

        val result = dashboardRepository.load(StudentDashboardContext("school-a"))

        assertTrue(result.isFailure)
        assertEquals("Transient refresh errors must preserve the current session", signedInUser, authRepository.session.value)
        assertEquals("access-a", tokenManager.currentAccessToken())
        assertEquals("refresh-a", store.read())
        assertEquals(mobileContext, contextStore.read("user-a"))
        assertEquals("/api/v1/auth/mobile/login", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/student-portal/dashboard", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun forbiddenAcademicResponseDoesNotAttemptRefreshOrInvalidateSession() = runBlocking {
        val contextStore = InMemoryMobileContextStore()
        server.enqueue(loginResponse("access-a", "refresh-a"))
        server.enqueue(profileResponse("user-a", "student@example.test", "school-a"))
        val authRepository = repository(contextStore)
        val signedInUser = authRepository.login("student@example.test", "synthetic-password")
        val mobileContext = MobileContext("school-a", MobileRole.STUDENT)
        contextStore.write("user-a", mobileContext)

        server.enqueue(MockResponse().setResponseCode(403))
        val api = retrofit(server.url("/api/v1/").toString(), sessionClient()).create(StudentDashboardApi::class.java)
        val dashboardRepository = StudentDashboardRemoteRepository(api)

        val result = dashboardRepository.load(StudentDashboardContext("school-a"))

        assertTrue(result.isFailure)
        assertEquals(signedInUser, authRepository.session.value)
        assertEquals("access-a", tokenManager.currentAccessToken())
        assertEquals("refresh-a", store.read())
        assertEquals(mobileContext, contextStore.read("user-a"))
        assertEquals(3, server.requestCount)
        assertEquals("/api/v1/auth/mobile/login", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/student-portal/dashboard", server.takeRequest().path)
    }

    @Test
    fun restoreRotatesRefreshAndLoadsCurrentProfileFromAuthMe() = runBlocking {
        store.write("stored-refresh")
        server.enqueue(refreshResponse("restored-access", "rotated-refresh"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(activeProfile()))
        val repository = repository()

        val user = repository.restoreSession()

        assertEquals("synthetic-user", user?.id)
        assertEquals(setOf(MobileRole.STUDENT), user?.roles)
        assertEquals("rotated-refresh", store.read())
        val refresh = server.takeRequest()
        assertEquals("/api/v1/auth/refresh", refresh.path)
        val me = server.takeRequest()
        assertEquals("/api/v1/auth/me", me.path)
        assertEquals("Bearer restored-access", me.getHeader("Authorization"))
    }

    @Test
    fun restoreRefreshTransportFailureIsTypedAndKeepsStoredRefresh() = runBlocking {
        store.write("stored-refresh")
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

        val failure = assertThrows(ApiFailure.Transport::class.java) {
            runBlocking { repository().restoreSession() }
        }

        assertTrue(failure.original is IOException)
        assertEquals("stored-refresh", store.read())
        assertNull(tokenManager.currentAccessToken())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun returningUserWithoutOnlineCredentialsCannotRestoreAnAcademicSession() = runBlocking {
        val context = syntheticOfflineContext()
        val contextStore = InMemoryMobileContextStore().apply {
            write(context.userId, MobileContext(context.institutionId, MobileRole.STUDENT))
        }
        val repository = repository(contextStore)

        val restored = repository.restoreSession()

        assertNull(restored)
        assertNull(repository.session.value)
        assertEquals(MobileContext(context.institutionId, MobileRole.STUDENT), contextStore.read(context.userId))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun failedStartupLeavesNoAcademicSessionUntilOnlineRefreshAndProfileValidation() = runBlocking {
        val context = syntheticOfflineContext()
        val contextStore = InMemoryMobileContextStore().apply {
            write(context.userId, MobileContext(context.institutionId, MobileRole.STUDENT))
        }
        val repository = repository(contextStore)
        store.write("stored-session-refresh")
        server.enqueue(MockResponse().setResponseCode(503))
        val failure = assertThrows(ApiFailure.Http::class.java) {
            runBlocking { repository.restoreSession() }
        }
        assertEquals(503, failure.statusCode)
        assertNull(repository.session.value)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        server.enqueue(refreshResponse("online-access", "rotated-refresh"))
        server.enqueue(profileResponse(context.userId, "synthetic@example.test", context.institutionId))
        val online = requireNotNull(repository.restoreSession())

        assertFalse(online.offlineOnly)
        assertEquals(context.userId, online.id)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
    }

    @Test
    fun restoreProfileDisconnectPreservesRotatedSessionWithoutLogout() = runBlocking {
        store.write("stored-refresh")
        server.enqueue(refreshResponse("restored-access", "rotated-refresh"))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

        val failure = assertThrows(ApiFailure.Transport::class.java) {
            runBlocking { repository().restoreSession() }
        }

        assertTrue(failure.original is IOException)
        assertEquals("rotated-refresh", store.read())
        assertEquals("restored-access", tokenManager.currentAccessToken())
        assertEquals(2, server.requestCount)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        val profile = server.takeRequest()
        assertEquals("/api/v1/auth/me", profile.path)
        assertEquals("Bearer restored-access", profile.getHeader("Authorization"))
    }

    @Test
    fun restoreProfileTimeoutPreservesRotatedSession() = runBlocking {
        store.write("stored-refresh")
        server.enqueue(refreshResponse("restored-access", "rotated-refresh"))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val repository = AuthRepositoryImpl(
            authApi,
            sessionApi(OkHttpClient.Builder().readTimeout(100, TimeUnit.MILLISECONDS).build()),
            tokenManager,
            logoutRevoker,
            json
        )

        val failure = assertThrows(ApiFailure.Transport::class.java) {
            runBlocking { repository.restoreSession() }
        }

        assertTrue(failure.original is IOException)
        assertEquals("rotated-refresh", store.read())
        assertEquals("restored-access", tokenManager.currentAccessToken())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun restoreProfileServerErrorPreservesRotatedSession() = runBlocking {
        store.write("stored-refresh")
        server.enqueue(refreshResponse("restored-access", "rotated-refresh"))
        server.enqueue(MockResponse().setResponseCode(503).setBody("service unavailable"))

        val failure = assertThrows(ApiFailure.Http::class.java) {
            runBlocking { repository().restoreSession() }
        }

        assertEquals(503, failure.statusCode)
        assertEquals("rotated-refresh", store.read())
        assertEquals("restored-access", tokenManager.currentAccessToken())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun unauthorizedProfileThenRefreshUnauthorizedClearsSession() = runBlocking {
        store.write("stored-refresh")
        server.enqueue(refreshResponse("restored-access", "rotated-refresh"))
        server.enqueue(MockResponse().setResponseCode(401).setBody(
            """{"statusCode":401,"message":"Unauthorized","path":"/api/v1/auth/me","timestamp":"2026-11-29T00:00:00.000Z"}"""
        ))
        server.enqueue(MockResponse().setResponseCode(401))

        assertNull(repository().restoreSession())

        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
        assertEquals(3, server.requestCount)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        val invalidRefresh = server.takeRequest()
        assertEquals("/api/v1/auth/refresh", invalidRefresh.path)
        assertTrue(invalidRefresh.body.readUtf8().contains("rotated-refresh"))
    }

    @Test
    fun restoreUnauthorizedProfileThenTransientRefreshPreservesRotatedSession() = runBlocking {
        store.write("stored-refresh")
        server.enqueue(refreshResponse("restored-access", "rotated-refresh"))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(503).setBody("temporarily unavailable"))

        val failure = assertThrows(ApiFailure.Transport::class.java) {
            runBlocking { repository().restoreSession() }
        }

        assertTrue(failure.original is SessionRefreshUnavailableException)
        assertEquals("rotated-refresh", store.read())
        assertEquals("restored-access", tokenManager.currentAccessToken())
        assertEquals(3, server.requestCount)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun restoreUnauthorizedProfileThenDisconnectedRefreshPreservesRotatedSession() = runBlocking {
        store.write("stored-refresh")
        server.enqueue(refreshResponse("restored-access", "rotated-refresh"))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

        val failure = assertThrows(ApiFailure.Transport::class.java) {
            runBlocking { repository().restoreSession() }
        }

        assertTrue(failure.original is SessionRefreshUnavailableException)
        assertEquals("rotated-refresh", store.read())
        assertEquals("restored-access", tokenManager.currentAccessToken())
        assertEquals(3, server.requestCount)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun loginUnauthorizedProfileThenTransientRefreshPreservesTokensAndMarksRetryable() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(
            """{"accessToken":"login-access","refreshToken":"login-refresh","expiresIn":"15m","sessionScope":"MOBILE"}"""
        ))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(503).setBody("temporarily unavailable"))

        val failure = assertThrows(ApiFailure.Transport::class.java) {
            runBlocking { repository().login("synthetic@example.test", "synthetic-password") }
        }

        assertTrue(failure.original is SessionRefreshUnavailableException)
        assertTrue(failure.sessionPending)
        assertEquals("login-access", tokenManager.currentAccessToken())
        assertEquals("login-refresh", store.read())
        assertEquals(3, server.requestCount)
        assertEquals("/api/v1/auth/mobile/login", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun loginUnauthorizedProfileThenRefreshUnauthorizedClearsTokens() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(
            """{"accessToken":"login-access","refreshToken":"login-refresh","expiresIn":"15m","sessionScope":"MOBILE"}"""
        ))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))

        assertThrows(ApiFailure.Http::class.java) {
            runBlocking { repository().login("synthetic@example.test", "synthetic-password") }
        }

        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
        assertEquals(3, server.requestCount)
        assertEquals("/api/v1/auth/mobile/login", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun invalidRefreshUnauthorizedResponseClearsLocalSession() {
        tokenManager.install("old-access", "old-refresh")
        server.enqueue(MockResponse().setResponseCode(401).setBody("not-json"))

        assertNull(tokenManager.refreshBlocking("Bearer old-access"))
        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
    }

    @Test
    fun invalidSuccessfulRefreshPayloadClearsLocalSession() {
        tokenManager.install("old-access", "old-refresh")
        server.enqueue(MockResponse().setResponseCode(200).setBody(
            """{"accessToken":"","refreshToken":"new-refresh","expiresIn":"15m","sessionId":"id","sessionScope":"MOBILE"}"""
        ))

        assertNull(tokenManager.refreshBlocking("Bearer old-access"))
        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
    }

    @Test
    fun logoutClearsLocalCredentialsAndSendsDocumentedRevocationRequest() = runBlocking {
        tokenManager.install("access-for-logout", "refresh-for-logout")
        server.enqueue(MockResponse().setResponseCode(204))

        assertEquals(LogoutOutcome.REMOTE_REVOCATION_CONFIRMED, repository().logout())

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/auth/mobile/logout", request.path)
        assertNull(request.getHeader("Authorization"))
        assertTrue(request.body.readUtf8().contains("refresh-for-logout"))
        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
    }

    @Test
    fun logoutAllClearsLocallyAndSendsNoRequestBody() = runBlocking {
        tokenManager.install("access-for-logout-all", "refresh-for-logout-all")
        server.enqueue(refreshResponse("rotated-access", "rotated-refresh"))
        server.enqueue(MockResponse().setResponseCode(204))

        assertTrue(repository().logoutAll())

        val refreshRequest = server.takeRequest()
        assertEquals("/api/v1/auth/refresh", refreshRequest.path)
        assertTrue(refreshRequest.body.readUtf8().contains("refresh-for-logout-all"))
        val request = server.takeRequest()
        assertEquals("/api/v1/auth/logout-all", request.path)
        assertEquals("Bearer rotated-access", request.getHeader("Authorization"))
        assertEquals(0, request.body.size)
        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
    }

    @Test
    fun logoutAllFallsBackToCapturedAccessWhenRefreshIsRejected() = runBlocking {
        val contextStore = InMemoryMobileContextStore()
        val repository = repository(contextStore)

        listOf(204, 401).forEachIndexed { index, logoutAllResponse ->
            val userId = "synthetic-user-$index"
            val schoolId = "school-$index"
            val accessToken = "expired-access-$index"
            val refreshToken = "revoked-refresh-$index"
            server.enqueue(loginResponse(accessToken, refreshToken))
            server.enqueue(MockResponse().setResponseCode(200).setBody(profile(userId, "a$index@example.test", schoolId)))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setResponseCode(logoutAllResponse))

            val activeProfile = repository.login("a$index@example.test", "synthetic-password")
            contextStore.write(activeProfile.id, MobileContext(schoolId, MobileRole.STUDENT))
            assertEquals("/api/v1/auth/mobile/login", server.takeRequest().path)
            assertEquals("/api/v1/auth/me", server.takeRequest().path)

            assertEquals(logoutAllResponse == 204, repository.logoutAll())

            val refreshRequest = server.takeRequest()
            assertEquals("/api/v1/auth/refresh", refreshRequest.path)
            assertTrue(refreshRequest.body.readUtf8().contains(refreshToken))
            val logoutAllRequest = server.takeRequest()
            assertEquals("/api/v1/auth/logout-all", logoutAllRequest.path)
            assertEquals("Bearer $accessToken", logoutAllRequest.getHeader("Authorization"))
            assertEquals(0, logoutAllRequest.body.size)
            assertNull("profile must be cleared when logout-all returns $logoutAllResponse", repository.session.value)
            assertNull("context must be cleared when logout-all returns $logoutAllResponse", contextStore.read(userId))
            assertNull(tokenManager.currentAccessToken())
            assertNull(tokenManager.currentRefreshToken())
            assertNull(store.read())
        }
    }

    @Test
    fun loginWaitsUntilLogoutAllTransitionFinishesAndKeepsNewSession() {
        val logoutAllEntered = CountDownLatch(1)
        val releaseLogoutAll = CountDownLatch(1)
        val loginEntered = CountDownLatch(1)
        val logoutAllCompleted = AtomicBoolean(false)
        val loginObservedLogoutCompletion = AtomicBoolean(false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/auth/refresh" -> refreshResponse("access-a-refreshed", "refresh-a-rotated")
                "/api/v1/auth/logout-all" -> {
                    logoutAllEntered.countDown()
                    if (!releaseLogoutAll.await(5, TimeUnit.SECONDS)) {
                        MockResponse().setResponseCode(504)
                    } else {
                        logoutAllCompleted.set(true)
                        MockResponse().setResponseCode(204)
                    }
                }
                "/api/v1/auth/mobile/login" -> {
                    loginObservedLogoutCompletion.set(logoutAllCompleted.get())
                    loginEntered.countDown()
                    loginResponse("access-b", "refresh-b")
                }
                "/api/v1/auth/me" -> MockResponse().setResponseCode(200)
                    .setBody(profile("user-b", "account-b@example.test", "school-b", "TEACHER"))
                else -> MockResponse().setResponseCode(404)
            }
        }
        tokenManager.install("access-a", "refresh-a")
        val repository = repository()
        val executor = Executors.newFixedThreadPool(2)
        try {
            val pendingLogout = executor.submit<Boolean> { runBlocking { repository.logoutAll() } }
            assertTrue("logout-all request did not start", logoutAllEntered.await(5, TimeUnit.SECONDS))

            val pendingLogin = executor.submit<SessionUser> {
                runBlocking { repository.login("account-b@example.test", "synthetic-password") }
            }
            assertFalse("account B login began before account A logout-all completed", loginEntered.await(200, TimeUnit.MILLISECONDS))

            releaseLogoutAll.countDown()
            assertTrue("account A logout-all failed", pendingLogout.get(5, TimeUnit.SECONDS))
            val accountB = pendingLogin.get(5, TimeUnit.SECONDS)

            assertTrue(loginObservedLogoutCompletion.get())
            assertEquals("user-b", accountB.id)
            assertEquals(accountB, repository.session.value)
            assertEquals("access-b", tokenManager.currentAccessToken())
            assertEquals("refresh-b", tokenManager.currentRefreshToken())
            assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
            assertEquals("/api/v1/auth/logout-all", server.takeRequest().path)
            assertEquals("/api/v1/auth/mobile/login", server.takeRequest().path)
            assertEquals("/api/v1/auth/me", server.takeRequest().path)
            assertEquals("only A received logout-all", 4, server.requestCount)
        } finally {
            releaseLogoutAll.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun profileResponseAfterLogoutCannotRestoreTheSignedOutSession() {
        val profileEntered = CountDownLatch(1)
        val releaseProfile = CountDownLatch(1)
        server.dispatcher = deferredProfileDispatcher(profileEntered, releaseProfile)
        val contextStore = InMemoryMobileContextStore()
        val repository = repository(contextStore)

        runBlocking { repository.login("account-a@example.test", "synthetic-password") }
        contextStore.write("user-a", MobileContext("school-a", MobileRole.STUDENT))
        val executor = Executors.newSingleThreadExecutor()
        try {
            val pendingProfile = executor.submit<Result<SessionUser>> {
                runBlocking { runCatching { repository.refreshProfile() } }
            }
            assertTrue("/auth/me A did not start", profileEntered.await(5, TimeUnit.SECONDS))

            assertEquals(LogoutOutcome.REMOTE_REVOCATION_CONFIRMED, runBlocking { repository.logout() })
            releaseProfile.countDown()
            val staleResult = pendingProfile.get(5, TimeUnit.SECONDS)

            assertTrue(staleResult.exceptionOrNull() is CancellationException)
            assertNull(repository.session.value)
            assertNull(tokenManager.currentAccessToken())
            assertNull(store.read())
            assertNull(contextStore.read("user-a"))
        } finally {
            releaseProfile.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun profileResponseFromAccountACannotOverwriteOrClearReloggedAccountB() {
        val profileEntered = CountDownLatch(1)
        val releaseProfile = CountDownLatch(1)
        server.dispatcher = deferredProfileDispatcher(profileEntered, releaseProfile)
        val contextStore = InMemoryMobileContextStore()
        val repository = repository(contextStore)

        runBlocking { repository.login("account-a@example.test", "synthetic-password") }
        contextStore.write("user-a", MobileContext("school-a", MobileRole.STUDENT))
        val executor = Executors.newSingleThreadExecutor()
        try {
            val pendingProfile = executor.submit<Result<SessionUser>> {
                runBlocking { runCatching { repository.refreshProfile() } }
            }
            assertTrue("/auth/me A did not start", profileEntered.await(5, TimeUnit.SECONDS))

            assertEquals(LogoutOutcome.REMOTE_REVOCATION_CONFIRMED, runBlocking { repository.logout() })
            val accountB = runBlocking { repository.login("account-b@example.test", "synthetic-password") }
            contextStore.write(accountB.id, MobileContext("school-b", MobileRole.TEACHER))
            assertEquals("user-b", accountB.id)
            assertEquals("access-b", tokenManager.currentAccessToken())
            assertEquals("refresh-b", store.read())

            releaseProfile.countDown()
            val staleResult = pendingProfile.get(5, TimeUnit.SECONDS)

            assertTrue(staleResult.exceptionOrNull() is CancellationException)
            assertEquals(accountB, repository.session.value)
            assertEquals("access-b", tokenManager.currentAccessToken())
            assertEquals("refresh-b", store.read())
            assertNull(contextStore.read("user-a"))
            assertEquals(MobileContext("school-b", MobileRole.TEACHER), contextStore.read("user-b"))
        } finally {
            releaseProfile.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun expiredRefreshInvalidationClearsPublishedSessionAndContext() = runBlocking {
        val contextStore = InMemoryMobileContextStore()
        server.enqueue(loginResponse("access-a", "refresh-a"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(profile("user-a", "account-a@example.test", "school-a")))
        val repository = repository(contextStore)
        val accountA = repository.login("account-a@example.test", "synthetic-password")
        contextStore.write(accountA.id, MobileContext("school-a", MobileRole.STUDENT))

        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))
        runCatching { repository.refreshProfile() }

        assertNull(repository.session.value)
        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
        assertNull(contextStore.read(accountA.id))
    }

    @Test
    fun logoutClearsLocallyEvenWhenBackendIsOffline() = runBlocking {
        tokenManager.install("access-offline", "refresh-offline")
        logoutRevoker.online = false

        assertEquals(LogoutOutcome.LOCAL_LOGOUT_REVOCATION_PENDING, repository().logout())

        assertEquals(0, server.requestCount)
        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
        assertEquals(listOf("refresh-offline"), logoutRevoker.pendingTokens)

        tokenManager.install("access-new-session", "refresh-new-session")
        logoutRevoker.online = true
        logoutRevoker.retryPending()
        assertTrue("Pending count=${logoutRevoker.pendingTokens.size}", logoutRevoker.pendingTokens.isEmpty())
        assertEquals("access-new-session", tokenManager.currentAccessToken())
        assertEquals("refresh-new-session", tokenManager.currentRefreshToken())
    }

    @Test
    fun logoutPreservesActiveCredentialsAndContextWhenQueuePersistenceFails() = runBlocking {
        val contextStore = InMemoryMobileContextStore()
        server.enqueue(loginResponse("access-preserved", "refresh-preserved"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(profile("synthetic-user", "a@example.test", "school-a")))
        val repository = repository(contextStore)
        val profile = repository.login("a@example.test", "synthetic-password")
        contextStore.write(profile.id, MobileContext("school-a", MobileRole.STUDENT))
        logoutRevoker.persistAllowed = false

        assertEquals(LogoutOutcome.SESSION_PRESERVED_REVOCATION_NOT_QUEUED, repository.logout())

        assertEquals("access-preserved", tokenManager.currentAccessToken())
        assertEquals("refresh-preserved", tokenManager.currentRefreshToken())
        assertEquals(profile, repository.session.value)
        assertEquals(
            MobileContext("school-a", MobileRole.STUDENT),
            contextStore.read(profile.id)
        )
        assertTrue(logoutRevoker.pendingTokens.isEmpty())
        assertEquals("failed queue must not send mobile logout", 2, server.requestCount)
    }

    @Test
    fun missingRefreshClearsActiveLocalSessionAndReportsRemoteRevocationUnavailable() = runBlocking {
        val contextStore = InMemoryMobileContextStore()
        server.enqueue(loginResponse("access-without-refresh", "refresh-to-remove"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(profile("synthetic-user", "a@example.test", "school-a")))
        val repository = repository(contextStore)
        val profile = repository.login("a@example.test", "synthetic-password")
        contextStore.write(profile.id, MobileContext("school-a", MobileRole.STUDENT))
        store.clear()

        assertEquals(LogoutOutcome.LOCAL_LOGOUT_REMOTE_REVOCATION_UNAVAILABLE, repository.logout())

        assertNull(tokenManager.currentAccessToken())
        assertNull(tokenManager.currentRefreshToken())
        assertNull(repository.session.value)
        assertNull(contextStore.read(profile.id))
        assertTrue(logoutRevoker.pendingTokens.isEmpty())
        assertEquals("missing refresh must not send mobile logout", 2, server.requestCount)
    }

    @Test
    fun logoutWithNoActiveSessionDoesNotCallRemoteRevocation() = runBlocking {
        assertEquals(LogoutOutcome.NO_ACTIVE_SESSION, repository().logout())

        assertEquals(0, server.requestCount)
        assertNull(tokenManager.currentAccessToken())
        assertNull(store.read())
    }

    @Test
    fun logoutWaitsForLogoutAllSuccessOrFailureAndCannotLeaveStaleSession() {
        assertLogoutSerializesAfterLogoutAll(responseCode = 204, expectedLogoutAll = true)
        assertLogoutSerializesAfterLogoutAll(responseCode = 500, expectedLogoutAll = false)
    }

    private fun assertLogoutSerializesAfterLogoutAll(responseCode: Int, expectedLogoutAll: Boolean) {
        val contextStore = InMemoryMobileContextStore()
        val initialRequestCount = server.requestCount
        val logoutAllEntered = CountDownLatch(1)
        val releaseLogoutAll = CountDownLatch(1)
        val mobileLogoutCount = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/auth/mobile/login" -> loginResponse("access-a", "refresh-a")
                "/api/v1/auth/me" -> profileResponse("user-a", "a@example.test", "school-a")
                "/api/v1/auth/refresh" -> refreshResponse("access-a-rotated", "refresh-a-rotated")
                "/api/v1/auth/logout-all" -> {
                    logoutAllEntered.countDown()
                    if (!releaseLogoutAll.await(5, TimeUnit.SECONDS)) MockResponse().setResponseCode(504)
                    else MockResponse().setResponseCode(responseCode)
                }
                "/api/v1/auth/mobile/logout" -> {
                    mobileLogoutCount.incrementAndGet()
                    MockResponse().setResponseCode(204)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        val repository = repository(contextStore)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val profile = runBlocking { repository.login("a@example.test", "synthetic-password") }
            contextStore.write(profile.id, MobileContext("school-a", MobileRole.STUDENT))
            val logoutAll = executor.submit<Boolean> { runBlocking { repository.logoutAll() } }
            assertTrue("logout-all did not reach server", logoutAllEntered.await(5, TimeUnit.SECONDS))

            val logout = executor.submit<LogoutOutcome> { runBlocking { repository.logout() } }
            assertFalse("individual logout must wait for logout-all", logout.isDone)
            releaseLogoutAll.countDown()

            assertEquals(expectedLogoutAll, logoutAll.get(5, TimeUnit.SECONDS))
            assertEquals(LogoutOutcome.NO_ACTIVE_SESSION, logout.get(5, TimeUnit.SECONDS))
            assertEquals(0, mobileLogoutCount.get())
            assertEquals("user-a", profile.id)
            assertNull(repository.session.value)
            assertNull(tokenManager.currentAccessToken())
            assertNull(tokenManager.currentRefreshToken())
            assertNull(contextStore.read(profile.id))
            assertEquals(initialRequestCount + 4, server.requestCount)
        } finally {
            releaseLogoutAll.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun mobileLogoutWithExpiredAccessUsesRefreshOnlyAndDoesNotSendBearer() = runBlocking {
        tokenManager.install("expired-access", "refresh-expired-access")
        server.enqueue(MockResponse().setResponseCode(204))

        assertEquals(LogoutOutcome.REMOTE_REVOCATION_CONFIRMED, repository().logout())

        val request = server.takeRequest()
        assertEquals("/api/v1/auth/mobile/logout", request.path)
        assertNull(request.getHeader("Authorization"))
        assertTrue(request.body.readUtf8().contains("refresh-expired-access"))
        assertNull(tokenManager.currentAccessToken())
    }

    @Test
    fun pendingLogoutForPreviousSessionNeverReplacesOrAuthenticatesNextSession() = runBlocking {
        tokenManager.install("old-access", "old-session-refresh")
        logoutRevoker.online = false
        assertEquals(LogoutOutcome.LOCAL_LOGOUT_REVOCATION_PENDING, repository().logout())

        tokenManager.install("new-access", "new-session-refresh")
        logoutRevoker.online = true
        logoutRevoker.retryPending()

        assertEquals("new-session-refresh", tokenManager.currentRefreshToken())
        assertEquals("new-session-refresh", tokenManager.currentRefreshToken())
        assertTrue(logoutRevoker.pendingTokens.isEmpty())
    }

    @Test
    fun authenticatedRequestRetriesOnlyOnceAfter401() {
        tokenManager.install("expired-access", "refresh-for-retry")
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(refreshResponse("rotated-access", "rotated-refresh"))
        server.enqueue(MockResponse().setResponseCode(401))
        val client = OkHttpClient.Builder()
            .addInterceptor(AuthTokenInterceptor(tokenManager))
            .authenticator(SessionAuthenticator(tokenManager))
            .build()

        val response = client.newCall(Request.Builder().url(server.url("/api/v1/protected")).build()).execute()
        response.close()

        assertEquals(401, response.code)
        assertEquals(3, server.requestCount)
        assertEquals("/api/v1/protected", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("/api/v1/protected", server.takeRequest().path)
    }

    @Test
    fun malformedHttpErrorBodyRemainsTypedWithoutInventedErrorFields() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("{broken"))

        val failure = assertThrows(ApiFailure.Http::class.java) {
            runBlocking { repository().login("synthetic@example.test", "synthetic-password") }
        }

        assertEquals(400, failure.statusCode)
        assertNull(failure.error)
    }

    @Test
    fun documentedHttpErrorBodyMapsExactEnvelopeAndPolymorphicMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody(
            """{"statusCode":401,"message":["Unauthorized"],"path":"/api/v1/auth/mobile/login","timestamp":"2026-11-29T00:00:00.000Z","extra":"ignored"}"""
        ))

        val failure = assertThrows(ApiFailure.Http::class.java) {
            runBlocking { repository().login("synthetic@example.test", "synthetic-password") }
        }

        assertEquals(401, failure.statusCode)
        assertEquals(401, failure.error?.statusCode)
        assertEquals("/api/v1/auth/mobile/login", failure.error?.path)
        assertEquals(json.parseToJsonElement("[\"Unauthorized\"]"), failure.error?.message)
    }

    @Test
    fun offlineAndTimeoutAreTypedTransportFailures() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val offline = assertThrows(ApiFailure.Transport::class.java) {
            runBlocking { repository().login("synthetic@example.test", "synthetic-password") }
        }
        assertTrue(offline.original is IOException)

        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val shortTimeoutApi = retrofit(
            server.url("/api/v1/").toString(),
            OkHttpClient.Builder().callTimeout(100, TimeUnit.MILLISECONDS).build()
        ).create(AuthApi::class.java)
        val timeoutRepository = AuthRepositoryImpl(
            shortTimeoutApi,
            sessionApi(),
            tokenManager,
            logoutRevoker,
            json
        )
        val timeout = assertThrows(ApiFailure.Transport::class.java) {
            runBlocking { timeoutRepository.login("synthetic@example.test", "synthetic-password") }
        }
        assertTrue(timeout.original is IOException)
    }

    private fun repository(
        contextStore: MobileContextStore? = null,
    ): AuthRepositoryImpl = AuthRepositoryImpl(authApi, sessionApi(), tokenManager, logoutRevoker, json, contextStore)

    private fun syntheticOfflineContext() = OfflineContext(
        userId = "123e4567-e89b-42d3-a456-426614174000",
        sessionId = "123e4567-e89b-42d3-a456-426614174001",
        deviceThumbprint = "A".repeat(43),
        institutionId = "123e4567-e89b-42d3-a456-426614174002",
        role = "STUDENT",
        studentId = "123e4567-e89b-42d3-a456-426614174003",
        authVersion = 1,
        contextRevision = "B".repeat(43),
    )

    private fun deferredProfileDispatcher(
        profileEntered: CountDownLatch,
        releaseProfile: CountDownLatch
    ): Dispatcher {
        val profileARequests = AtomicInteger()
        return object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/auth/mobile/login" -> {
                    val accountA = request.body.readUtf8().contains("account-a@example.test")
                    loginResponse(if (accountA) "access-a" else "access-b", if (accountA) "refresh-a" else "refresh-b")
                }
                "/api/v1/auth/me" -> when (request.getHeader("Authorization")) {
                    "Bearer access-a" -> {
                        if (profileARequests.incrementAndGet() == 2) {
                            profileEntered.countDown()
                            if (!releaseProfile.await(5, TimeUnit.SECONDS)) {
                                MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                            } else {
                                profileResponse("user-a", "account-a@example.test", "school-a")
                            }
                        } else {
                            profileResponse("user-a", "account-a@example.test", "school-a")
                        }
                    }
                    "Bearer access-b" -> profileResponse("user-b", "account-b@example.test", "school-b", "TEACHER")
                    else -> MockResponse().setResponseCode(401)
                }
                "/api/v1/auth/mobile/logout" -> MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    private fun loginResponse(access: String, refresh: String) = MockResponse()
        .setResponseCode(200)
        .setBody("""{"accessToken":"$access","refreshToken":"$refresh","expiresIn":"15m","sessionScope":"MOBILE"}""")

    private fun profileResponse(userId: String, email: String, schoolId: String, role: String = "STUDENT") = MockResponse()
        .setResponseCode(200)
        .setBody(profile(userId, email, schoolId, role))

    private fun profile(userId: String, email: String, schoolId: String, role: String = "STUDENT"): String =
        """{"id":"$userId","email":"$email","firstName":"Synthetic","lastName":"User","phone":null,"status":"ACTIVE","memberships":[{"schoolId":"$schoolId","status":"ACTIVE","school":{"id":"$schoolId","name":"School","isActive":true}}],"userRoles":[{"role":"$role","schoolId":"$schoolId"}]}"""

    private class InMemoryMobileContextStore : MobileContextStore {
        private val contexts = mutableMapOf<String, MobileContext>()
        override fun read(userId: String): MobileContext? = contexts[userId]
        override fun write(userId: String, context: MobileContext) { contexts[userId] = context }
        override fun clear() { contexts.clear() }
    }

    private fun sessionApi(baseClient: OkHttpClient = OkHttpClient()): SessionApi {
        return retrofit(server.url("/api/v1/").toString(), sessionClient(baseClient)).create(SessionApi::class.java)
    }

    private fun sessionClient(baseClient: OkHttpClient = OkHttpClient()): OkHttpClient =
        baseClient.newBuilder().retryOnConnectionFailure(false)
            .addInterceptor(AuthTokenInterceptor(tokenManager))
            .authenticator(SessionAuthenticator(tokenManager)).build()

    private fun refreshResponse(access: String, refresh: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setBody("""{"accessToken":"$access","refreshToken":"$refresh","expiresIn":"15m","sessionId":"synthetic-id","sessionScope":"MOBILE"}""")

    private fun activeProfile(): String = """{"id":"synthetic-user","email":"student@example.test","firstName":"Test","lastName":"Student","phone":null,"status":"ACTIVE","memberships":[{"schoolId":"synthetic-school","status":"ACTIVE","school":{"id":"synthetic-school","name":"Test School","isActive":true}}],"userRoles":[{"role":"STUDENT","schoolId":"synthetic-school"}]}"""

    private fun retrofit(baseUrl: String, client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    private class InMemoryRefreshTokenStore : RefreshTokenStore {
        @Volatile private var refreshToken: String? = null
        override fun read(): String? = refreshToken
        override fun write(refreshToken: String) { this.refreshToken = refreshToken }
        override fun clear() { refreshToken = null }
    }

    private class TestPendingMobileLogoutRevoker(private val api: AuthApi) : PendingMobileLogoutRevoker {
        val pendingTokens = mutableListOf<String>()
        var online = true
        var persistAllowed = true

        override suspend fun revoke(refreshToken: String, onPersisted: () -> Unit): RevocationOutcome {
            if (!persistAllowed) return RevocationOutcome.NOT_QUEUED
            if (refreshToken !in pendingTokens) pendingTokens += refreshToken
            onPersisted()
            if (!online) return RevocationOutcome.QUEUED_PENDING
            val response = runCatching { api.mobileLogout(com.wokant.luminostudy.auth.data.remote.RefreshRequestDto(refreshToken)) }.getOrNull()
            if (response?.code() == 204) {
                pendingTokens.remove(refreshToken)
                return RevocationOutcome.REMOTE_CONFIRMED
            }
            return RevocationOutcome.QUEUED_PENDING
        }

        override suspend fun retryPending() {
            if (online) pendingTokens.clear()
        }
    }
}
