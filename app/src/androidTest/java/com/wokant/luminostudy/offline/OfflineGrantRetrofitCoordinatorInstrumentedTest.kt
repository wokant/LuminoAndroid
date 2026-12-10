package com.wokant.luminostudy.offline

import android.content.Context
import android.security.NetworkSecurityPolicy
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.data.remote.ConfiguredAuthApi
import com.wokant.luminostudy.auth.data.security.RefreshTokenStore
import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.di.NetworkModule
import com.wokant.luminostudy.network.AuthTokenInterceptor
import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.SessionAuthenticator
import com.wokant.luminostudy.studentdashboard.data.GrantBoundOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicSnapshotCodec
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAcademicPeriodDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradesResponseDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Response as OkHttpResponse
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigInteger
import java.net.InetAddress
import java.io.IOException
import java.security.AlgorithmParameters
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.PrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPublicKeySpec
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Provider

/** Exercises the production Retrofit adapter and coordinator over synthetic loopback HTTP. */
@RunWith(AndroidJUnit4::class)
class OfflineGrantRetrofitCoordinatorInstrumentedTest {
    private lateinit var server: MockWebServer
    private lateinit var backend: SyntheticGrantHttpBackend
    private lateinit var database: OfflinePersistenceDatabase
    private lateinit var snapshotStore: OfflineSnapshotStore
    private lateinit var deviceKeys: AndroidOfflineKeyStore
    private lateinit var context: OfflineContext
    private var testCreatedDeviceAlias = false
    private val transportEvents = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        deviceKeys = AndroidOfflineKeyStore()
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val deviceAlias = "lumino.offline.device.v1"
        val preexistingDeviceAlias = keyStore.containsAlias(deviceAlias)
        if (preexistingDeviceAlias) {
            val privateKey = keyStore.getKey(deviceAlias, null) as? PrivateKey
            assumeTrue("Preserving an unreadable pre-existing device alias", privateKey != null)
            val info = KeyFactory.getInstance(privateKey!!.algorithm, "AndroidKeyStore")
                .getKeySpec(privateKey, KeyInfo::class.java)
            val hardwareBacked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                    info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
            } else {
                info.isInsideSecureHardware
            }
            assumeTrue("Pixel Keystore cannot provide the hardware-backed device key required by product policy", hardwareBacked)
        }
        // The package is uniquely suffixed for this authorized run; never clear keys in .dev.
        database = Room.inMemoryDatabaseBuilder(app, OfflinePersistenceDatabase::class.java).build()
        snapshotStore = OfflineSnapshotStore(
            database = database,
            keys = TestOnlyMemoryCryptoKeyProvider(),
            time = TestOfflineTimeSource(),
            grantVerifier = OfflineGrantVerifier(OfflineTrustedJwksSource { null }),
            denialMarker = TestOfflineDenialMarker(),
        )
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val devicePublicKey = deviceKeys.devicePublicJwk()
        testCreatedDeviceAlias = !preexistingDeviceAlias
        context = OfflineContext(
            userId = "123e4567-e89b-42d3-a456-426614174000",
            sessionId = "123e4567-e89b-42d3-a456-426614174002",
            deviceThumbprint = devicePublicKey.thumbprint,
            institutionId = "123e4567-e89b-42d3-a456-426614174003",
            role = MobileRole.STUDENT.name,
            studentId = "123e4567-e89b-42d3-a456-426614174004",
            authVersion = 7,
            contextRevision = b64(ByteArray(32) { 0x4b }),
        )
        backend = SyntheticGrantHttpBackend(context)
        server.dispatcher = backend
    }

    @After
    fun tearDown() = runBlocking {
        runCatching { snapshotStore.invalidateAll() }
        runCatching { database.close() }
        runCatching { server.shutdown() }
        // This test runs only in its dedicated, newly installed applicationId suffix.
        if (testCreatedDeviceAlias) runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("lumino.offline.device.v1")
        }
    }

    @Test
    fun gradesGrantUsesRetrofitHttpBindsPeriodAndStopsAfterJtiRevocation() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.wokant.luminostudy.dev.sp02physical.ls0505", app.packageName)
        val loopbackCleartextAllowed = NetworkSecurityPolicy.getInstance()
            .isCleartextTrafficPermitted("127.0.0.1")
        assertTrue("target_process_loopback_cleartext=$loopbackCleartextAllowed", loopbackCleartextAllowed)
        val selected = MobileContext(context.institutionId, MobileRole.STUDENT)
        val user = SessionUser(
            id = context.userId,
            email = "",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership(context.institutionId, "Synthetic school", setOf(MobileRole.STUDENT))),
        )
        val contextStore = object : MobileContextStore {
            override fun read(userId: String) = selected.takeIf { userId == context.userId }
            override fun write(userId: String, context: MobileContext) = Unit
            override fun clear() = Unit
        }
        val resolver = GrantBoundOfflineAcademicContextResolver({ user }, { selected })
        // MockWebServer's URL helper uses the canonical hostname (often "localhost").
        // The isolated app variant intentionally allowlists only the numeric loopback IP.
        val loopbackApiBaseUrl = "http://127.0.0.1:${server.port}/api/v1/"
        val json = Json { ignoreUnknownKeys = false }
        val rawClient = NetworkModule.rawHttpClient().newBuilder()
            .eventListener(object : EventListener() {
                override fun callStart(call: Call) {
                    transportEvents += "start:${call.request().url.encodedPath}"
                }

                override fun responseHeadersEnd(call: Call, response: OkHttpResponse) {
                    transportEvents += "response:${response.code}"
                }

                override fun callFailed(call: Call, ioe: IOException) {
                    transportEvents += "failed:${ioe.javaClass.simpleName}"
                }
            })
            .build()
        val sessionTokenManager = SessionTokenManager(
            TestRefreshTokenStore(),
            ConfiguredAuthApi(loopbackApiBaseUrl, json, rawClient),
        )
        sessionTokenManager.install(SYNTHETIC_ACCESS_TOKEN, SYNTHETIC_REFRESH_TOKEN)
        val sessionHttpClient = NetworkModule.sessionHttpClient(
            rawClient,
            AuthTokenInterceptor(sessionTokenManager),
            SessionAuthenticator(sessionTokenManager),
        )
        val api = ConfiguredOfflineGrantApi(
            configuredBaseUrl = loopbackApiBaseUrl,
            json = json,
            client = Provider { sessionHttpClient },
        )
        val coordinator = BackendOfflineGrantCoordinator(
            api = api,
            trust = BackendOfflineGrantTrust(api),
            deviceKeys = deviceKeys,
            snapshotStore = snapshotStore,
            contextResolver = resolver,
            contextStore = contextStore,
        )
        val periodId = "123e4567-e89b-42d3-a456-426614174105"
        val partition = OfflinePartition(context, OfflineModule.GRADES, periodId)

        val rootContextAuthorized = coordinator.authorizeOnlineContext(context.userId, context.institutionId, MobileRole.STUDENT)
        assertTrue(
            "root grant rejected; package=${app.packageName}; loopbackCleartext=$loopbackCleartextAllowed; transport=$transportEvents; requestCount=${server.requestCount}; events=${backend.events}; failures=${backend.failures}",
            rootContextAuthorized,
        )
        resolver.currentFor(com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext(context.institutionId))
            .also { assertEquals(context, it) }
        assertTrue(coordinator.authorizeOnlineScope(context, OfflineModule.GRADES, periodId))
        assertTrue(snapshotStore.activateFromStoredGrant(partition))

        val grades = ApiStudentGradesResponseDto(
            enrollment = null,
            academicYear = null,
            periods = listOf(ApiStudentGradeAcademicPeriodDto(periodId, "Synthetic period", "2026-01-01", "2026-03-31", false)),
            items = emptyList(),
            summary = emptyList(),
        )
        val encodedGrades = OfflineAcademicSnapshotCodec.encodeGrades(grades, periodId, null)
        snapshotStore.save(partition, encodedGrades, System.currentTimeMillis())
        assertEquals("Synthetic period", OfflineAcademicSnapshotCodec.decodeGrades(
            assertNotNullAndReturn(snapshotStore.read(partition)?.allowlistedPayload), periodId,
        ).periods.single().name)

        // The next authorization first sees the root grant as active, then the Grades JTI revoked.
        assertFalse(coordinator.authorizeOnlineScope(context, OfflineModule.GRADES, periodId))
        assertEquals(null, snapshotStore.read(partition))
        assertEquals(null, snapshotStore.authorizedGrantId(partition))

        assertTrue(backend.failures.joinToString(), backend.failures.isEmpty())
        assertEquals(
            listOf("GET /api/v1/auth/mobile/offline-keys", "POST /api/v1/auth/mobile/offline-grants/challenge",
                "POST /api/v1/auth/mobile/offline-grants", "POST /api/v1/auth/mobile/offline-grants/status",
                "GET /api/v1/auth/mobile/offline-keys", "POST /api/v1/auth/mobile/offline-grants/challenge",
                "POST /api/v1/auth/mobile/offline-grants", "POST /api/v1/auth/mobile/offline-grants/status",
                "POST /api/v1/auth/mobile/offline-grants/status"),
            backend.events.map { "${it.method} ${it.path}" },
        )
        assertEquals(2, backend.challengeScopes.size)
        assertEquals(setOf("subjects", "schedule"), backend.challengeScopes[0].modules)
        assertEquals(null, backend.challengeScopes[0].academicPeriodId)
        assertEquals(setOf("grades"), backend.challengeScopes[1].modules)
        assertEquals(periodId, backend.challengeScopes[1].academicPeriodId)
        assertEquals(2, backend.validProofCount)
        assertEquals(listOf("ACTIVE", "ACTIVE", "REVOKED"), backend.statusResults)
        assertEquals(9, backend.sessionAuthorizationResults.size)
        assertTrue("all grant API requests must carry the synthetic session authorization",
            backend.sessionAuthorizationResults.all { it })
        assertTrue("all HTTP grant calls must include an institution header", backend.schoolHeaders.isNotEmpty())
        assertTrue("all HTTP grant calls must stay bound to the authorized institution",
            backend.schoolHeaders.all { it == context.institutionId })
        assertTrue("the synthetic API must use allowlisted numeric loopback", ApiBaseUrl.requireConfigured(loopbackApiBaseUrl)
            .startsWith("http://127.0.0.1:"))
    }

    @Test
    fun attendanceGrantUsesRetrofitHttpBindsPeriodAndStopsAfterJtiRevocation() = runBlocking {
        backend = SyntheticGrantHttpBackend(context, OfflineModule.ATTENDANCE)
        server.dispatcher = backend
        val app = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.wokant.luminostudy.dev.sp02physical.ls0505", app.packageName)
        val loopbackCleartextAllowed = NetworkSecurityPolicy.getInstance()
            .isCleartextTrafficPermitted("127.0.0.1")
        assertTrue("target_process_loopback_cleartext=$loopbackCleartextAllowed", loopbackCleartextAllowed)
        val selected = MobileContext(context.institutionId, MobileRole.STUDENT)
        val user = SessionUser(
            id = context.userId,
            email = "",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership(context.institutionId, "Synthetic school", setOf(MobileRole.STUDENT))),
        )
        val contextStore = object : MobileContextStore {
            override fun read(userId: String) = selected.takeIf { userId == context.userId }
            override fun write(userId: String, context: MobileContext) = Unit
            override fun clear() = Unit
        }
        val resolver = GrantBoundOfflineAcademicContextResolver({ user }, { selected })
        val loopbackApiBaseUrl = "http://127.0.0.1:${server.port}/api/v1/"
        val json = Json { ignoreUnknownKeys = false }
        val rawClient = NetworkModule.rawHttpClient().newBuilder()
            .eventListener(object : EventListener() {
                override fun callStart(call: Call) {
                    transportEvents += "start:${call.request().url.encodedPath}"
                }

                override fun responseHeadersEnd(call: Call, response: OkHttpResponse) {
                    transportEvents += "response:${response.code}"
                }

                override fun callFailed(call: Call, ioe: IOException) {
                    transportEvents += "failed:${ioe.javaClass.simpleName}"
                }
            })
            .build()
        val sessionTokenManager = SessionTokenManager(
            TestRefreshTokenStore(),
            ConfiguredAuthApi(loopbackApiBaseUrl, json, rawClient),
        )
        sessionTokenManager.install(SYNTHETIC_ACCESS_TOKEN, SYNTHETIC_REFRESH_TOKEN)
        val sessionHttpClient = NetworkModule.sessionHttpClient(
            rawClient,
            AuthTokenInterceptor(sessionTokenManager),
            SessionAuthenticator(sessionTokenManager),
        )
        val api = ConfiguredOfflineGrantApi(
            configuredBaseUrl = loopbackApiBaseUrl,
            json = json,
            client = Provider { sessionHttpClient },
        )
        val coordinator = BackendOfflineGrantCoordinator(
            api = api,
            trust = BackendOfflineGrantTrust(api),
            deviceKeys = deviceKeys,
            snapshotStore = snapshotStore,
            contextResolver = resolver,
            contextStore = contextStore,
        )
        val periodId = "123e4567-e89b-42d3-a456-426614174106"
        val partition = OfflinePartition(context, OfflineModule.ATTENDANCE, periodId)

        assertTrue(coordinator.authorizeOnlineContext(context.userId, context.institutionId, MobileRole.STUDENT))
        assertTrue(coordinator.authorizeOnlineScope(context, OfflineModule.ATTENDANCE, periodId))
        assertTrue(snapshotStore.activateFromStoredGrant(partition))
        val canary = "SYNTHETIC_ATTENDANCE_SNAPSHOT".toByteArray()
        snapshotStore.save(partition, canary, System.currentTimeMillis())
        assertEquals(canary.toList(), snapshotStore.read(partition)?.allowlistedPayload?.toList())

        assertFalse(coordinator.authorizeOnlineScope(context, OfflineModule.ATTENDANCE, periodId))
        assertEquals(null, snapshotStore.read(partition))
        assertEquals(null, snapshotStore.authorizedGrantId(partition))

        assertTrue(backend.failures.joinToString(), backend.failures.isEmpty())
        assertEquals(9, backend.events.size)
        assertEquals(listOf("schedule", "subjects"), backend.challengeScopes[0].modules.sorted())
        assertEquals(null, backend.challengeScopes[0].academicPeriodId)
        assertEquals(setOf("attendance"), backend.challengeScopes[1].modules)
        assertEquals(periodId, backend.challengeScopes[1].academicPeriodId)
        assertEquals(2, backend.validProofCount)
        assertEquals(listOf("ACTIVE", "ACTIVE", "REVOKED"), backend.statusResults)
        assertEquals(9, backend.sessionAuthorizationResults.size)
        assertTrue(backend.sessionAuthorizationResults.all { it })
        assertTrue(backend.schoolHeaders.isNotEmpty())
        assertTrue(backend.schoolHeaders.all { it == context.institutionId })
        assertTrue(ApiBaseUrl.requireConfigured(loopbackApiBaseUrl).startsWith("http://127.0.0.1:"))
    }

    private class SyntheticGrantHttpBackend(
        private val context: OfflineContext,
        private val scopedModule: OfflineModule = OfflineModule.GRADES,
    ) : Dispatcher() {
        private val signer = SyntheticBackendSigner()
        private val challenges = mutableMapOf<String, PendingChallenge>()
        private var rootJti: String? = null
        private var scopedJti: String? = null
        val failures = CopyOnWriteArrayList<String>()
        val events = CopyOnWriteArrayList<HttpEvent>()
        val challengeScopes = CopyOnWriteArrayList<RequestedScope>()
        val statusResults = CopyOnWriteArrayList<String>()
        val schoolHeaders = CopyOnWriteArrayList<String>()
        val sessionAuthorizationResults = CopyOnWriteArrayList<Boolean>()
        @Volatile var validProofCount = 0
            private set

        override fun dispatch(request: RecordedRequest): MockResponse = try {
            val path = request.path ?: error("missing_path")
            val school = request.getHeader("X-School-Id")
            val authorized = request.getHeader("Authorization") == "Bearer $SYNTHETIC_ACCESS_TOKEN"
            sessionAuthorizationResults += authorized
            if (!authorized) {
                MockResponse().setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody("{\"error\":\"synthetic_session_required\"}")
            } else when {
                request.method == "GET" && path == "/api/v1/auth/mobile/offline-keys" -> {
                    events += HttpEvent(request.method!!, path)
                    jsonResponse(signer.jwks())
                }
                request.method == "POST" && path == "/api/v1/auth/mobile/offline-grants/challenge" -> {
                    require(school == context.institutionId) { "wrong_school_header" }
                    schoolHeaders += school!!
                    val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                    val device = body.getValue("devicePublicKey").jsonObject
                    val publicKey = devicePublicKey(device)
                    val thumbprint = deviceThumbprint(device)
                    require(thumbprint == context.deviceThumbprint) { "device_thumbprint_mismatch" }
                    val modules = body.getValue("modules").jsonArray.map { it.jsonPrimitive.content }.toSet()
                    val filtersElement = body["filters"]
                    val period = if (filtersElement == null || filtersElement == JsonNull) null else
                        filtersElement.jsonObject["academicPeriodId"]?.jsonPrimitive?.content
                    val challengeId = UUID.randomUUID().toString()
                    val payload = "synthetic-challenge:$challengeId:${UUID.randomUUID()}:${context.deviceThumbprint}"
                    val nonce = b64(ByteArray(32).also(java.security.SecureRandom()::nextBytes))
                    challenges[challengeId] = PendingChallenge(payload, publicKey, RequestedScope(modules, period))
                    challengeScopes += RequestedScope(modules, period)
                    events += HttpEvent(request.method!!, path)
                    jsonResponse(
                        """{"challengeId":"$challengeId","nonce":"$nonce","payloadToSign":"$payload","expiresAt":"${Instant.now().plusSeconds(120)}","deviceThumbprint":"$thumbprint"}""",
                    )
                }
                request.method == "POST" && path == "/api/v1/auth/mobile/offline-grants" -> {
                    require(school == context.institutionId) { "wrong_school_header" }
                    schoolHeaders += school!!
                    val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                    val challengeId = body.getValue("challengeId").jsonPrimitive.content
                    val challenge = challenges.remove(challengeId) ?: error("unknown_challenge")
                    require(verifyDeviceProof(challenge.payload, body.getValue("proof").jsonPrimitive.content, challenge.deviceKey)) {
                        "invalid_device_proof"
                    }
                    validProofCount += 1
                    val compact = signer.issue(context, challenge.scope)
                    val jti = signer.jti(compact)
                    if (challenge.scope.modules == setOf(scopedModule.wireValue)) scopedJti = jti else rootJti = jti
                    events += HttpEvent(request.method!!, path)
                    jsonResponse(
                        """{"grant":"$compact","issuedAt":"${Instant.now()}","expiresAt":"${Instant.now().plusSeconds(28800)}","maxOfflineSeconds":28800}""",
                    )
                }
                request.method == "POST" && path == "/api/v1/auth/mobile/offline-grants/status" -> {
                    require(school == context.institutionId) { "wrong_school_header" }
                    schoolHeaders += school!!
                    val jti = Json.parseToJsonElement(request.body.readUtf8()).jsonObject.getValue("jti").jsonPrimitive.content
                    val result = when (jti) {
                        rootJti -> "ACTIVE"
                        scopedJti -> "REVOKED"
                        else -> error("unexpected_jti")
                    }
                    statusResults += result
                    events += HttpEvent(request.method!!, path)
                    jsonResponse("""{"active":${result == "ACTIVE"},"reason":${if (result == "ACTIVE") "null" else "\"REVOKED\""},"checkedAt":"${Instant.now()}"}""")
                }
                else -> error("unexpected_route")
            }
        } catch (failure: Throwable) {
            failures += failure.message?.take(120) ?: "synthetic_http_failure"
            MockResponse().setResponseCode(400).setHeader("Content-Type", "application/json")
                .setBody("{\"error\":\"synthetic_test_request_rejected\"}")
        }

        private fun jsonResponse(body: String) = MockResponse().setResponseCode(200)
            .setHeader("Content-Type", "application/json").setBody(body)
    }

    private data class PendingChallenge(val payload: String, val deviceKey: ECPublicKey, val scope: RequestedScope)
    private data class RequestedScope(val modules: Set<String>, val academicPeriodId: String?)
    private data class HttpEvent(val method: String, val path: String)

    private class SyntheticBackendSigner {
        private val pair: KeyPair = KeyPairGenerator.getInstance("EC")
            .apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        private val publicKey = pair.public as ECPublicKey
        private val kid = b64(MessageDigest.getInstance("SHA-256").digest(publicKey.encoded))
        private val x = b64(fixed(publicKey.w.affineX))
        private val y = b64(fixed(publicKey.w.affineY))
        private val canonicalJwk = """{"kty":"EC","crv":"P-256","x":"$x","y":"$y","kid":"$kid","use":"sig","alg":"ES256"}"""
        private val version = b64(MessageDigest.getInstance("SHA-256").digest("[$canonicalJwk]".toByteArray()))

        fun jwks() = """{"version":"$version","keys":[$canonicalJwk]}"""

        fun issue(context: OfflineContext, scope: RequestedScope): String {
            val modules = scope.modules.sorted().joinToString(",") { module ->
                val filters = scope.academicPeriodId?.let { "\"academicPeriodId\":\"$it\"" }.orEmpty()
                """{"module":"$module","methods":["GET"],"filters":{$filters}}"""
            }
            val iat = System.currentTimeMillis() / 1000
            val jti = UUID.randomUUID().toString()
            val header = b64("""{"alg":"ES256","kid":"$kid","typ":"lumino-offline-grant+jwt"}""".toByteArray())
            val payload = b64(
                """{"iss":"lumino-backend","aud":"lumino-mobile-offline","v":1,"jti":"$jti","iat":$iat,"nbf":$iat,"exp":${iat + 28800},"sub":"${context.userId}","sid":"${context.sessionId}","cnf":{"jkt":"${context.deviceThumbprint}"},"schoolId":"${context.institutionId}","role":"STUDENT","studentId":"${context.studentId}","authVersion":${context.authVersion},"contextRevision":"${context.contextRevision}","modules":[$modules],"scope":"READ_ONLY_LOCAL"}""".toByteArray(),
            )
            val signed = "$header.$payload"
            val signature = Signature.getInstance("SHA256withECDSA").apply {
                initSign(pair.private)
                update(signed.toByteArray(Charsets.US_ASCII))
            }.sign()
            return "$signed.${b64(derToRaw(signature))}"
        }

        fun jti(compact: String): String = Json.parseToJsonElement(
            String(Base64.decode(compact.split('.')[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)),
        ).jsonObject.getValue("jti").jsonPrimitive.content
    }

    private class TestOfflineTimeSource : OfflineTimeSource {
        override fun wallClockMillis() = System.currentTimeMillis()
        override fun elapsedRealtimeMillis() = SystemClock.elapsedRealtime()
        override fun bootCount() = 1L
    }

    private class TestRefreshTokenStore : RefreshTokenStore {
        private var token: String? = null

        override fun read(): String? = token
        override fun write(refreshToken: String) { token = refreshToken }
        override fun clear() { token = null }
    }

    /** In-memory test-only encryption keeps this HTTP test independent from persistent Keystore aliases. */
    private class TestOnlyMemoryCryptoKeyProvider : OfflineCryptoKeyProvider {
        private val keys = mutableMapOf<String, ByteArray>()
        private val indexKey = ByteArray(32).also(java.security.SecureRandom()::nextBytes)

        override fun encryptNewRecord(plainText: ByteArray, aad: ByteArray): Pair<String, OfflineCiphertext> {
            val alias = "android-test-${UUID.randomUUID()}"
            val key = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
            keys[alias] = key
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            cipher.updateAAD(aad)
            return alias to OfflineCiphertext(cipher.iv, cipher.doFinal(plainText))
        }

        override fun decryptRecord(alias: String, nonce: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray {
            val key = keys[alias] ?: throw OfflinePersistenceUnavailableException()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(cipherText)
        }

        override fun opaquePartitionTag(canonicalPartition: ByteArray): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(indexKey, "HmacSHA256"))
            return b64(mac.doFinal(canonicalPartition))
        }

        override fun deleteRecordKey(alias: String) { keys.remove(alias) }
        override fun deleteAllRecordKeys() { keys.clear() }
        override fun deleteAllOfflineKeys() { keys.clear() }
    }

    private fun assertNotNullAndReturn(value: ByteArray?): ByteArray {
        assertNotNull(value)
        return value!!
    }

    private companion object {
        const val SYNTHETIC_ACCESS_TOKEN = "offline-grant-test-access"
        const val SYNTHETIC_REFRESH_TOKEN = "offline-grant-test-refresh"

        fun devicePublicKey(device: kotlinx.serialization.json.JsonObject): ECPublicKey {
            val x = Base64.decode(device.getValue("x").jsonPrimitive.content, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            val y = Base64.decode(device.getValue("y").jsonPrimitive.content, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            val parameters = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
                .getParameterSpec(java.security.spec.ECParameterSpec::class.java)
            return java.security.KeyFactory.getInstance("EC").generatePublic(
                ECPublicKeySpec(java.security.spec.ECPoint(BigInteger(1, x), BigInteger(1, y)), parameters),
            ) as ECPublicKey
        }
        fun deviceThumbprint(device: kotlinx.serialization.json.JsonObject): String {
            val x = device.getValue("x").jsonPrimitive.content
            val y = device.getValue("y").jsonPrimitive.content
            val canonical = """{"crv":"P-256","kty":"EC","x":"$x","y":"$y"}"""
            return b64(MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray()))
        }
        fun verifyDeviceProof(payload: String, proof: String, key: ECPublicKey): Boolean = runCatching {
            val raw = Base64.decode(proof, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            require(raw.size == 64)
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(payload.toByteArray(Charsets.UTF_8))
                verify(rawToDer(raw))
            }
        }.getOrDefault(false)
        fun b64(value: ByteArray) = Base64.encodeToString(value, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        fun fixed(value: BigInteger): ByteArray {
            val bytes = value.toByteArray().let { if (it.size == 33 && it[0] == 0.toByte()) it.copyOfRange(1, 33) else it }
            require(bytes.size <= 32)
            return ByteArray(32 - bytes.size) + bytes
        }
        fun derToRaw(der: ByteArray): ByteArray {
            var index = 2
            require(der[index++] == 0x02.toByte())
            val rLength = der[index++].toInt() and 0xff
            val r = der.copyOfRange(index, index + rLength); index += rLength
            require(der[index++] == 0x02.toByte())
            val sLength = der[index++].toInt() and 0xff
            val s = der.copyOfRange(index, index + sLength)
            fun part(value: ByteArray): ByteArray {
                val magnitude = value.dropWhile { it == 0.toByte() }.toByteArray()
                require(magnitude.size <= 32)
                return ByteArray(32 - magnitude.size) + magnitude
            }
            return part(r) + part(s)
        }
        fun rawToDer(raw: ByteArray): ByteArray {
            require(raw.size == 64)
            fun integerPart(bytes: ByteArray): ByteArray {
                val magnitude = bytes.dropWhile { it == 0.toByte() }.toByteArray()
                val value = if (magnitude[0].toInt() and 0x80 != 0) byteArrayOf(0) + magnitude else magnitude
                return byteArrayOf(0x02, value.size.toByte()) + value
            }
            val r = integerPart(raw.copyOfRange(0, 32))
            val s = integerPart(raw.copyOfRange(32, 64))
            val body = r + s
            return byteArrayOf(0x30, body.size.toByte()) + body
        }
    }
}
