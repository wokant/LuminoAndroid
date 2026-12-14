package com.wokant.luminostudy.features.student.grades.presentation

import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades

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
