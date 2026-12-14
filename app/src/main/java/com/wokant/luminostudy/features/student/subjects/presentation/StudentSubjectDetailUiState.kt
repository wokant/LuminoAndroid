package com.wokant.luminostudy.features.student.subjects.presentation

import com.wokant.luminostudy.studentdashboard.domain.StudentSubjectDetail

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
