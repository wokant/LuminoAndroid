package com.wokant.luminostudy.features.guardian.notifications.domain

data class GuardianNotification(val id: String, val category: String, val title: String, val body: String, val createdAt: String, val readAt: String?)
data class GuardianNotificationPage(val items: List<GuardianNotification>, val nextCursor: String?, val hasNext: Boolean)
data class GuardianPreferences(val messagesEnabled: Boolean, val eventsEnabled: Boolean, val tasksEnabled: Boolean, val academicEnabled: Boolean)

interface GuardianNotificationsRepository {
    suspend fun notifications(schoolId: String, cursor: String? = null): GuardianNotificationPage
    suspend fun unreadCount(schoolId: String): Int
    suspend fun markRead(schoolId: String, id: String): GuardianNotification
    suspend fun preferences(schoolId: String): GuardianPreferences
    suspend fun updatePreferences(schoolId: String, value: GuardianPreferences): GuardianPreferences
}
