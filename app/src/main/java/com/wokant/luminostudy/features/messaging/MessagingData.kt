package com.wokant.luminostudy.features.messaging

import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.di.academicWriteClient
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Authenticator
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*

enum class MessagingRole(val base: String) {
    STUDENT("student-portal/messages"), GUARDIAN("guardian-portal/messages"), TEACHER("teacher-portal/messages");
    val conversations get() = if (this == STUDENT) base else "$base/conversations"
}
@Serializable data class MessagePerson(val id: String, val firstName: String, val lastName: String) {
    val name get() = "$firstName $lastName"
}
@Serializable data class ConversationSummary(val id: String, val subject: String? = null,
    val participants: List<MessagePerson>, val unread: Boolean)
@Serializable data class ConversationPage(val items: List<ConversationSummary>, val hasNext: Boolean = false)
@Serializable data class ConversationMessage(val id: String, val body: String, val mine: Boolean, val createdAt: String)
@Serializable data class ConversationDetail(val id: String, val subject: String? = null, val messages: List<ConversationMessage>)
@Serializable data class MessageReceipt(val id: String)
@Serializable data class MessageBody(val body: String, val clientMessageId: String)
@Serializable data class ConversationBody(val participantUserId: String, val studentId: String? = null, val subject: String? = null)

interface MessagingApi {
    @GET suspend fun list(@Url path: String, @Header("X-School-Id") school: String,
        @Query("studentId") student: String?, @Query("page") page: Int?, @Query("archived") archived: Boolean?): Response<ConversationPage>
    @GET suspend fun detail(@Url path: String, @Header("X-School-Id") school: String): Response<ConversationDetail>
    @GET suspend fun recipients(@Url path: String, @Header("X-School-Id") school: String,
        @Query("studentId") student: String?): Response<List<MessagePerson>>
    @POST suspend fun create(@Url path: String, @Header("X-School-Id") school: String,
        @Body body: ConversationBody): Response<ConversationDetail>
    @POST suspend fun send(@Url path: String, @Header("X-School-Id") school: String,
        @Body body: MessageBody): Response<MessageReceipt>
    @PATCH suspend fun archive(@Url path: String, @Header("X-School-Id") school: String,
        @Query("archived") archived: Boolean): Response<Unit>
}

interface MessagingRepository {
    suspend fun list(role: MessagingRole, school: String, student: String?, page: Int, archived: Boolean): ConversationPage
    suspend fun detail(role: MessagingRole, school: String, id: String): ConversationDetail
    suspend fun recipients(role: MessagingRole, school: String, student: String?): List<MessagePerson>
    suspend fun create(role: MessagingRole, school: String, student: String?, recipient: String, subject: String?): ConversationDetail
    suspend fun send(role: MessagingRole, school: String, id: String, body: String, key: String)
    suspend fun archive(school: String, id: String, archived: Boolean)
}
class RemoteMessagingRepository @Inject constructor(private val api: MessagingApi) : MessagingRepository {
    private fun checkSchool(school: String) = require(school.isNotBlank())
    private fun validId(value: String): String = java.util.UUID.fromString(value).toString()
    private fun <T> Response<T>.value(): T = body()?.takeIf { isSuccessful } ?: error("Messaging request failed")
    override suspend fun list(role: MessagingRole, school: String, student: String?, page: Int, archived: Boolean): ConversationPage {
        checkSchool(school)
        if (role == MessagingRole.GUARDIAN) require(!student.isNullOrBlank())
        return api.list(role.conversations, school, student?.let(::validId),
            page.takeUnless { role == MessagingRole.STUDENT }, archived.takeIf { role == MessagingRole.TEACHER }).value()
    }
    override suspend fun detail(role: MessagingRole, school: String, id: String): ConversationDetail {
        checkSchool(school)
        return api.detail("${role.conversations}/${validId(id)}", school).value()
    }
    override suspend fun recipients(role: MessagingRole, school: String, student: String?): List<MessagePerson> {
        checkSchool(school); require(role != MessagingRole.STUDENT)
        if (role == MessagingRole.GUARDIAN) require(!student.isNullOrBlank())
        return api.recipients("${role.base}/recipients", school, student?.let(::validId)).value()
    }
    override suspend fun create(role: MessagingRole, school: String, student: String?, recipient: String, subject: String?): ConversationDetail {
        checkSchool(school); require(role != MessagingRole.STUDENT)
        if (role == MessagingRole.GUARDIAN) require(!student.isNullOrBlank())
        return api.create(role.conversations, school, ConversationBody(validId(recipient), student?.let(::validId), subject?.take(180))).value()
    }
    override suspend fun send(role: MessagingRole, school: String, id: String, body: String, key: String) {
        checkSchool(school)
        val text = body.trim()
        require(text.isNotEmpty() && text.length <= 5000)
        api.send("${role.conversations}/${validId(id)}/messages", school, MessageBody(text, key)).value()
    }
    override suspend fun archive(school: String, id: String, archived: Boolean) {
        checkSchool(school)
        check(api.archive("teacher-portal/messages/conversations/${validId(id)}/archive", school, archived).isSuccessful)
    }
}
fun createMessagingApi(baseUrl: String?, json: Json, client: Provider<OkHttpClient>): MessagingApi =
    Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl))
        .client(academicWriteClient(client).get().newBuilder().cache(null).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).authenticator(Authenticator.NONE).build())
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create(MessagingApi::class.java)
