package com.wokant.luminostudy.features.teacher.dashboard.presentation

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherAssignment

data class TeacherDashboardContent(val selected: TeacherAssignment, val assignments: List<TeacherAssignment>)

@HiltViewModel
class TeacherDashboardViewModel @Inject constructor() : ViewModel() {
    fun content(assignments: List<TeacherAssignment>, selectedId: String?): TeacherDashboardContent? {
        val selected = assignments.firstOrNull { it.id == selectedId } ?: return null
        return TeacherDashboardContent(selected, assignments)
    }

    fun authorizedSelection(content: TeacherDashboardContent, id: String): String? =
        content.assignments.firstOrNull { it.id == id }?.id
}
