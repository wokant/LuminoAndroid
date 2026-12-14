package com.wokant.luminostudy.auth.presentation

import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.designsystem.components.ContextIcon

/** A display route for the mobile shell; this is presentation policy, not authorization. */
internal data class PortalDestination(
    val label: Int,
    val title: Int = label,
    val icon: ContextIcon,
)

internal object MobilePortalNavigation {
    val home = PortalDestination(R.string.nav_home, icon = ContextIcon.Home)
    val schedule = PortalDestination(R.string.nav_schedule, icon = ContextIcon.Calendar)
    val schedules = PortalDestination(R.string.nav_schedules, icon = ContextIcon.Calendar)
    val subjects = PortalDestination(R.string.nav_subjects, icon = ContextIcon.Subjects)
    val tasks = PortalDestination(R.string.nav_tasks, icon = ContextIcon.Tasks)
    val grades = PortalDestination(R.string.nav_grades, icon = ContextIcon.Grades)
    val teacherGrades = PortalDestination(
        label = R.string.nav_teacher_grades_short,
        title = R.string.nav_grades,
        icon = ContextIcon.Grades,
    )
    val attendance = PortalDestination(R.string.nav_attendance, icon = ContextIcon.Attendance)
    val more = PortalDestination(R.string.nav_more, icon = ContextIcon.More)

    fun primary(role: MobileRole): List<PortalDestination> = when (role) {
        MobileRole.STUDENT -> listOf(home, schedule, subjects, tasks, more)
        MobileRole.GUARDIAN -> listOf(home, schedules, grades, attendance, more)
        MobileRole.TEACHER -> listOf(home, subjects, teacherGrades, attendance, more)
    }

    fun more(role: MobileRole): List<PortalDestination> = when (role) {
        MobileRole.STUDENT -> listOf(
            grades,
            destination(R.string.nav_report_cards, ContextIcon.Reports),
            attendance,
            destination(R.string.nav_messages, ContextIcon.Messages),
            destination(R.string.nav_notifications, ContextIcon.Notifications),
            destination(R.string.nav_events, ContextIcon.Events),
            destination(R.string.nav_my_profile, ContextIcon.Profile),
            destination(R.string.nav_settings, ContextIcon.Settings),
        )
        MobileRole.GUARDIAN -> listOf(
            destination(R.string.nav_student, ContextIcon.Student), subjects, tasks,
            destination(R.string.nav_report_cards, ContextIcon.Reports),
            destination(R.string.nav_messages, ContextIcon.Messages),
            destination(R.string.nav_events, ContextIcon.Events),
            destination(R.string.nav_news, ContextIcon.News),
            destination(R.string.nav_notifications, ContextIcon.Notifications),
            destination(R.string.nav_treasury, ContextIcon.Treasury),
            destination(R.string.nav_enrollments, ContextIcon.Enrollments),
            destination(R.string.nav_documents, ContextIcon.Documents),
            destination(R.string.nav_my_profile, ContextIcon.Profile),
            destination(R.string.nav_settings, ContextIcon.Settings),
        )
        MobileRole.TEACHER -> listOf(
            schedule,
            destination(R.string.nav_messages, ContextIcon.Messages),
            destination(R.string.nav_notifications, ContextIcon.Notifications),
            destination(R.string.nav_academic_reports, ContextIcon.Reports),
            destination(R.string.nav_events, ContextIcon.Events),
            destination(R.string.nav_settings, ContextIcon.Settings),
        )
    }

    private fun destination(label: Int, icon: ContextIcon) = PortalDestination(label = label, icon = icon)
}
