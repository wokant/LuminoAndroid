package com.wokant.luminostudy.features.teacher.dashboard

import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherAssignment
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherReference
import com.wokant.luminostudy.features.teacher.dashboard.presentation.TeacherDashboardViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TeacherDashboardViewModelTest {
    @Test fun onlyAuthorizedAssignmentsCanBecomeActive() {
        val reference = TeacherReference("ref", "Synthetic")
        val assignment = TeacherAssignment("authorized", reference, reference, reference)
        val model = TeacherDashboardViewModel()
        assertNull(model.content(listOf(assignment), "foreign"))
        val content = requireNotNull(model.content(listOf(assignment), "authorized"))
        assertEquals("authorized", model.authorizedSelection(content, "authorized"))
        assertNull(model.authorizedSelection(content, "foreign"))
    }
}
