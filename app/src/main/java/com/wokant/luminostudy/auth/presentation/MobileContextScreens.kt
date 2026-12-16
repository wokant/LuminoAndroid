package com.wokant.luminostudy.auth.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.School
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsViewModel
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleViewModel
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesViewModel
import com.wokant.luminostudy.features.student.tasks.presentation.StudentTasksViewModel
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceViewModel
import com.wokant.luminostudy.designsystem.components.ContextGlyph
import com.wokant.luminostudy.designsystem.components.ContextIcon
import com.wokant.luminostudy.features.contextselection.presentation.icon
import com.wokant.luminostudy.features.contextselection.presentation.stringRes

@Composable
fun RolePortalScreen(
    user: SessionUser,
    context: MobileContext,
    institution: SchoolMembership,
    loginViewModel: LoginViewModel,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    studentDashboardViewModel: StudentDashboardViewModel? = null,
    studentSubjectsViewModel: StudentSubjectsViewModel? = null,
    studentScheduleViewModel: StudentScheduleViewModel? = null,
    studentGradesViewModel: StudentGradesViewModel? = null,
    studentAttendanceViewModel: StudentAttendanceViewModel? = null,
    studentTasksViewModel: StudentTasksViewModel? = null,
    connectivityRefreshRevision: Long = 0,
    validatedNetworkRevision: Long = 0,
    offlineVerificationRequired: Boolean = false,
    onRetryConnection: () -> Unit = {},
) {
    val primaryDestinations = MobilePortalNavigation.primary(context.role)
    val moreDestinations = MobilePortalNavigation.more(context.role)
    var currentDestinationTitle by rememberSaveable(context.role) { mutableIntStateOf(MobilePortalNavigation.home.title) }
    var showingMore by rememberSaveable(context.role) { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showLogoutAllConfirmation by remember { mutableStateOf(false) }
    val loginState by loginViewModel.state.collectAsState()
    val roleName = stringResource(context.role.stringRes())
    val actionsAccessibilityLabel = stringResource(R.string.portal_actions_accessibility, institution.schoolName)
    val currentDestination = (primaryDestinations + moreDestinations).firstOrNull { it.title == currentDestinationTitle } ?: MobilePortalNavigation.home
    val selectedDestination = if (showingMore || primaryDestinations.none { it.title == currentDestination.title }) {
        MobilePortalNavigation.more
    } else currentDestination

    LaunchedEffect(user.id, context.schoolId, currentDestination.title, showingMore) {
        if (!showingMore && context.role == MobileRole.STUDENT && currentDestination.title == MobilePortalNavigation.subjects.title) {
            if (studentSubjectsViewModel != null) studentSubjectsViewModel.load(context, user.id)
            else studentDashboardViewModel?.loadSubjects(context, sessionUserId = user.id)
        }
        if (!showingMore && context.role == MobileRole.STUDENT && currentDestination.title == MobilePortalNavigation.schedule.title) {
            if (studentScheduleViewModel != null) studentScheduleViewModel.load(context, user.id)
            else studentDashboardViewModel?.loadSchedule(context, sessionUserId = user.id)
        }
        if (!showingMore && context.role == MobileRole.STUDENT && currentDestination.title == MobilePortalNavigation.grades.title) {
            if (studentGradesViewModel != null) studentGradesViewModel.load(context, userId = user.id)
            else studentDashboardViewModel?.loadGrades(context, sessionUserId = user.id)
        }
        if (!showingMore && context.role == MobileRole.STUDENT && currentDestination.title == MobilePortalNavigation.attendance.title) {
            if (studentAttendanceViewModel != null) studentAttendanceViewModel.load(context, userId = user.id)
            else studentDashboardViewModel?.loadAttendance(context, sessionUserId = user.id)
        }
    }

    LaunchedEffect(user.id, connectivityRefreshRevision) {
        if (connectivityRefreshRevision == 0L || context.role != MobileRole.STUDENT) return@LaunchedEffect
        val onlineContextVerified = when (currentDestination.title) {
            MobilePortalNavigation.home.title -> studentDashboardViewModel?.confirmOnlineContext(validatedNetworkRevision) == true
            MobilePortalNavigation.subjects.title -> studentSubjectsViewModel?.confirmOnlineContext(validatedNetworkRevision)
                ?: (studentDashboardViewModel?.confirmOnlineContext(validatedNetworkRevision) == true)
            MobilePortalNavigation.schedule.title -> studentScheduleViewModel?.confirmOnlineContext(validatedNetworkRevision)
                ?: (studentDashboardViewModel?.confirmOnlineContext(validatedNetworkRevision) == true)
            MobilePortalNavigation.grades.title -> studentGradesViewModel?.confirmOnlineContext(validatedNetworkRevision)
                ?: (studentDashboardViewModel?.confirmOnlineContext(validatedNetworkRevision) == true)
            MobilePortalNavigation.attendance.title -> studentAttendanceViewModel?.confirmOnlineContext(validatedNetworkRevision)
                ?: (studentDashboardViewModel?.confirmOnlineContext(validatedNetworkRevision) == true)
            else -> false
        }
        if (!onlineContextVerified) return@LaunchedEffect
        if (showingMore) return@LaunchedEffect
        when (currentDestination.title) {
            MobilePortalNavigation.home.title -> studentDashboardViewModel?.refreshActiveDashboard(context, user.id)
            MobilePortalNavigation.subjects.title -> if (studentSubjectsViewModel != null) studentSubjectsViewModel.refresh(context, user.id)
                else studentDashboardViewModel?.loadSubjects(context, user.id)
            MobilePortalNavigation.schedule.title -> if (studentScheduleViewModel != null) studentScheduleViewModel.load(context, user.id)
                else studentDashboardViewModel?.loadSchedule(context, user.id)
            MobilePortalNavigation.grades.title -> if (studentGradesViewModel != null) studentGradesViewModel.refresh(context, user.id)
                else studentDashboardViewModel?.refreshActiveGrades(context, user.id)
            MobilePortalNavigation.attendance.title -> if (studentAttendanceViewModel != null) studentAttendanceViewModel.refresh(context, user.id)
                else studentDashboardViewModel?.refreshActiveAttendance(context, user.id)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                modifier = Modifier.testTag("portalNavigationBar"),
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp
            ) {
                primaryDestinations.forEach { destination ->
                    val isSelected = destination.title == selectedDestination.title
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            if (destination == MobilePortalNavigation.more) {
                                showingMore = true
                            } else {
                                currentDestinationTitle = destination.title
                                showingMore = false
                            }
                        },
                        icon = {
                            ContextGlyph(
                                destination.icon,
                                Modifier.size(24.dp),
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        label = {
                            Text(
                                stringResource(destination.label),
                                maxLines = 2,
                                softWrap = true,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.semantics { selected = isSelected }
                            .testTag("portal-nav-${destination.label}"),
                    )
                }
            }
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Spacer(Modifier.weight(1f))
                Box {
                    androidx.compose.material3.IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(48.dp).testTag("portal-context-actions").semantics {
                            contentDescription = actionsAccessibilityLabel
                        }
                    ) {
                        ContextGlyph(ContextIcon.Profile, Modifier.size(24.dp), MaterialTheme.colorScheme.primary)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        Text(
                            stringResource(R.string.context_actions_heading),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.change_institution)) },
                            leadingIcon = { ContextGlyph(ContextIcon.Institution, Modifier.size(20.dp), MaterialTheme.colorScheme.primary) },
                            modifier = Modifier.testTag("portal-action-change-institution"),
                            onClick = { menuExpanded = false; onChangeInstitution() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.change_profile)) },
                            leadingIcon = { ContextGlyph(context.role.icon(), Modifier.size(20.dp), MaterialTheme.colorScheme.primary) },
                            modifier = Modifier.testTag("portal-action-change-profile"),
                            onClick = { menuExpanded = false; onChangeRole() }
                        )
                        HorizontalDivider()
                        Text(
                            stringResource(R.string.session_actions_heading),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sign_out)) },
                            leadingIcon = { ContextGlyph(ContextIcon.SignOut, Modifier.size(20.dp), MaterialTheme.colorScheme.error) },
                            modifier = Modifier.testTag("portal-action-sign-out"),
                            onClick = { menuExpanded = false; loginViewModel.logout() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sign_out_all)) },
                            leadingIcon = { ContextGlyph(ContextIcon.SignOutAll, Modifier.size(20.dp), MaterialTheme.colorScheme.error) },
                            modifier = Modifier.testTag("portal-action-sign-out-all"),
                            onClick = { menuExpanded = false; showLogoutAllConfirmation = true }
                        )
                    }
                }
            }

            Text(stringResource(currentDestination.title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(institution.schoolName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(R.string.portal_role_format, roleName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.profile_full_name, user.firstName, user.lastName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (showingMore) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    items(moreDestinations, key = { it.title }) { destination ->
                        TextButton(
                            onClick = { currentDestinationTitle = destination.title; showingMore = false },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                ContextGlyph(destination.icon, Modifier.size(22.dp), MaterialTheme.colorScheme.primary)
                                Text(stringResource(destination.label), modifier = Modifier.weight(1f).padding(start = 12.dp), textAlign = TextAlign.Start)
                                ContextGlyph(ContextIcon.Chevron, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            } else {
                StudentPortalDestinationContent(
                    user = user,
                    context = context,
                    institutionName = institution.schoolName,
                    destination = currentDestination,
                    viewModel = studentDashboardViewModel,
                    subjectsViewModel = studentSubjectsViewModel,
                    scheduleViewModel = studentScheduleViewModel,
                    gradesViewModel = studentGradesViewModel,
                    attendanceViewModel = studentAttendanceViewModel,
                    tasksViewModel = studentTasksViewModel,
                    networkRevision = validatedNetworkRevision,
                    offlineVerificationRequired = offlineVerificationRequired,
                    onRetryConnection = onRetryConnection,
                    modifier = Modifier.weight(1f),
                )
            }

            loginState.logoutMessage?.let { message ->
                LogoutNotice(message)
            }
        }
    }
    if (showLogoutAllConfirmation) {
        AlertDialog(
            modifier = Modifier.testTag("logout-all-confirmation"),
            onDismissRequest = { showLogoutAllConfirmation = false },
            title = { Text(stringResource(R.string.sign_out_all)) },
            text = { Text(stringResource(R.string.sign_out_all_confirmation)) },
            confirmButton = {
                TextButton(
                    onClick = { showLogoutAllConfirmation = false; loginViewModel.logoutAll() },
                    modifier = Modifier.testTag("confirm-sign-out-all")
                ) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutAllConfirmation = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}
