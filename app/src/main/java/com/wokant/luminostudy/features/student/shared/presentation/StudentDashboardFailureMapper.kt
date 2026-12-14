package com.wokant.luminostudy.features.student.shared.presentation

import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardException
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure

/** Converts domain/data failures into the presentation state owned by each student feature. */
internal object StudentDashboardFailureMapper {
    fun dashboard(error: Throwable): StudentDashboardUiState = when (error.failure()) {
        StudentDashboardFailure.Unauthorized -> StudentDashboardUiState.Unauthorized
        StudentDashboardFailure.Forbidden -> StudentDashboardUiState.Forbidden
        StudentDashboardFailure.InvalidResponse -> StudentDashboardUiState.InvalidResponse
        StudentDashboardFailure.NetworkUnavailable -> StudentDashboardUiState.NetworkUnavailable
        else -> StudentDashboardUiState.RequestFailed
    }

    fun subjectDetail(error: Throwable): StudentSubjectDetailUiState = when (error.failure()) {
        StudentDashboardFailure.Unauthorized -> StudentSubjectDetailUiState.Unauthorized
        StudentDashboardFailure.Forbidden -> StudentSubjectDetailUiState.Forbidden
        StudentDashboardFailure.InvalidResponse -> StudentSubjectDetailUiState.InvalidResponse
        StudentDashboardFailure.NetworkUnavailable -> StudentSubjectDetailUiState.NetworkUnavailable
        else -> StudentSubjectDetailUiState.RequestFailed
    }

    fun subjects(error: Throwable): StudentSubjectsUiState = when (error.failure()) {
        StudentDashboardFailure.Unauthorized -> StudentSubjectsUiState.Unauthorized
        StudentDashboardFailure.Forbidden -> StudentSubjectsUiState.Forbidden
        StudentDashboardFailure.InvalidResponse -> StudentSubjectsUiState.InvalidResponse
        StudentDashboardFailure.NetworkUnavailable -> StudentSubjectsUiState.NetworkUnavailable
        else -> StudentSubjectsUiState.RequestFailed
    }

    fun schedule(error: Throwable): StudentScheduleUiState = when (error.failure()) {
        StudentDashboardFailure.Unauthorized -> StudentScheduleUiState.Unauthorized
        StudentDashboardFailure.Forbidden -> StudentScheduleUiState.Forbidden
        StudentDashboardFailure.InvalidResponse -> StudentScheduleUiState.InvalidResponse
        StudentDashboardFailure.NetworkUnavailable -> StudentScheduleUiState.NetworkUnavailable
        else -> StudentScheduleUiState.RequestFailed
    }

    fun grades(error: Throwable): StudentGradesUiState = when (error.failure()) {
        StudentDashboardFailure.Unauthorized -> StudentGradesUiState.Unauthorized
        StudentDashboardFailure.Forbidden -> StudentGradesUiState.Forbidden
        StudentDashboardFailure.InvalidResponse -> StudentGradesUiState.InvalidResponse
        StudentDashboardFailure.NetworkUnavailable -> StudentGradesUiState.NetworkUnavailable
        else -> StudentGradesUiState.RequestFailed
    }

    fun attendance(error: Throwable): StudentAttendanceUiState = when (error.failure()) {
        StudentDashboardFailure.Unauthorized -> StudentAttendanceUiState.Unauthorized
        StudentDashboardFailure.Forbidden -> StudentAttendanceUiState.Forbidden
        StudentDashboardFailure.InvalidResponse -> StudentAttendanceUiState.InvalidResponse
        StudentDashboardFailure.NetworkUnavailable -> StudentAttendanceUiState.NetworkUnavailable
        else -> StudentAttendanceUiState.RequestFailed
    }

    private fun Throwable.failure(): StudentDashboardFailure? =
        (this as? StudentDashboardException)?.failure
}
