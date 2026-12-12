package com.wokant.luminostudy.studentdashboard.presentation

import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.studentdashboard.domain.StudentSubjectDetail

sealed interface StudentDashboardUiState {
    data object Idle : StudentDashboardUiState
    data object Loading : StudentDashboardUiState
    data class Refreshing(val dashboard: StudentDashboard) : StudentDashboardUiState
    data object Empty : StudentDashboardUiState
    data class Success(val dashboard: StudentDashboard) : StudentDashboardUiState
    data object Unauthorized : StudentDashboardUiState
    data object Forbidden : StudentDashboardUiState
    data object InvalidResponse : StudentDashboardUiState
    data object NetworkUnavailable : StudentDashboardUiState
    data object RequestFailed : StudentDashboardUiState
}

sealed interface StudentSubjectDetailUiState {
    data object Idle : StudentSubjectDetailUiState
    data object Loading : StudentSubjectDetailUiState
    data class Success(val subject: StudentSubjectDetail) : StudentSubjectDetailUiState
    data object Unauthorized : StudentSubjectDetailUiState
    data object Forbidden : StudentSubjectDetailUiState
    data object InvalidResponse : StudentSubjectDetailUiState
    data object NetworkUnavailable : StudentSubjectDetailUiState
    data object RequestFailed : StudentSubjectDetailUiState
}

sealed interface StudentSubjectsUiState {
    data object Idle : StudentSubjectsUiState
    data object Loading : StudentSubjectsUiState
    data object Empty : StudentSubjectsUiState
    data class Success(
        val subjects: List<DashboardSubject>,
        val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus(),
    ) : StudentSubjectsUiState
    data object Unauthorized : StudentSubjectsUiState
    data object Forbidden : StudentSubjectsUiState
    data object InvalidResponse : StudentSubjectsUiState
    data object NetworkUnavailable : StudentSubjectsUiState
    data object RequestFailed : StudentSubjectsUiState
}

sealed interface StudentScheduleUiState {
    data object Idle : StudentScheduleUiState
    data object Loading : StudentScheduleUiState
    data object Empty : StudentScheduleUiState
    data class Success(
        val entries: List<com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem>,
        val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus(),
    ) : StudentScheduleUiState
    data object Unauthorized : StudentScheduleUiState
    data object Forbidden : StudentScheduleUiState
    data object InvalidResponse : StudentScheduleUiState
    data object NetworkUnavailable : StudentScheduleUiState
    data object RequestFailed : StudentScheduleUiState
}

sealed interface StudentGradesUiState {
    data object Idle : StudentGradesUiState
    data object Loading : StudentGradesUiState
    data class Empty(val grades: StudentGrades, val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus()) : StudentGradesUiState
    data class Success(val grades: StudentGrades, val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus()) : StudentGradesUiState
    data object Unauthorized : StudentGradesUiState
    data object Forbidden : StudentGradesUiState
    data object InvalidResponse : StudentGradesUiState
    data object NetworkUnavailable : StudentGradesUiState
    data object RequestFailed : StudentGradesUiState
}

sealed interface StudentAttendanceUiState {
    data object Idle : StudentAttendanceUiState
    data class Loading(
        val previousAttendance: StudentAttendance? = null,
        val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus(),
    ) : StudentAttendanceUiState
    data class Empty(val attendance: StudentAttendance, val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus()) : StudentAttendanceUiState
    data class Success(val attendance: StudentAttendance, val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus()) : StudentAttendanceUiState
    data object Unauthorized : StudentAttendanceUiState
    data object Forbidden : StudentAttendanceUiState
    data object InvalidResponse : StudentAttendanceUiState
    data object NetworkUnavailable : StudentAttendanceUiState
    data object RequestFailed : StudentAttendanceUiState
}
