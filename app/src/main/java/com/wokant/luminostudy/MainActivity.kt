package com.wokant.luminostudy

import com.wokant.luminostudy.features.teacher.tasks.presentation.TeacherTasksViewModel
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.wokant.luminostudy.features.teacher.dashboard.presentation.TeacherDashboardViewModel
import com.wokant.luminostudy.features.teacher.contextselection.presentation.TeacherContextViewModel
import com.wokant.luminostudy.features.teacher.studentsschedule.presentation.TeacherAcademicViewModel
import com.wokant.luminostudy.features.teacher.grades.presentation.TeacherGradesViewModel
import com.wokant.luminostudy.features.teacher.attendance.presentation.TeacherAttendanceViewModel
import com.wokant.luminostudy.app.LuminoStudyApp
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.MobileContextViewModel
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContextViewModel
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardViewModel
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectsViewModel
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectDetailViewModel
import com.wokant.luminostudy.features.guardian.notifications.presentation.GuardianNotificationsViewModel
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianTasksViewModel
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianNewsViewModel
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianEventsViewModel
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianGradesViewModel
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianAttendanceViewModel
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianProgressOverviewViewModel
import com.wokant.luminostudy.features.guardian.schedule.presentation.GuardianScheduleViewModel
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsViewModel
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleViewModel
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesViewModel
import com.wokant.luminostudy.features.student.tasks.presentation.StudentTasksViewModel
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceViewModel
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val teacherAttendanceViewModel: TeacherAttendanceViewModel by viewModels()
    private val teacherTasksViewModel: TeacherTasksViewModel by viewModels()
    private val teacherGradesViewModel: TeacherGradesViewModel by viewModels()
    private val teacherAcademicViewModel: TeacherAcademicViewModel by viewModels()
    private val teacherDashboardViewModel: TeacherDashboardViewModel by viewModels()
    private val teacherContextViewModel: TeacherContextViewModel by viewModels()
    private val loginViewModel: LoginViewModel by viewModels()
    private val contextViewModel: MobileContextViewModel by viewModels()
    private val studentDashboardViewModel: StudentDashboardViewModel by viewModels()
    private val studentSubjectsViewModel: StudentSubjectsViewModel by viewModels()
    private val studentScheduleViewModel: StudentScheduleViewModel by viewModels()
    private val studentGradesViewModel: StudentGradesViewModel by viewModels()
    private val studentTasksViewModel: StudentTasksViewModel by viewModels()
    private val studentAttendanceViewModel: StudentAttendanceViewModel by viewModels()
    private val guardianContextViewModel: GuardianContextViewModel by viewModels()
    private val guardianDashboardViewModel: GuardianDashboardViewModel by viewModels()
    private val guardianSubjectsViewModel: GuardianSubjectsViewModel by viewModels()
    private val guardianSubjectDetailViewModel: GuardianSubjectDetailViewModel by viewModels()
    private val guardianNotificationsViewModel: GuardianNotificationsViewModel by viewModels()
    private val guardianTasksViewModel: GuardianTasksViewModel by viewModels()
    private val guardianNewsViewModel: GuardianNewsViewModel by viewModels()
    private val guardianEventsViewModel: GuardianEventsViewModel by viewModels()
    private val guardianGradesViewModel: GuardianGradesViewModel by viewModels()
    private val guardianAttendanceViewModel: GuardianAttendanceViewModel by viewModels()
    private val guardianProgressViewModel: GuardianProgressOverviewViewModel by viewModels()
    private val guardianScheduleViewModel: GuardianScheduleViewModel by viewModels()

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.wokant.luminostudy.app.AppLocale.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        studentDashboardViewModel.recheckOfflineSnapshotAccess()
        studentSubjectsViewModel.recheckOfflineSnapshotAccess()
        studentScheduleViewModel.recheckOfflineSnapshotAccess()
        studentGradesViewModel.recheckOfflineSnapshotAccess()
        studentAttendanceViewModel.recheckOfflineSnapshotAccess()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LuminoStudyTheme {
                LuminoStudyApp(
                    loginViewModel,
                    contextViewModel,
                    studentDashboardViewModel,
                    studentSubjectsViewModel,
                    studentScheduleViewModel,
                    studentGradesViewModel,
                    studentAttendanceViewModel,
                    studentTasksViewModel,
                    guardianContextViewModel,
                    guardianDashboardViewModel,
                    guardianSubjectsViewModel,
                    guardianSubjectDetailViewModel,
                    guardianScheduleViewModel,
                    guardianGradesViewModel,
                    guardianAttendanceViewModel,
                    guardianProgressViewModel,
                    guardianTasksViewModel,
                    guardianNewsViewModel,
                    guardianEventsViewModel,
                    guardianNotificationsViewModel,
                    teacherContextViewModel,
                    teacherDashboardViewModel,
                    teacherAcademicViewModel,
                    teacherTasksViewModel,
                    teacherGradesViewModel,
                    teacherAttendanceViewModel,
                )
            }
        }
    }
}
