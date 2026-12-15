package com.wokant.luminostudy.features.guardian.progress.data

import com.wokant.luminostudy.features.guardian.academic.data.*
import com.wokant.luminostudy.features.guardian.progress.domain.*
import com.wokant.luminostudy.network.ApiFailure
import retrofit2.Response

class RemoteGuardianProgressRepository(private val api: GuardianAcademicApi) : GuardianProgressRepository {
    override suspend fun load(feature: GuardianProgressFeature, schoolId: String, studentId: String,
        academicYearId: String, periodId: String?): GuardianProgressData {
        if (schoolId.isBlank() || studentId.isBlank() || academicYearId.isBlank()) throw ApiFailure.InvalidResponse
        val result = when (feature) {
            GuardianProgressFeature.GRADES -> api.grades(schoolId, studentId, academicYearId, periodId).bodyOrFail().let { dto ->
                if ((periodId != null && dto.periods.none { it.id == periodId }) ||
                    dto.items.any { it.id.isBlank() || it.subjectName.isBlank() ||
                        dto.periods.none { period -> period.id == it.periodId } || (periodId != null && it.periodId != periodId) })
                    throw ApiFailure.InvalidResponse
                GuardianProgressData.Grades(dto.studentId, dto.academicYearId, dto.periods.map { GuardianPeriod(it.id, it.name) },
                    dto.items.map { GuardianGrade(it.id, it.subjectName, it.score, it.maxScore, it.weight, it.periodId) },
                    dto.summary.map { GuardianGradeSummary(it.periodId, it.period, it.weightedAverage) })
            }
            GuardianProgressFeature.ATTENDANCE -> api.attendance(schoolId, studentId, academicYearId, periodId).bodyOrFail().let { dto ->
                if (dto.items.any { it.id.isBlank() || it.date.isBlank() } ||
                    (periodId != null && dto.periods.none { it.id == periodId })) throw ApiFailure.InvalidResponse
                GuardianProgressData.Attendance(dto.studentId, dto.academicYearId, dto.periods.map { GuardianPeriod(it.id, it.name) },
                    dto.items.map { GuardianAttendanceItem(it.id, it.date, it.status, it.subjectName) },
                    dto.summary.map { GuardianAttendanceSummary(it.status, it.count) })
            }
            GuardianProgressFeature.PROGRESS -> api.progress(schoolId, studentId, academicYearId).bodyOrFail().let { dto ->
                GuardianProgressData.Progress(dto.studentId, dto.academicYearId,
                    dto.grades.map { GuardianGradeSummary(it.periodId, it.period, it.weightedAverage) },
                    dto.attendance.map { GuardianAttendanceSummary(it.status, it.count) },
                    GuardianTaskProgress(dto.tasks.total, dto.tasks.pending, dto.tasks.overdue))
            }
        }
        if (result.studentId != studentId || result.academicYearId != academicYearId) throw ApiFailure.InvalidResponse
        return result
    }

    private fun <T> Response<T>.bodyOrFail(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        return body() ?: throw ApiFailure.InvalidResponse
    }
}
