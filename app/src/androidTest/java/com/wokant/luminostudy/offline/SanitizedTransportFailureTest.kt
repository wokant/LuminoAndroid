package com.wokant.luminostudy.offline

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertThrows
import org.junit.runner.RunWith
import java.net.SocketTimeoutException

@RunWith(AndroidJUnit4::class)
class SanitizedTransportFailureTest {
    @Test
    fun serializesOnlyAllowlistedFailureMetadata() {
        val failure = SanitizedTransportFailureFactory.from(
            SocketTimeoutException("synthetic token=must-not-appear"),
            "c8555cb5-ff23-41e5-8e32-655e1c9391a5",
            TransportFailurePhase.BEFORE_LOGIN,
        )

        val serialized = failure.toJson().toString()
        val json = org.json.JSONObject(serialized)

        assertEquals(setOf("correlationId", "phase", "exceptionClass", "category"), json.keys().asSequence().toSet())
        assertEquals("c8555cb5-ff23-41e5-8e32-655e1c9391a5", json.getString("correlationId"))
        assertEquals("before_login", json.getString("phase"))
        assertEquals("SocketTimeoutException", json.getString("exceptionClass"))
        assertEquals("timeout", json.getString("category"))
        assertFalse(serialized.contains("synthetic token"))
        assertTrue(serialized.isNotBlank())
    }

    @Test
    fun transportTraceSerializesAllowlistedFieldsAndRejectsUnknownValues() {
        val correlationId = "c8555cb5-ff23-41e5-8e32-655e1c9391a5"
        val event = SanitizedTransportEventFactory.create(
            correlationId = correlationId,
            sequence = 3,
            elapsedMs = 24,
            stage = "request_headers_end",
        ).toJson()
        val callFailure = SanitizedTransportEventFactory.create(
            correlationId = correlationId,
            sequence = 4,
            elapsedMs = 25,
            stage = "call_failed",
            exceptionClass = "SocketTimeoutException",
            category = "timeout",
        ).toJson()

        assertEquals(setOf("correlationId", "sequence", "elapsedMs", "stage", "exceptionClass", "category"), event.keys().asSequence().toSet())
        assertEquals("request_headers_end", event.getString("stage"))
        assertEquals(JSONObject.NULL, event.get("exceptionClass"))
        assertEquals("SocketTimeoutException", callFailure.getString("exceptionClass"))
        assertEquals("timeout", callFailure.getString("category"))
        assertFalse(event.toString().contains("private.invalid"))
        assertThrows(IllegalArgumentException::class.java) {
            SanitizedTransportEventFactory.create(correlationId, 5, 26, "raw_url=https://private.invalid")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SanitizedTransportEventFactory.create(correlationId, 6, 27, "call_failed", "SocketTimeoutException", "raw")
        }
    }

    @Test
    fun requestCorrelationAndSequenceRemainScopedAndMonotonicAcrossOneClient() {
        val fallback = "c8555cb5-ff23-41e5-8e32-655e1c9391a5"
        val first = "11111111-1111-4111-8111-111111111111"
        val second = "22222222-2222-4222-8222-222222222222"
        val recorder = SanitizedTransportEventSequence(fallback)
        fun request(correlation: String) = Request.Builder()
            .url("http://unit.invalid/api")
            .header("X-Correlation-ID", correlation)
            .build()

        val firstCallEventOne = recorder.next(request(first))
        val secondCallEventOne = recorder.next(request(second))
        val firstCallEventTwo = recorder.next(request(first))
        val fallbackCallEvent = recorder.next(Request.Builder().url("http://unit.invalid/api").build())

        assertEquals(first, firstCallEventOne.correlationId)
        assertEquals(1, firstCallEventOne.sequence)
        assertEquals(second, secondCallEventOne.correlationId)
        assertEquals(1, secondCallEventOne.sequence)
        assertEquals(first, firstCallEventTwo.correlationId)
        assertEquals(2, firstCallEventTwo.sequence)
        assertTrue(firstCallEventTwo.elapsedMs >= firstCallEventOne.elapsedMs)
        assertEquals(fallback, fallbackCallEvent.correlationId)
        assertEquals(1, fallbackCallEvent.sequence)
    }
}
