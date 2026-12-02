package com.wokant.luminostudy.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.io.IOException

sealed class ApiFailure(message: String, cause: Throwable? = null) : Exception(message, cause) {
    data class Http(
        val statusCode: Int,
        val error: ApiErrorResponseDto?,
        val sessionPending: Boolean = false
    ) : ApiFailure("HTTP $statusCode")
    data class Transport(
        val original: Throwable,
        val sessionPending: Boolean = false
    ) : ApiFailure("Network request failed", original)
    data object InvalidResponse : ApiFailure("Response contract was invalid")
    data object NotConfigured : ApiFailure("API environment is not configured")
}

class SessionRefreshUnavailableException(cause: IOException) :
    IOException("Session refresh is temporarily unavailable", cause)

/** Exact global error envelope documented by LuminoWeb: {statusCode,message,path,timestamp}. */
@Serializable
data class ApiErrorResponseDto(
    val statusCode: Int? = null,
    val message: JsonElement? = null,
    val path: String? = null,
    val timestamp: String? = null
)
