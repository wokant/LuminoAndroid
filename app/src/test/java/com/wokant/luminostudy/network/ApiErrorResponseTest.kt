package com.wokant.luminostudy.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiErrorResponseTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun decodesDocumentedErrorWithPolymorphicMessageAndUnknownFields() {
        val decoded = json.decodeFromString<ApiErrorResponseDto>(
            """{"statusCode":401,"message":["Unauthorized",{"reason":"expired"}],"path":"/api/v1/auth/me","timestamp":"2026-11-29T00:00:00.000Z","traceId":"ignored"}"""
        )

        assertEquals(401, decoded.statusCode)
        assertEquals("/api/v1/auth/me", decoded.path)
        assertEquals("2026-11-29T00:00:00.000Z", decoded.timestamp)
        assertEquals(
            json.parseToJsonElement("[\"Unauthorized\",{\"reason\":\"expired\"}]"),
            decoded.message
        )
    }

    @Test
    fun decoderAllowsDocumentedMessageShapesAndOptionalFields() {
        val objectMessage = json.decodeFromString<ApiErrorResponseDto>(
            """{"statusCode":403,"message":{"error":"Forbidden"},"path":"/auth/me","timestamp":"now"}"""
        )
        val stringMessage = json.decodeFromString<ApiErrorResponseDto>(
            """{"statusCode":429,"message":"Too Many Requests","path":"/auth/login","timestamp":"now"}"""
        )
        val partial = json.decodeFromString<ApiErrorResponseDto>("""{"message":[]}""")

        assertEquals(JsonObject(mapOf("error" to json.parseToJsonElement("\"Forbidden\""))), objectMessage.message)
        assertEquals(json.parseToJsonElement("\"Too Many Requests\""), stringMessage.message)
        assertEquals(JsonArray(emptyList()), partial.message)
        assertNull(partial.statusCode)
    }
}
