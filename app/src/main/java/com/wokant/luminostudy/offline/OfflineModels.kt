package com.wokant.luminostudy.offline

import java.util.UUID

private val BASE64URL_32 = Regex("^[A-Za-z0-9_-]{43}$")
private val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")

enum class OfflineModule(val wireValue: String, val freshnessMillis: Long) {
    DASHBOARD("dashboard", 15 * 60 * 1000L),
    SUBJECTS("subjects", 24 * 60 * 60 * 1000L),
    SCHEDULE("schedule", 24 * 60 * 60 * 1000L),
    GRADES("grades", 15 * 60 * 1000L),
    ATTENDANCE("attendance", 15 * 60 * 1000L),
}

/** Identifiers stay in memory and inside the authenticated AES-GCM envelope. */
data class OfflineContext(
    val userId: String,
    val sessionId: String,
    val deviceThumbprint: String,
    val institutionId: String,
    val role: String,
    val studentId: String,
    val authVersion: Long,
    val contextRevision: String,
) {
    fun canonical(): ByteArray {
        requireCanonicalUuid(userId)
        requireCanonicalUuid(sessionId)
        requireCanonicalUuid(institutionId)
        requireCanonicalUuid(studentId)
        require(role == "STUDENT")
        require(authVersion >= 0)
        require(deviceThumbprint.matches(BASE64URL_32))
        require(contextRevision.matches(BASE64URL_32))
        return lengthPrefixed(listOf(userId, sessionId, deviceThumbprint, institutionId, role, studentId, authVersion.toString(), contextRevision))
    }
}

data class OfflinePartition(
    val context: OfflineContext,
    val module: OfflineModule,
    val academicPeriodId: String? = null,
) {
    fun canonical(): ByteArray {
        academicPeriodId?.let(::requireCanonicalUuid)
        return lengthPrefixedBytes(
            listOf(
                "lumino-offline-partition-v1".toByteArray(Charsets.UTF_8),
                context.canonical(),
                module.wireValue.toByteArray(Charsets.UTF_8),
                academicPeriodId.orEmpty().toByteArray(Charsets.UTF_8),
            ),
        )
    }
}

data class OfflineGrantClaims(
    val jti: String,
    val userId: String,
    val sessionId: String,
    val institutionId: String,
    val role: String,
    val studentId: String,
    val deviceThumbprint: String,
    val authVersion: Long,
    val contextRevision: String,
    val issuedAtEpochSeconds: Long,
    val notBeforeEpochSeconds: Long,
    val expiresAtEpochSeconds: Long,
    val modules: Map<OfflineModule, String?>,
)

/** Captured once when a signed grant is accepted online; never recomputed after restart. */
data class OfflineGrantAnchor(
    val capturedWallClockMillis: Long,
    val capturedElapsedRealtimeMillis: Long,
    val expiresElapsedRealtimeMillis: Long,
    val bootCount: Long,
)

class VerifiedOfflineGrant private constructor(
    val claims: OfflineGrantClaims,
    val anchor: OfflineGrantAnchor,
) {
    fun authorizes(partition: OfflinePartition, elapsedRealtimeMillis: Long, bootCount: Long?): Boolean {
        val context = partition.context
        return bootCount != null && bootCount == anchor.bootCount &&
            elapsedRealtimeMillis >= anchor.capturedElapsedRealtimeMillis &&
            elapsedRealtimeMillis < anchor.expiresElapsedRealtimeMillis &&
            claims.userId == context.userId &&
            claims.sessionId == context.sessionId &&
            claims.institutionId == context.institutionId &&
            claims.role == context.role &&
            claims.studentId == context.studentId &&
            claims.deviceThumbprint == context.deviceThumbprint &&
            claims.authVersion == context.authVersion &&
            claims.contextRevision == context.contextRevision &&
            claims.modules.containsKey(partition.module) &&
            claims.modules[partition.module] == partition.academicPeriodId
    }

    companion object {
        /** Constructed by the grant verifier only after signature and claim validation. */
        internal fun fromVerification(
            claims: OfflineGrantClaims,
            anchor: OfflineGrantAnchor,
        ): VerifiedOfflineGrant = VerifiedOfflineGrant(claims, anchor)
    }
}

class AcceptedOfflineGrant internal constructor(
    val compactJws: String,
    internal val trustedJwks: TrustedOfflineJwks,
    val verified: VerifiedOfflineGrant,
)

data class AcceptedIssuedOfflineGrant internal constructor(
    val context: OfflineContext,
    val grant: AcceptedOfflineGrant,
)

/** Created only by an injected trust source that validates the Backend JWKS transport. */
class TrustedOfflineJwks internal constructor(
    internal val version: String,
    internal val keys: List<OfflinePublicJwk>,
)

fun interface OfflineTrustedJwksSource {
    /** Keys must come from the authenticated Backend JWKS endpoint; null fails closed. */
    fun currentTrustedJwks(): TrustedOfflineJwks?
}

class DisabledOfflineTrustedJwksSource : OfflineTrustedJwksSource {
    override fun currentTrustedJwks(): TrustedOfflineJwks? = null
}

internal fun lengthPrefixed(values: List<String>): ByteArray = lengthPrefixedBytes(values.map { it.toByteArray(Charsets.UTF_8) })

internal fun lengthPrefixedBytes(bytes: List<ByteArray>): ByteArray {
    return java.nio.ByteBuffer.allocate(bytes.sumOf { 4 + it.size }).also { buffer ->
        bytes.forEach { buffer.putInt(it.size).put(it) }
    }.array()
}

internal fun requireCanonicalUuid(value: String) {
    require(UUID_PATTERN.matches(value))
    UUID.fromString(value)
}
