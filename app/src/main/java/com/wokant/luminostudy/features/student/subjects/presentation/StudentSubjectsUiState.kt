package com.wokant.luminostudy.features.student.subjects.presentation

import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject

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
