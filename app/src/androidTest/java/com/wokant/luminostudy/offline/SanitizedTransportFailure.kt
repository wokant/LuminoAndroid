package com.wokant.luminostudy.offline

import org.json.JSONObject
import okhttp3.Request
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal enum class TransportFailurePhase(val wireValue: String) {
    BEFORE_LOGIN("before_login"),
    BACKEND_AUTH_PROBE("backend_auth_probe"),
}

internal data class SanitizedTransportFailure(
    val correlationId: String,
    val phase: TransportFailurePhase,
    val exceptionClass: String,
    val category: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("correlationId", correlationId)
        .put("phase", phase.wireValue)
        .put("exceptionClass", exceptionClass)
        .put("category", category)
}

internal object SanitizedTransportFailureFactory {
    private val correlationIdPattern =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE)

    fun from(error: IOException, correlationId: String, phase: TransportFailurePhase): SanitizedTransportFailure {
        require(correlationIdPattern.matches(correlationId))
        val (exceptionClass, category) = when (error) {
            is SocketTimeoutException -> "SocketTimeoutException" to "timeout"
            is UnknownHostException -> "UnknownHostException" to "dns_resolution"
            is ConnectException -> "ConnectException" to "connect_failure"
            is SSLException -> "SSLException" to "tls_failure"
            is EOFException -> "EOFException" to "connection_closed"
            is SocketException -> "SocketException" to "socket_failure"
            else -> "IOException" to "io_other"
        }
        return SanitizedTransportFailure(correlationId.lowercase(), phase, exceptionClass, category)
    }
}

internal data class SanitizedTransportEvent(
    val correlationId: String,
    val sequence: Int,
    val elapsedMs: Long,
    val stage: String,
    val exceptionClass: String?,
    val category: String?,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("correlationId", correlationId)
        .put("sequence", sequence)
        .put("elapsedMs", elapsedMs)
        .put("stage", stage)
        .put("exceptionClass", exceptionClass ?: JSONObject.NULL)
        .put("category", category ?: JSONObject.NULL)
}
internal object SanitizedTransportEventFactory {
    private val allowedStages = setOf(
        "dns_start", "dns_end", "connect_start", "connect_end", "connect_failed", "tls_start", "tls_end",
        "connection_acquired", "request_headers_start", "request_headers_end",
        "response_headers_start", "response_headers_end", "call_failed",
    )
    private val allowedFailures = mapOf(
        "SocketTimeoutException" to "timeout",
        "UnknownHostException" to "dns_resolution",
        "ConnectException" to "connect_failure",
        "SSLException" to "tls_failure",
        "EOFException" to "connection_closed",
        "SocketException" to "socket_failure",
        "IOException" to "io_other",
    )
    private val correlationIdPattern =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE)

    fun create(
        correlationId: String,
        sequence: Int,
        elapsedMs: Long,
        stage: String,
        exceptionClass: String? = null,
        category: String? = null,
    ): SanitizedTransportEvent {
        require(correlationIdPattern.matches(correlationId))
        require(sequence >= 1 && elapsedMs >= 0)
        require(stage in allowedStages)
        if (stage == "call_failed" || stage == "connect_failed") {
            require(exceptionClass != null && category != null && allowedFailures[exceptionClass] == category)
        } else {
            require(exceptionClass == null && category == null)
        }
        return SanitizedTransportEvent(
            correlationId = correlationId.lowercase(),
            sequence = sequence,
            elapsedMs = elapsedMs,
            stage = stage,
            exceptionClass = exceptionClass,
            category = category,
        )
    }
}

internal data class SanitizedTransportCursor(
    val correlationId: String,
    val sequence: Int,
    val elapsedMs: Long,
)

/** Assigns monotonic event metadata per request correlation for all calls on one OkHttp client. */
internal class SanitizedTransportEventSequence(fallbackCorrelationId: String) {
    private val correlationIdPattern =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE)
    private val fallback = fallbackCorrelationId.lowercase().also { require(correlationIdPattern.matches(it)) }
    private val startedAtNanos = System.nanoTime()
    private val sequenceByCorrelation = mutableMapOf<String, Int>()
    private val elapsedByCorrelation = mutableMapOf<String, Long>()

    @Synchronized
    fun next(request: Request): SanitizedTransportCursor {
        val correlationId = request.header("X-Correlation-ID")
            ?.takeIf(correlationIdPattern::matches)
            ?.lowercase() ?: fallback
        val sequence = (sequenceByCorrelation[correlationId] ?: 0) + 1
        sequenceByCorrelation[correlationId] = sequence
        val elapsed = ((System.nanoTime() - startedAtNanos) / 1_000_000L).coerceAtLeast(0)
        val monotonicElapsed = maxOf(elapsedByCorrelation[correlationId] ?: 0L, elapsed)
        elapsedByCorrelation[correlationId] = monotonicElapsed
        return SanitizedTransportCursor(correlationId, sequence, monotonicElapsed)
    }
}
