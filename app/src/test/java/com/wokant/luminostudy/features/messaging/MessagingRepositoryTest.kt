package com.wokant.luminostudy.features.messaging

import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagingRepositoryTest {
    private fun repo(server: MockWebServer) = RemoteMessagingRepository(createMessagingApi(
        server.url("/api/v1/").toString(), Json { ignoreUnknownKeys = true }, Provider { OkHttpClient() }))

    @Test fun guardianRequiresChildAndScopesList() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"items":[],"hasNext":false}"""))
            val repository = repo(server)
            assertTrue(runCatching { repository.list(MessagingRole.GUARDIAN, "school", null, 1, false) }.isFailure)
            assertEquals(0, server.requestCount)
            repository.list(MessagingRole.GUARDIAN, "school", "00000000-0000-0000-0000-000000000001", 2, false)
            val request = server.takeRequest()
            assertEquals("/api/v1/guardian-portal/messages/conversations?studentId=00000000-0000-0000-0000-000000000001&page=2", request.path)
            assertEquals("school", request.getHeader("X-School-Id"))
        }
    }

    @Test fun redirectsAndStudentCreationAreRejected() = runBlocking {
        MockWebServer().use { destination ->
            MockWebServer().use { source ->
                destination.start()
                source.enqueue(MockResponse().setResponseCode(302).setHeader("Location", destination.url("/other")))
                val repository = repo(source)
                assertTrue(runCatching { repository.create(MessagingRole.STUDENT, "school", null, "invalid", null) }.isFailure)
                assertEquals(0, source.requestCount)
                assertTrue(runCatching { repository.list(MessagingRole.STUDENT, "school", null, 1, false) }.isFailure)
                assertEquals(0, destination.requestCount)
            }
        }
    }

    @Test fun writesDoNotFollowUpAfterServiceUnavailable() = runBlocking {
        MockWebServer().use { server ->
            val repository = repo(server)
            val id = "00000000-0000-0000-0000-000000000001"
            server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
            assertTrue(runCatching { repository.send(MessagingRole.TEACHER, "school", id, "synthetic", "key") }.isFailure)
            assertEquals("POST", server.takeRequest().method)
            assertEquals(1, server.requestCount)
            server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
            assertTrue(runCatching { repository.archive("school", id, true) }.isFailure)
            assertEquals("PATCH", server.takeRequest().method)
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun sendsOneRequestWithIdempotencyKey() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(500))
            val id = "00000000-0000-0000-0000-000000000001"
            assertTrue(runCatching { repo(server).send(MessagingRole.TEACHER, "school", id, " synthetic ", "key") }.isFailure)
            val request = server.takeRequest()
            assertEquals("/api/v1/teacher-portal/messages/conversations/$id/messages", request.path)
            assertTrue(request.body.readUtf8().contains(""""clientMessageId":"key""""))
            assertEquals(1, server.requestCount)
        }
    }
}

class MessagingRecoveryTest {
    @Test fun uncertainSendRefreshesWithoutResending() = runBlocking {
        val fixture = MessagingFailureFixture()
        val state = MessagingState(fixture, MessagingRole.STUDENT, "school", null, this)
        state.open("conversation")
        coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
        state.send("synthetic")
        coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
        assertTrue(state.uncertain)
        assertEquals(1, fixture.sends)
        assertEquals(2, fixture.reads)
        state.send("synthetic")
        assertEquals(1, fixture.sends)
    }
}

private class MessagingFailureFixture : MessagingRepository {
    var sends = 0
    var reads = 0
    override suspend fun list(role: MessagingRole, school: String, student: String?, page: Int, archived: Boolean) =
        ConversationPage(emptyList())
    override suspend fun detail(role: MessagingRole, school: String, id: String): ConversationDetail {
        reads++
        return ConversationDetail(id, null, emptyList())
    }
    override suspend fun recipients(role: MessagingRole, school: String, student: String?) = emptyList<MessagePerson>()
    override suspend fun create(role: MessagingRole, school: String, student: String?, recipient: String, subject: String?): ConversationDetail = error("unused")
    override suspend fun send(role: MessagingRole, school: String, id: String, body: String, key: String) {
        sends++
        error("synthetic timeout")
    }
    override suspend fun archive(school: String, id: String, archived: Boolean) {}
}
