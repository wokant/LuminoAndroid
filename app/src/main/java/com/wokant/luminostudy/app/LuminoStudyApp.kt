package com.wokant.luminostudy.app

import com.wokant.luminostudy.features.teacher.tasks.presentation.TeacherTasksViewModel
import com.wokant.luminostudy.features.contextselection.presentation.MobileContextLoadingScreen
import com.wokant.luminostudy.features.contextselection.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.features.contextselection.presentation.RoleSelectionScreen
import com.wokant.luminostudy.features.contextselection.presentation.ConnectionRequiredScreen
import com.wokant.luminostudy.features.contextselection.presentation.ContextUnavailableScreen
import com.wokant.luminostudy.features.contextselection.presentation.NoAuthorizedContextScreen
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.wokant.luminostudy.features.contextselection.presentation.ConnectionRequiredScreen
import com.wokant.luminostudy.features.contextselection.presentation.ContextUnavailableScreen
import com.wokant.luminostudy.features.contextselection.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.auth.presentation.LoginScreen
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.features.contextselection.presentation.MobileContextLoadingScreen
import com.wokant.luminostudy.auth.presentation.MobileContextUiState
import com.wokant.luminostudy.auth.presentation.MobileContextViewModel
import com.wokant.luminostudy.features.contextselection.presentation.NoAuthorizedContextScreen
import com.wokant.luminostudy.auth.presentation.RolePortalScreen
import com.wokant.luminostudy.features.contextselection.presentation.RoleSelectionScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsViewModel
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleViewModel
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesViewModel
import com.wokant.luminostudy.features.student.tasks.presentation.StudentTasksViewModel
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceViewModel
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.features.teacher.attendance.presentation.TeacherAttendanceViewModel
import com.wokant.luminostudy.features.teacher.grades.presentation.TeacherGradesViewModel
import com.wokant.luminostudy.features.teacher.studentsschedule.presentation.TeacherAcademicViewModel
import com.wokant.luminostudy.features.teacher.dashboard.presentation.TeacherDashboardViewModel
import com.wokant.luminostudy.features.teacher.contextselection.presentation.TeacherContextViewModel
import com.wokant.luminostudy.features.teacher.contextselection.presentation.TeacherContextRoute
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContextViewModel
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContentInsets
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianChildSelectionScreen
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
import com.wokant.luminostudy.ui.splash.SplashScreen
import kotlinx.coroutines.delay

@Composable
fun LuminoStudyApp(
    loginViewModel: LoginViewModel,
    contextViewModel: MobileContextViewModel,
    studentDashboardViewModel: StudentDashboardViewModel,
    studentSubjectsViewModel: StudentSubjectsViewModel? = null,
    studentScheduleViewModel: StudentScheduleViewModel? = null,
    studentGradesViewModel: StudentGradesViewModel? = null,
    studentAttendanceViewModel: StudentAttendanceViewModel? = null,
    studentTasksViewModel: StudentTasksViewModel? = null,
    guardianContextViewModel: GuardianContextViewModel? = null,
    guardianDashboardViewModel: GuardianDashboardViewModel? = null,
    guardianSubjectsViewModel: GuardianSubjectsViewModel? = null,
    guardianSubjectDetailViewModel: GuardianSubjectDetailViewModel? = null,
    guardianScheduleViewModel: GuardianScheduleViewModel? = null,
    guardianGradesViewModel: GuardianGradesViewModel? = null,
    guardianAttendanceViewModel: GuardianAttendanceViewModel? = null,
    guardianProgressViewModel: GuardianProgressOverviewViewModel? = null,
    guardianTasksViewModel: GuardianTasksViewModel? = null,
    guardianNewsViewModel: GuardianNewsViewModel? = null,
    guardianEventsViewModel: GuardianEventsViewModel? = null,
    guardianNotificationsViewModel: GuardianNotificationsViewModel? = null,
    teacherContextViewModel: TeacherContextViewModel? = null,
    teacherDashboardViewModel: TeacherDashboardViewModel? = null,
    teacherAcademicViewModel: TeacherAcademicViewModel? = null,
    teacherTasksViewModel: TeacherTasksViewModel? = null,
    teacherGradesViewModel: TeacherGradesViewModel? = null,
    teacherAttendanceViewModel: TeacherAttendanceViewModel? = null,
) {
    val loginState by loginViewModel.state.collectAsState()
    val user by loginViewModel.session.collectAsState()
    val contextState by contextViewModel.state.collectAsState()
    val navController = rememberNavController()
    var splashDurationElapsed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(1_000)
        splashDurationElapsed = true
    }

    val destination = when {
        !splashDurationElapsed || !loginState.isInitialized -> Route.SPLASH
        loginState.requiresOnlineVerification -> Route.CONNECTION_REQUIRED
        user == null -> Route.LOGIN
        contextState is MobileContextUiState.Loading || contextState is MobileContextUiState.SignedOut -> Route.SPLASH
        contextState is MobileContextUiState.Institutions -> Route.INSTITUTIONS
        contextState is MobileContextUiState.Roles -> Route.ROLES
        contextState is MobileContextUiState.Portal -> Route.PORTAL
        contextState is MobileContextUiState.NoAuthorizedContext -> Route.NO_ACCESS
        contextState is MobileContextUiState.ConnectionError -> Route.CONNECTION_ERROR
        else -> Route.SPLASH
    }

    val portalContext = (contextState as? MobileContextUiState.Portal)
    LaunchedEffect(portalContext?.user?.id, portalContext?.context) {
        val portal = portalContext
        if (portal?.context?.role != MobileRole.TEACHER) teacherContextViewModel?.clear()
        teacherAcademicViewModel?.clear()
        teacherGradesViewModel?.clear()
        teacherTasksViewModel?.clear()
        teacherAttendanceViewModel?.clear()
        if (portal == null) {
            guardianContextViewModel?.clear()
            guardianDashboardViewModel?.clear()
            guardianSubjectsViewModel?.clear()
            guardianSubjectDetailViewModel?.clear()
            guardianScheduleViewModel?.clear()
            guardianGradesViewModel?.clear()
            guardianAttendanceViewModel?.clear()
            guardianProgressViewModel?.clear()
            guardianTasksViewModel?.clear()
            guardianNewsViewModel?.clear()
            guardianEventsViewModel?.clear()
            guardianNotificationsViewModel?.clear()
            studentDashboardViewModel.clear()
            studentSubjectsViewModel?.clear()
            studentScheduleViewModel?.clear()
            studentGradesViewModel?.clear()
            studentAttendanceViewModel?.clear()
            studentTasksViewModel?.clear()
        } else {
            if (portal.context.role == MobileRole.GUARDIAN) {
                guardianDashboardViewModel?.clear()
                guardianSubjectsViewModel?.clear()
                guardianSubjectDetailViewModel?.clear()
                guardianScheduleViewModel?.clear()
                guardianGradesViewModel?.clear()
                guardianAttendanceViewModel?.clear()
                guardianProgressViewModel?.clear()
            guardianTasksViewModel?.clear()
            guardianNewsViewModel?.clear()
            guardianEventsViewModel?.clear()
            guardianNotificationsViewModel?.clear()
                guardianContextViewModel?.load(portal.user.id, portal.context.schoolId)
            } else {
                guardianContextViewModel?.clear()
                guardianDashboardViewModel?.clear()
                guardianSubjectsViewModel?.clear()
                guardianSubjectDetailViewModel?.clear()
                guardianScheduleViewModel?.clear()
                guardianGradesViewModel?.clear()
                guardianAttendanceViewModel?.clear()
                guardianProgressViewModel?.clear()
            guardianTasksViewModel?.clear()
            guardianNewsViewModel?.clear()
            guardianEventsViewModel?.clear()
            guardianNotificationsViewModel?.clear()
            }
            if (portal.context.role == MobileRole.STUDENT) {
                studentDashboardViewModel.confirmOnlineContext(portal.validatedNetworkRevision)
                studentSubjectsViewModel?.confirmOnlineContext(portal.validatedNetworkRevision)
                studentScheduleViewModel?.confirmOnlineContext(portal.validatedNetworkRevision)
                studentGradesViewModel?.confirmOnlineContext(portal.validatedNetworkRevision)
                studentAttendanceViewModel?.confirmOnlineContext(portal.validatedNetworkRevision)
                studentDashboardViewModel.load(portal.context, portal.user.id)
            } else {
                studentDashboardViewModel.clear()
                studentSubjectsViewModel?.clear()
                studentScheduleViewModel?.clear()
                studentGradesViewModel?.clear()
                studentAttendanceViewModel?.clear()
            studentTasksViewModel?.clear()
            }
        }
    }

    LaunchedEffect(destination) {
        navController.replaceRoot(destination.route)
    }

    NavHost(navController = navController, startDestination = Route.SPLASH.route) {
        composable(Route.SPLASH.route) { SplashScreen() }
        composable(Route.LOGIN.route) { LoginScreen(loginViewModel) }
        composable(Route.CONNECTION_REQUIRED.route) {
            ConnectionRequiredScreen(loginViewModel::retryRestoreSession, Modifier.safeDrawingPadding())
        }
        composable(Route.INSTITUTIONS.route) {
            val selection = contextState as? MobileContextUiState.Institutions
            if (selection == null) MobileContextLoadingScreen() else InstitutionSelectionScreen(
                user = selection.user,
                institutions = selection.options,
                onSelect = contextViewModel::chooseInstitution,
                onLogout = loginViewModel::logout
            )
        }
        composable(Route.ROLES.route) {
            val selection = contextState as? MobileContextUiState.Roles
            if (selection == null) MobileContextLoadingScreen() else RoleSelectionScreen(
                user = selection.user,
                institution = selection.institution,
                onSelect = contextViewModel::chooseRole,
                onChangeInstitution = contextViewModel::changeInstitution,
                onLogout = loginViewModel::logout
            )
        }
        composable(Route.PORTAL.route) {
            val portal = contextState as? MobileContextUiState.Portal
            if (portal == null) MobileContextLoadingScreen() else {
                val institution = portal.user.membership(portal.context.schoolId)
                if (institution == null || portal.context.role !in institution.roles) {
                    MobileContextLoadingScreen()
                    LaunchedEffect(portal.context, institution) { contextViewModel.changeInstitution() }
                } else if (portal.context.role == MobileRole.GUARDIAN && guardianContextViewModel != null && guardianDashboardViewModel != null) {
                    GuardianContentInsets {
                        GuardianChildSelectionScreen(
                            viewModel = guardianContextViewModel,
                            dashboardViewModel = guardianDashboardViewModel,
                            subjectsViewModel = guardianSubjectsViewModel,
                            subjectDetailViewModel = guardianSubjectDetailViewModel,
                            scheduleViewModel = guardianScheduleViewModel,
                            gradesViewModel = guardianGradesViewModel,
                            attendanceViewModel = guardianAttendanceViewModel,
                            progressViewModel = guardianProgressViewModel,
                            tasksViewModel = guardianTasksViewModel,
                            newsViewModel = guardianNewsViewModel,
                            eventsViewModel = guardianEventsViewModel,
                            notificationsViewModel = guardianNotificationsViewModel,
                            activeUserId = portal.user.id,
                            activeSchoolId = portal.context.schoolId,
                            institutionName = institution.schoolName,
                            onChangeInstitution = contextViewModel::changeInstitution,
                            onChangeRole = contextViewModel::changeRole,
                            onLogout = loginViewModel::logout,
                            onRetry = { guardianContextViewModel.load(portal.user.id, portal.context.schoolId) },
                        )
                    }
                } else if (portal.context.role == MobileRole.TEACHER && teacherContextViewModel != null && teacherDashboardViewModel != null && teacherAcademicViewModel != null && teacherGradesViewModel != null && teacherTasksViewModel != null && teacherAttendanceViewModel != null) {
                    TeacherContextRoute(
                        viewModel = teacherContextViewModel,
                        dashboardViewModel = teacherDashboardViewModel,
                        academicViewModel = teacherAcademicViewModel,
                        gradesViewModel = teacherGradesViewModel,
                        tasksViewModel = teacherTasksViewModel,
                        attendanceViewModel = teacherAttendanceViewModel,
                        userId = portal.user.id,
                        schoolId = portal.context.schoolId,
                        institutionName = institution.schoolName,
                        onChangeInstitution = contextViewModel::changeInstitution,
                        onChangeRole = contextViewModel::changeRole,
                        onLogout = loginViewModel::logout,
                    )
                } else RolePortalScreen(
                    user = portal.user,
                    context = portal.context,
                    institution = institution,
                    loginViewModel = loginViewModel,
                    onChangeInstitution = contextViewModel::changeInstitution,
                    onChangeRole = contextViewModel::changeRole,
                    studentDashboardViewModel = studentDashboardViewModel,
                    studentSubjectsViewModel = studentSubjectsViewModel,
                    studentScheduleViewModel = studentScheduleViewModel,
                    studentGradesViewModel = studentGradesViewModel,
                    studentAttendanceViewModel = studentAttendanceViewModel,
                    studentTasksViewModel = studentTasksViewModel,
                    connectivityRefreshRevision = portal.connectivityRefreshRevision,
                    validatedNetworkRevision = portal.validatedNetworkRevision,
                    offlineVerificationRequired = portal.offlineVerificationRequired,
                    onRetryConnection = contextViewModel::retryPortalConnection,
                )
            }
        }
        composable(Route.NO_ACCESS.route) { NoAuthorizedContextScreen(onLogout = loginViewModel::logout) }
        composable(Route.CONNECTION_ERROR.route) {
            val error = contextState as? MobileContextUiState.ConnectionError
            ContextUnavailableScreen(
                message = error?.message?.resourceId ?: com.wokant.luminostudy.R.string.error_access_check_failed,
                retryable = true,
                onRetry = contextViewModel::retry,
                onLogout = loginViewModel::logout
            )
        }
    }
}

private enum class Route(val route: String) {
    SPLASH("splash"), LOGIN("login"), INSTITUTIONS("institutions"), ROLES("roles"), PORTAL("portal"),
    NO_ACCESS("no-access"), CONNECTION_ERROR("connection-error"), CONNECTION_REQUIRED("connection-required")
}

private fun NavHostController.replaceRoot(route: String) {
    if (currentDestination?.route == route) return
    navigate(route) {
        popUpTo(graph.startDestinationId) { inclusive = true }
        launchSingleTop = true
    }
}
