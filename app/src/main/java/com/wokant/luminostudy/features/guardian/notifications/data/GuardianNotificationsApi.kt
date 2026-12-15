package com.wokant.luminostudy.features.guardian.notifications.data

import com.wokant.luminostudy.features.guardian.notifications.domain.*
import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.ApiFailure
import javax.inject.Provider
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*

interface GuardianNotificationsApi {
    @GET("notifications/guardian") suspend fun list(@Header("X-School-Id") school: String, @Query("cursor") cursor: String?): Response<NotificationPageDto>
    @GET("notifications/guardian/unread-count") suspend fun count(@Header("X-School-Id") school: String): Response<CountDto>
    @PATCH("notifications/guardian/{id}/read") suspend fun read(@Header("X-School-Id") school: String, @Path("id") id: String): Response<NotificationDto>
    @GET("guardian-portal/account/preferences") suspend fun preferences(@Header("X-School-Id") school: String): Response<PreferencesDto>
    @PATCH("guardian-portal/account/preferences") suspend fun update(@Header("X-School-Id") school: String, @Body value: PreferencesDto): Response<PreferencesDto>
}

@Serializable data class NotificationDto(val id: String, val category: String, val title: String, val body: String,
    val createdAt: String, val readAt: String? = null) {
    fun domain() = GuardianNotification(id, category, title, body, createdAt, readAt)
}
@Serializable data class NotificationPageDto(val items: List<NotificationDto>, val nextCursor: String? = null, val hasNext: Boolean)
@Serializable data class CountDto(val count: Int)
@Serializable data class PreferencesDto(val messagesEnabled: Boolean, val eventsEnabled: Boolean, val tasksEnabled: Boolean, val academicEnabled: Boolean) {
    fun domain() = GuardianPreferences(messagesEnabled, eventsEnabled, tasksEnabled, academicEnabled)
}

class RemoteGuardianNotificationsRepository(baseUrl: String?, json: Json, client: Provider<OkHttpClient>) : GuardianNotificationsRepository {
    private val api by lazy {
        Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl)).client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build().create(GuardianNotificationsApi::class.java)
    }
    override suspend fun notifications(schoolId: String, cursor: String?) = api.list(schoolId, cursor).bodyOrFail().let {
        GuardianNotificationPage(it.items.map(NotificationDto::domain), it.nextCursor, it.hasNext)
    }
    override suspend fun unreadCount(schoolId: String) = api.count(schoolId).bodyOrFail().count
    override suspend fun markRead(schoolId: String, id: String) = api.read(schoolId, id).bodyOrFail().domain()
    override suspend fun preferences(schoolId: String) = api.preferences(schoolId).bodyOrFail().domain()
    override suspend fun updatePreferences(schoolId: String, value: GuardianPreferences) =
        api.update(schoolId, PreferencesDto(value.messagesEnabled, value.eventsEnabled, value.tasksEnabled, value.academicEnabled)).bodyOrFail().domain()

    private fun <T> Response<T>.bodyOrFail(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        return body() ?: throw ApiFailure.InvalidResponse
    }
}
