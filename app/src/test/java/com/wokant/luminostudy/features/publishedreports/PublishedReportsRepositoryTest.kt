package com.wokant.luminostudy.features.publishedreports

import com.wokant.luminostudy.network.ApiFailure
import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import okio.Buffer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PublishedReportsRepositoryTest {
    private fun repository(server: MockWebServer) = RemotePublishedReportsRepository(
        createPublishedReportsApi(server.url("/api/v1/").toString(), Json { ignoreUnknownKeys = true }, Provider { OkHttpClient() })
    )

    @Test fun privateImageAcceptsOnlyJpegAndPngSignatures() {
        assertTrue(isPrivateImage(byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte())))
        assertTrue(isPrivateImage(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)))
        assertTrue(!isPrivateImage("%PDF-".toByteArray()))
        assertTrue(!isPrivateImage(byteArrayOf()))
    }

    @Test fun privateBinaryRejectsRedirectTypeAndOversize() = runBlocking {
        MockWebServer().use { server ->
            val transport = PrivateBinaryTransport(server.url("/api/v1/").toString(), OkHttpClient())
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/elsewhere")))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("synthetic"))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/pdf")
                .setChunkedBody(Buffer().write(ByteArray(PrivateBinaryTransport.MAX_PRIVATE_BYTES + 1)), 8192))
            repeat(3) {
                val result = runCatching { transport.load("school-a", listOf("report"), setOf("application/pdf")) }
                assertTrue(result.isFailure)
            }
            assertEquals(3, server.requestCount)
        }
    }

    @Test fun cancellingPrivateBinaryCancelsReader() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/pdf")
                .setBody(Buffer().write(ByteArray(65536))).throttleBody(1, 100, java.util.concurrent.TimeUnit.MILLISECONDS))
            val transport = PrivateBinaryTransport(server.url("/api/v1/").toString(), OkHttpClient())
            val request = launch { transport.load("school-a", listOf("report"), setOf("application/pdf")) }
            delay(200)
            request.cancelAndJoin()
            assertTrue(request.isCancelled)
        }
    }

    @Test fun studentListUsesOwnEndpointAndPage() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"items":[],"page":2,"pages":2}"""))
            val result = repository(server).reports("school-a", null, 2)
            val request = server.takeRequest()
            assertTrue(result.items.isEmpty())
            assertEquals("/api/v1/academic-reports/me/publications?page=2", request.path)
            assertEquals("school-a", request.getHeader("X-School-Id"))
        }
    }

    @Test fun guardianRejectsDifferentChild() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"id":"report-a","version":1,"content":{"student":{"id":"other-child","firstName":"Synthetic","lastName":"Student"},"academicYear":{"id":"year","name":"Year"},"period":{"id":"period","name":"Period"},"classroom":{"id":"class","name":"Class"},"subjects":[]}}"""))
            val result = runCatching { repository(server).detail("school-a", "child-a", "report-a") }
            assertTrue(result.exceptionOrNull() is ApiFailure.InvalidResponse)
            assertEquals("/api/v1/academic-reports/wards/child-a/publications/report-a", server.takeRequest().path)
        }
    }
}
