package com.wokant.luminostudy.features.student.dashboard.presentation

import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard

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
