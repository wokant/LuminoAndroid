package com.wokant.luminostudy.features.student.attendance.presentation

import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance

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
