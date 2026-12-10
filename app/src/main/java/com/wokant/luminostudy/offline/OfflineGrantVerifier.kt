package com.wokant.luminostudy.offline

import android.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPublicKeySpec
import java.security.AlgorithmParameters

data class OfflinePublicJwk(
    val kid: String,
    val kty: String,
    val crv: String,
    val x: String,
    val y: String,
    val alg: String = "ES256",
    val use: String = "sig",
)

open class OfflineGrantRejectedException : SecurityException("Offline authorization is unavailable")

internal class OfflineGrantStartsLater(
    val waitMillis: Long,
    val receivedElapsedMillis: Long,
) : OfflineGrantRejectedException()

/** Plans a single wait after verification. This never permits an early grant acceptance. */
internal fun issuedGrantStartWaitMillis(
    notBeforeEpochSeconds: Long,
    expiresAtEpochSeconds: Long,
    wallClockMillis: Long,
): Long {
    if (wallClockMillis < 0) throw OfflineGrantRejectedException()
    val now = wallClockMillis / 1000
    if (expiresAtEpochSeconds <= maxOf(now, notBeforeEpochSeconds)) throw OfflineGrantRejectedException()
    if (notBeforeEpochSeconds <= now) return 0
    if (notBeforeEpochSeconds != now + 1) throw OfflineGrantRejectedException()
    return 1000 - wallClockMillis % 1000
}

/** Verifies the Backend's compact JWS locally. It never treats a grant as an API bearer. */
class OfflineGrantVerifier(
    private val trustedJwksSource: OfflineTrustedJwksSource,
    private val expectedIssuer: String = "lumino-backend",
) {
    private val json = Json { isLenient = false; ignoreUnknownKeys = false }

    internal fun acceptOnline(
        compactJws: String,
        expectedContext: OfflineContext,
        wallClockMillis: Long,
        elapsedRealtimeMillis: Long,
        bootCount: Long,
    ): AcceptedOfflineGrant {
        val trustedJwks = trustedJwksSource.currentTrustedJwks() ?: reject()
        if (trustedJwks.keys.isEmpty() || trustedJwks.keys.size > MAX_TRUSTED_KEYS) reject()
        val claims = verifySignatureAndClaims(compactJws, trustedJwks.keys)
        val now = wallClockMillis / 1000
        if (claims.userId != expectedContext.userId ||
            claims.sessionId != expectedContext.sessionId ||
            claims.institutionId != expectedContext.institutionId ||
            claims.role != expectedContext.role ||
            claims.studentId != expectedContext.studentId ||
            claims.deviceThumbprint != expectedContext.deviceThumbprint ||
            claims.authVersion != expectedContext.authVersion ||
            claims.contextRevision != expectedContext.contextRevision ||
            claims.issuedAtEpochSeconds > now ||
            claims.notBeforeEpochSeconds > now ||
            claims.expiresAtEpochSeconds <= now
        ) reject()

        return acceptedGrant(compactJws, trustedJwks, claims, wallClockMillis, elapsedRealtimeMillis, bootCount)
    }

    /** Accepts a server-issued grant after deriving its full context from the signed claims. */
    internal fun acceptIssuedOnline(
        compactJws: String,
        trustedJwks: TrustedOfflineJwks,
        expectedUserId: String,
        expectedInstitutionId: String,
        expectedRole: String,
        expectedDeviceThumbprint: String,
        expectedModules: Set<OfflineModule>,
        expectedAcademicPeriodId: String? = null,
        expectedContext: OfflineContext? = null,
        wallClockMillis: Long,
        elapsedRealtimeMillis: Long,
        bootCount: Long,
        mayWaitForStart: Boolean = false,
    ): Pair<OfflineContext, AcceptedOfflineGrant> {
        if (trustedJwks.keys.isEmpty() || trustedJwks.keys.size > MAX_TRUSTED_KEYS) reject()
        val periodScopedModules = setOf(OfflineModule.GRADES, OfflineModule.ATTENDANCE)
        if ((expectedModules.any { it in periodScopedModules } && expectedAcademicPeriodId == null) ||
            (expectedAcademicPeriodId != null &&
                (expectedModules.size != 1 || expectedModules.single() !in periodScopedModules))
        ) reject()
        val claims = verifySignatureAndClaims(compactJws, trustedJwks.keys)
        if (claims.userId != expectedUserId || claims.institutionId != expectedInstitutionId ||
            claims.role != expectedRole || claims.deviceThumbprint != expectedDeviceThumbprint ||
            claims.modules.keys != expectedModules || claims.modules.values.any { it != expectedAcademicPeriodId } ||
            (expectedContext != null && (
                claims.sessionId != expectedContext.sessionId || claims.studentId != expectedContext.studentId ||
                    claims.authVersion != expectedContext.authVersion || claims.contextRevision != expectedContext.contextRevision
                ))
        ) reject()
        if (mayWaitForStart) {
            val waitMillis = issuedGrantStartWaitMillis(
                claims.notBeforeEpochSeconds, claims.expiresAtEpochSeconds, wallClockMillis,
            )
            if (waitMillis > 0) throw OfflineGrantStartsLater(waitMillis, elapsedRealtimeMillis)
        }
        val context = OfflineContext(
            userId = claims.userId,
            sessionId = claims.sessionId,
            deviceThumbprint = claims.deviceThumbprint,
            institutionId = claims.institutionId,
            role = claims.role,
            studentId = claims.studentId,
            authVersion = claims.authVersion,
            contextRevision = claims.contextRevision,
        )
        return context to acceptedGrant(
            compactJws, trustedJwks, claims, wallClockMillis, elapsedRealtimeMillis, bootCount,
        )
    }

    private fun acceptedGrant(
        compactJws: String,
        trustedJwks: TrustedOfflineJwks,
        claims: OfflineGrantClaims,
        wallClockMillis: Long,
        elapsedRealtimeMillis: Long,
        bootCount: Long,
    ): AcceptedOfflineGrant {
        val now = wallClockMillis / 1000
        if (claims.issuedAtEpochSeconds > now || claims.notBeforeEpochSeconds > now || claims.expiresAtEpochSeconds <= now) reject()
        val remainingMillis = (claims.expiresAtEpochSeconds * 1000L) - wallClockMillis
        if (remainingMillis <= 0 || remainingMillis > MAX_OFFLINE_MILLIS) reject()
        val deadline = Math.addExact(elapsedRealtimeMillis, remainingMillis)
        return AcceptedOfflineGrant(
            compactJws = compactJws,
            trustedJwks = TrustedOfflineJwks(trustedJwks.version, trustedJwks.keys.toList()),
            verified = VerifiedOfflineGrant.fromVerification(
                claims,
                OfflineGrantAnchor(wallClockMillis, elapsedRealtimeMillis, deadline, bootCount),
            ),
        )
    }

    /** Restores an encrypted grant plus its original monotonic anchor; it never extends the lease. */
    internal fun restoreStored(
        compactJws: String,
        trustedJwks: TrustedOfflineJwks,
        anchor: OfflineGrantAnchor,
        currentContext: OfflineContext,
        currentElapsedRealtimeMillis: Long,
        currentBootCount: Long?,
    ): VerifiedOfflineGrant {
        val claims = verifySignatureAndClaims(compactJws, trustedJwks.keys)
        if (currentBootCount == null || currentBootCount != anchor.bootCount ||
            currentElapsedRealtimeMillis < anchor.capturedElapsedRealtimeMillis ||
            currentElapsedRealtimeMillis >= anchor.expiresElapsedRealtimeMillis ||
            anchor.expiresElapsedRealtimeMillis - anchor.capturedElapsedRealtimeMillis > MAX_OFFLINE_MILLIS ||
            anchor.expiresElapsedRealtimeMillis - anchor.capturedElapsedRealtimeMillis >
                (claims.expiresAtEpochSeconds * 1000L - anchor.capturedWallClockMillis) ||
            claims.userId != currentContext.userId ||
            claims.sessionId != currentContext.sessionId ||
            claims.institutionId != currentContext.institutionId ||
            claims.role != currentContext.role ||
            claims.studentId != currentContext.studentId ||
            claims.deviceThumbprint != currentContext.deviceThumbprint ||
            claims.authVersion != currentContext.authVersion ||
            claims.contextRevision != currentContext.contextRevision
        ) reject()
        return VerifiedOfflineGrant.fromVerification(claims, anchor)
    }

    private fun verifySignatureAndClaims(compactJws: String, trustedKeys: List<OfflinePublicJwk>): OfflineGrantClaims {
        try {
            if (compactJws.length !in 1..8192) reject()
            val parts = compactJws.split('.')
            if (parts.size != 3 || parts.any(String::isEmpty)) reject()
            val header = json.parseToJsonElement(decodeSegment(parts[0]).decodeToString()) as? JsonObject ?: reject()
            if (header.keys != setOf("alg", "kid", "typ") ||
                header["alg"].stringValue() != "ES256" ||
                header["typ"].stringValue() != "lumino-offline-grant+jwt"
            ) reject()
            val kid = header["kid"].stringValue()
            val jwk = trustedKeys.singleOrNull { it.kid == kid && it.alg == "ES256" && it.use == "sig" } ?: reject()
            val publicKey = publicKey(jwk)
            val signatureBytes = decodeSegment(parts[2])
            if (signatureBytes.size != 64) reject()
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(publicKey)
            verifier.update("${parts[0]}.${parts[1]}".toByteArray(Charsets.US_ASCII))
            if (!verifier.verify(rawEcdsaToDer(signatureBytes))) reject()

            val payload = json.parseToJsonElement(decodeSegment(parts[1]).decodeToString()) as? JsonObject ?: reject()
            val expectedFields = setOf("iss", "aud", "v", "jti", "iat", "nbf", "exp", "sub", "sid", "cnf", "role", "scope", "modules", "schoolId", "studentId", "authVersion", "contextRevision")
            if (payload.keys != expectedFields) reject()
            if (payload["iss"].stringValue() != expectedIssuer ||
                payload["aud"].stringValue() != "lumino-mobile-offline" ||
                payload["v"].longValue() != 1L ||
                payload["role"].stringValue() != "STUDENT" ||
                payload["scope"].stringValue() != "READ_ONLY_LOCAL"
            ) reject()

            val jti = payload["jti"].stringValue().also(::requireUuid)
            val userId = payload["sub"].stringValue().also(::requireUuid)
            val sessionId = payload["sid"].stringValue().also(::requireUuid)
            val institutionId = payload["schoolId"].stringValue().also(::requireUuid)
            val studentId = payload["studentId"].stringValue().also(::requireUuid)
            val authVersion = payload["authVersion"].longValue().also { if (it < 0) reject() }
            val contextRevision = payload["contextRevision"].stringValue().also { if (!isBase64Url32(it)) reject() }
            val confirmation = payload["cnf"] as? JsonObject ?: reject()
            if (confirmation.keys != setOf("jkt")) reject()
            val thumbprint = confirmation["jkt"].stringValue().also { if (!isBase64Url32(it)) reject() }
            val iat = payload["iat"].longValue()
            val nbf = payload["nbf"].longValue()
            val exp = payload["exp"].longValue()
            if (iat < 0 || nbf < iat || exp <= iat || exp - iat > MAX_OFFLINE_SECONDS) reject()

            val modulesObject = payload["modules"] as? JsonArray ?: reject()
            if (modulesObject.isEmpty() || modulesObject.size > OfflineModule.entries.size) reject()
            val modules = linkedMapOf<OfflineModule, String?>()
            for (element in modulesObject) {
                val entry = element as? JsonObject ?: reject()
                if (entry.keys != setOf("filters", "methods", "module")) reject()
                val module = OfflineModule.entries.singleOrNull { it.wireValue == entry["module"].stringValue() } ?: reject()
                if (modules.containsKey(module)) reject()
                val methods = entry["methods"] as? JsonArray ?: reject()
                if (methods.size != 1 || methods.single().stringValue() != "GET") reject()
                val filters = entry["filters"] as? JsonObject ?: reject()
                if (filters.keys.any { it != "academicPeriodId" }) reject()
                val period = filters["academicPeriodId"]?.stringValue()?.also(::requireUuid)
                modules[module] = period
            }

            return OfflineGrantClaims(
                jti, userId, sessionId, institutionId, "STUDENT", studentId, thumbprint,
                authVersion, contextRevision, iat, nbf, exp, modules,
            )
        } catch (_: OfflineGrantRejectedException) {
            throw OfflineGrantRejectedException()
        } catch (_: Exception) {
            throw OfflineGrantRejectedException()
        }
    }

    private fun publicKey(jwk: OfflinePublicJwk): ECPublicKey {
        if (jwk.kty != "EC" || jwk.crv != "P-256" || jwk.x.length > 43 || jwk.y.length > 43) reject()
        val xBytes = decodeCanonical32(jwk.x)
        val yBytes = decodeCanonical32(jwk.y)
        val params = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            .getParameterSpec(ECParameterSpec::class.java)
        val point = java.security.spec.ECPoint(BigInteger(1, xBytes), BigInteger(1, yBytes))
        val key = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, params)) as ECPublicKey
        val expectedKid = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(key.encoded),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        if (expectedKid != jwk.kid) reject()
        return key
    }

    private fun rawEcdsaToDer(raw: ByteArray): ByteArray {
        fun integerPart(bytes: ByteArray): ByteArray {
            var first = 0
            while (first < bytes.lastIndex && bytes[first] == 0.toByte()) first++
            val magnitude = bytes.copyOfRange(first, bytes.size)
            val needsZero = magnitude[0].toInt() and 0x80 != 0
            val length = magnitude.size + if (needsZero) 1 else 0
            return byteArrayOf(0x02, length.toByte()) + (if (needsZero) byteArrayOf(0) else byteArrayOf()) + magnitude
        }
        val r = integerPart(raw.copyOfRange(0, 32))
        val s = integerPart(raw.copyOfRange(32, 64))
        val body = r + s
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    private fun decodeSegment(value: String): ByteArray {
        if (value.isEmpty() || !value.matches(Regex("^[A-Za-z0-9_-]+$"))) reject()
        val bytes = Base64.decode(value, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        if (Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP) != value) reject()
        return bytes
    }

    private fun decodeCanonical32(value: String): ByteArray = decodeSegment(value).also { if (it.size != 32) reject() }
    private fun isBase64Url32(value: String): Boolean = runCatching { decodeCanonical32(value); true }.getOrDefault(false)
    private fun requireUuid(value: String) { if (!UUID_PATTERN.matches(value)) reject() }
    private fun JsonElement?.stringValue(): String = (this as? JsonPrimitive)?.contentOrNull ?: reject()
    private fun JsonElement?.longValue(): Long = (this as? JsonPrimitive)?.longOrNull ?: reject()
    private fun reject(): Nothing = throw OfflineGrantRejectedException()

    private companion object {
        const val MAX_TRUSTED_KEYS = 8
        const val MAX_OFFLINE_SECONDS = 8 * 60 * 60L
        const val MAX_OFFLINE_MILLIS = MAX_OFFLINE_SECONDS * 1000L
        val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
    }
}
