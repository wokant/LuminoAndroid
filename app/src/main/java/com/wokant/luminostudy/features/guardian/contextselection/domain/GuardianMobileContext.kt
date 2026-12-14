package com.wokant.luminostudy.features.guardian.contextselection.domain

data class GuardianChild(val studentId: String, val firstName: String, val lastName: String) {
    val displayName: String get() = "$firstName $lastName"
}

data class GuardianMobileContext(val schoolId: String, val schoolName: String, val children: List<GuardianChild>)

interface GuardianContextRepository {
    suspend fun load(schoolId: String): GuardianMobileContext
}
