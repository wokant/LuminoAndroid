package com.wokant.luminostudy.studentdashboard.data

import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.studentdashboard.data.remote.StudentDashboardApi
import com.wokant.luminostudy.studentdashboard.data.remote.toScheduleDomain
import com.wokant.luminostudy.studentdashboard.data.remote.toDomain
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import kotlinx.coroutines.CancellationException
import java.io.IOException
import javax.inject.Inject

class StudentDashboardRemoteRepository @Inject constructor(
    private val api: StudentDashboardApi
) : StudentDashboardRepository {
    override suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String?) = try {
        val response = api.grades(context.schoolId, context.academicYearId, academicPeriodId)
        when {
            response.isSuccessful -> response.body()?.let { Result.success(it.toDomain()) }
                ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> Result.failure(StudentDashboardFailure.Unauthorized.asException())
            response.code() == 403 -> Result.failure(StudentDashboardFailure.Forbidden.asException())
            response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ApiFailure.NotConfigured) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    } catch (_: IOException) {
        Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
    } catch (_: Exception) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    }

    override suspend fun loadAttendance(context: StudentDashboardContext, filters: StudentAttendanceFilters) = try {
        val response = api.attendance(
            schoolId = context.schoolId,
            academicYearId = context.academicYearId,
            from = filters.from,
            to = filters.to,
            academicPeriodId = filters.academicPeriodId,
            subjectId = filters.subjectId,
            status = filters.status
        )
        when {
            response.isSuccessful -> response.body()?.let { Result.success(it.toDomain()) }
                ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> Result.failure(StudentDashboardFailure.Unauthorized.asException())
            response.code() == 403 -> Result.failure(StudentDashboardFailure.Forbidden.asException())
            response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ApiFailure.NotConfigured) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    } catch (_: IOException) {
        Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
    } catch (_: Exception) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    }

    override suspend fun loadSchedule(context: StudentDashboardContext): Result<List<DashboardScheduleItem>> = try {
        val response = api.schedule(context.schoolId, context.academicYearId)
        when {
            response.isSuccessful -> response.body()?.let { Result.success(it.map { entry -> entry.toScheduleDomain() }) }
                ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> Result.failure(StudentDashboardFailure.Unauthorized.asException())
            response.code() == 403 -> Result.failure(StudentDashboardFailure.Forbidden.asException())
            response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ApiFailure.NotConfigured) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    } catch (_: IOException) {
        Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
    } catch (_: Exception) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    }

    override suspend fun loadSubjects(context: StudentDashboardContext) = try {
        val response = api.subjects(context.schoolId, context.academicYearId)
        when {
            response.isSuccessful -> response.body()?.let { Result.success(it.map { subject -> subject.toDomain() }) }
                ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> Result.failure(StudentDashboardFailure.Unauthorized.asException())
            response.code() == 403 -> Result.failure(StudentDashboardFailure.Forbidden.asException())
            response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ApiFailure.NotConfigured) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    } catch (_: IOException) {
        Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
    } catch (_: Exception) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    }

    override suspend fun loadSubjectDetail(context: StudentDashboardContext, assignmentId: String) = try {
        val response = api.subjectDetail(context.schoolId, assignmentId)
        when {
            response.isSuccessful -> response.body()?.let { Result.success(it.toDomain()) }
                ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> Result.failure(StudentDashboardFailure.Unauthorized.asException())
            response.code() == 403 -> Result.failure(StudentDashboardFailure.Forbidden.asException())
            response.code() == 404 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ApiFailure.NotConfigured) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    } catch (_: IOException) {
        Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
    } catch (_: Exception) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    }

    override suspend fun load(context: StudentDashboardContext) = try {
        val response = api.dashboard(context.schoolId, context.academicYearId)
        when {
            response.isSuccessful -> response.body()?.let { Result.success(it.toDomain()) }
                ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> Result.failure(StudentDashboardFailure.Unauthorized.asException())
            response.code() == 403 -> Result.failure(StudentDashboardFailure.Forbidden.asException())
            response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ApiFailure.NotConfigured) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    } catch (_: IOException) {
        Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
    } catch (_: Exception) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    }

    private fun StudentDashboardFailure.asException() = StudentDashboardException(this)
}

class StudentDashboardException(val failure: StudentDashboardFailure) : Exception("Student dashboard request failed")
