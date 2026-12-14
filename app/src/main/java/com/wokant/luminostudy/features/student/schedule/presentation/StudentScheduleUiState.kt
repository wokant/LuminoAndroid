package com.wokant.luminostudy.features.student.schedule.presentation

import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem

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
