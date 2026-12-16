package com.wokant.luminostudy.features.guardian.content.data

import com.wokant.luminostudy.features.guardian.academic.data.*
import com.wokant.luminostudy.features.guardian.content.domain.*
import com.wokant.luminostudy.network.ApiFailure
import retrofit2.Response

class RemoteGuardianContentRepository(private val api: GuardianAcademicApi) : GuardianContentRepository {
    override suspend fun loadTaskResult(schoolId: String, studentId: String, academicYearId: String, taskId: String): GuardianTaskResult {
        if (listOf(schoolId, studentId, academicYearId, taskId).any(String::isBlank)) throw ApiFailure.InvalidResponse
        val response = api.taskResult(schoolId, studentId, taskId, academicYearId)
        if (!response.isSuccessful) throw ApiFailure.Http(response.code(), null)
        val body = response.body() ?: throw ApiFailure.InvalidResponse
        if (body.id != taskId || body.title.isBlank() || body.subjectName.isBlank()) throw ApiFailure.InvalidResponse
        return GuardianTaskResult(body.id, body.title, body.subjectName, body.maxScore,
            body.submission?.grade?.let { GuardianTaskGrade(it.score, it.feedback) })
    }

    override suspend fun load(feature: GuardianContentFeature, schoolId: String, studentId: String, academicYearId: String): GuardianContentData {
        if (listOf(schoolId, studentId, academicYearId).any(String::isBlank)) throw ApiFailure.InvalidResponse
        val result = when (feature) {
            GuardianContentFeature.TASKS -> {
                val response = api.tasks(schoolId, studentId, academicYearId)
                if (!response.isSuccessful) throw ApiFailure.Http(response.code(), null)
                val items = response.body() ?: throw ApiFailure.InvalidResponse
                GuardianContentData.Tasks(studentId, academicYearId, items.map {
                    GuardianTask(it.id, it.title, it.dueAt, it.subjectName, it.status)
                })
            }
            GuardianContentFeature.NEWS -> api.news(schoolId, studentId, academicYearId).validated(studentId, academicYearId).let { body ->
                GuardianContentData.News(body.studentId, body.academicYearId, body.items.map { GuardianNews(it.id, it.title, it.content, it.publishedAt) })
            }
            GuardianContentFeature.EVENTS -> api.events(schoolId, studentId, academicYearId).validated(studentId, academicYearId).let { body ->
                GuardianContentData.Events(body.studentId, body.academicYearId, body.items.map {
                    GuardianEvent(it.id, it.title, it.description, it.startsAt, it.endsAt, it.location)
                })
            }
        }
        val ids = when (result) {
            is GuardianContentData.Tasks -> result.items.map { it.id }
            is GuardianContentData.News -> result.items.map { it.id }
            is GuardianContentData.Events -> result.items.map { it.id }
        }
        if (ids.any(String::isBlank) || ids.distinct().size != ids.size) throw ApiFailure.InvalidResponse
        return result
    }

    private fun <T> Response<GuardianContentDto<T>>.validated(studentId: String, academicYearId: String): GuardianContentDto<T> {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        val body = body() ?: throw ApiFailure.InvalidResponse
        if (body.studentId != studentId || body.academicYearId != academicYearId) throw ApiFailure.InvalidResponse
        return body
    }
}
