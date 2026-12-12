package com.wokant.luminostudy.auth.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.designsystem.brand.LuminoLogo
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.studentdashboard.presentation.StudentGradesScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentAttendanceScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentScheduleScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentScheduleUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentSubjectsScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentSubjectsUiState

@Composable
fun MobileContextLoadingScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.context_verifying_access), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun InstitutionSelectionScreen(
    user: SessionUser,
    institutions: List<SchoolMembership>,
    onSelect: (String) -> Unit,
    onLogout: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { LuminoLogo(Modifier.size(width = 88.dp, height = 70.dp)) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.select_institution_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(R.string.select_institution_description),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.profile_full_name, user.firstName, user.lastName),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            items(institutions, key = SchoolMembership::schoolId) { institution ->
                InstitutionOption(institution = institution, onSelect = { onSelect(institution.schoolId) })
            }
            item {
                OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    ContextGlyph(ContextIcon.SignOut, Modifier.size(20.dp), MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.sign_out), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun InstitutionOption(institution: SchoolMembership, onSelect: () -> Unit) {
    val androidContext = LocalContext.current
    val roles = institution.roles.sortedBy(MobileRole::name)
        .joinToString(" · ") { androidContext.getString(it.stringRes()) }
    val accessLabel = stringResource(R.string.institution_option_accessibility, institution.schoolName, roles)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = SemanticsRole.Button, onClick = onSelect)
            .semantics(mergeDescendants = true) {
                this.role = SemanticsRole.Button
                contentDescription = accessLabel
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IconBadge(ContextIcon.Institution)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    institution.schoolName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(roles, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ContextGlyph(ContextIcon.Chevron, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun RoleSelectionScreen(
    user: SessionUser,
    institution: SchoolMembership,
    onSelect: (MobileRole) -> Unit,
    onChangeInstitution: () -> Unit,
    onLogout: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp).testTag("role-selector-list"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { LuminoLogo(Modifier.size(width = 88.dp, height = 70.dp)) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.select_profile_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        institution.schoolName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.select_profile_description),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.profile_full_name, user.firstName, user.lastName),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            items(institution.roles.sortedBy(MobileRole::name), key = MobileRole::name) { role ->
                RoleOption(role = role, onSelect = { onSelect(role) })
            }
            item {
                OutlinedButton(onClick = onChangeInstitution, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    ContextGlyph(ContextIcon.Institution, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.change_institution), modifier = Modifier.padding(start = 8.dp))
                }
            }
            item {
                OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    ContextGlyph(ContextIcon.SignOut, Modifier.size(20.dp), MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.sign_out), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun RoleOption(role: MobileRole, onSelect: () -> Unit) {
    val displayName = stringResource(role.stringRes())
    val accessLabel = stringResource(R.string.role_option_accessibility, displayName.lowercase())
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = SemanticsRole.Button, onClick = onSelect)
            .semantics(mergeDescendants = true) {
                        this.role = SemanticsRole.Button
                contentDescription = accessLabel
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IconBadge(role.icon())
            Text(
                displayName,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            ContextGlyph(ContextIcon.Chevron, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ConnectionRequiredScreen(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.connection_required_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.connection_required_message),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.retry_connection))
        }
    }
}

@Composable
fun ContextUnavailableScreen(
    message: Int,
    retryable: Boolean,
    onRetry: () -> Unit,
    onLogout: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ContextGlyph(ContextIcon.AccessDenied, Modifier.size(44.dp), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.context_access_restricted), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(message), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Spacer(Modifier.height(24.dp))
            if (retryable) {
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(stringResource(R.string.retry))
                }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(stringResource(R.string.sign_out))
            }
        }
    }
}

@Composable
fun NoAuthorizedContextScreen(onLogout: () -> Unit) {
    ContextUnavailableScreen(
        message = R.string.no_authorized_mobile_context,
        retryable = false,
        onRetry = {},
        onLogout = onLogout
    )
}

private data class PortalDestination(
    val label: Int,
    val title: Int = label,
    val icon: ContextIcon
)

private val HomeDestination = PortalDestination(R.string.nav_home, icon = ContextIcon.Home)
private val ScheduleDestination = PortalDestination(R.string.nav_schedule, icon = ContextIcon.Calendar)
private val SchedulesDestination = PortalDestination(R.string.nav_schedules, icon = ContextIcon.Calendar)
private val SubjectsDestination = PortalDestination(R.string.nav_subjects, icon = ContextIcon.Subjects)
private val TasksDestination = PortalDestination(R.string.nav_tasks, icon = ContextIcon.Tasks)
private val GradesDestination = PortalDestination(R.string.nav_grades, icon = ContextIcon.Grades)
private val TeacherGradesDestination = PortalDestination(
    label = R.string.nav_teacher_grades_short,
    title = R.string.nav_grades,
    icon = ContextIcon.Grades
)
private val AttendanceDestination = PortalDestination(R.string.nav_attendance, icon = ContextIcon.Attendance)
private val MoreDestination = PortalDestination(R.string.nav_more, icon = ContextIcon.More)

@Composable
fun RolePortalScreen(
    user: SessionUser,
    context: MobileContext,
    institution: SchoolMembership,
    loginViewModel: LoginViewModel,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    studentDashboardViewModel: StudentDashboardViewModel? = null,
    connectivityRefreshRevision: Long = 0,
    validatedNetworkRevision: Long = 0,
    offlineVerificationRequired: Boolean = false,
    onRetryConnection: () -> Unit = {},
) {
    val primaryDestinations = remember(context.role) {
        when (context.role) {
            MobileRole.STUDENT -> listOf(HomeDestination, ScheduleDestination, SubjectsDestination, TasksDestination, MoreDestination)
            MobileRole.GUARDIAN -> listOf(HomeDestination, SchedulesDestination, GradesDestination, AttendanceDestination, MoreDestination)
            MobileRole.TEACHER -> listOf(HomeDestination, SubjectsDestination, TeacherGradesDestination, AttendanceDestination, MoreDestination)
        }
    }
    val moreDestinations = remember(context.role) {
        when (context.role) {
            MobileRole.STUDENT -> listOf(GradesDestination, destination(R.string.nav_report_cards, ContextIcon.Reports), AttendanceDestination,
                destination(R.string.nav_messages, ContextIcon.Messages), destination(R.string.nav_notifications, ContextIcon.Notifications),
                destination(R.string.nav_events, ContextIcon.Events), destination(R.string.nav_my_profile, ContextIcon.Profile),
                destination(R.string.nav_settings, ContextIcon.Settings))
            MobileRole.GUARDIAN -> listOf(destination(R.string.nav_student, ContextIcon.Student), SubjectsDestination, TasksDestination,
                destination(R.string.nav_report_cards, ContextIcon.Reports), destination(R.string.nav_messages, ContextIcon.Messages),
                destination(R.string.nav_events, ContextIcon.Events), destination(R.string.nav_news, ContextIcon.News),
                destination(R.string.nav_notifications, ContextIcon.Notifications), destination(R.string.nav_treasury, ContextIcon.Treasury),
                destination(R.string.nav_enrollments, ContextIcon.Enrollments), destination(R.string.nav_documents, ContextIcon.Documents),
                destination(R.string.nav_my_profile, ContextIcon.Profile), destination(R.string.nav_settings, ContextIcon.Settings))
            MobileRole.TEACHER -> listOf(ScheduleDestination, destination(R.string.nav_messages, ContextIcon.Messages),
                destination(R.string.nav_notifications, ContextIcon.Notifications), destination(R.string.nav_academic_reports, ContextIcon.Reports),
                destination(R.string.nav_events, ContextIcon.Events), destination(R.string.nav_settings, ContextIcon.Settings))
        }
    }
    var currentDestinationTitle by rememberSaveable(context.role) { mutableIntStateOf(HomeDestination.title) }
    var showingMore by rememberSaveable(context.role) { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showLogoutAllConfirmation by remember { mutableStateOf(false) }
    val loginState by loginViewModel.state.collectAsState()
    val roleName = stringResource(context.role.stringRes())
    val actionsAccessibilityLabel = stringResource(R.string.portal_actions_accessibility, institution.schoolName)
    val currentDestination = (primaryDestinations + moreDestinations).firstOrNull { it.title == currentDestinationTitle } ?: HomeDestination
    val selectedDestination = if (showingMore || primaryDestinations.none { it.title == currentDestination.title }) {
        MoreDestination
    } else currentDestination

    LaunchedEffect(user.id, context.schoolId, currentDestination.title, showingMore) {
        if (!showingMore && context.role == MobileRole.STUDENT && currentDestination.title == SubjectsDestination.title) {
            studentDashboardViewModel?.loadSubjects(context, sessionUserId = user.id)
        }
        if (!showingMore && context.role == MobileRole.STUDENT && currentDestination.title == ScheduleDestination.title) {
            studentDashboardViewModel?.loadSchedule(context, sessionUserId = user.id)
        }
        if (!showingMore && context.role == MobileRole.STUDENT && currentDestination.title == GradesDestination.title) {
            studentDashboardViewModel?.loadGrades(context, sessionUserId = user.id)
        }
        if (!showingMore && context.role == MobileRole.STUDENT && currentDestination.title == AttendanceDestination.title) {
            studentDashboardViewModel?.loadAttendance(context, sessionUserId = user.id)
        }
    }

    LaunchedEffect(user.id, connectivityRefreshRevision) {
        if (connectivityRefreshRevision == 0L || context.role != MobileRole.STUDENT) return@LaunchedEffect
        val onlineContextVerified = studentDashboardViewModel?.confirmOnlineContext(validatedNetworkRevision) == true
        if (!onlineContextVerified) return@LaunchedEffect
        if (showingMore) return@LaunchedEffect
        when (currentDestination.title) {
            HomeDestination.title -> studentDashboardViewModel?.refreshActiveDashboard(context, user.id)
            SubjectsDestination.title -> studentDashboardViewModel?.loadSubjects(context, sessionUserId = user.id)
            ScheduleDestination.title -> studentDashboardViewModel?.loadSchedule(context, sessionUserId = user.id)
            GradesDestination.title -> studentDashboardViewModel?.refreshActiveGrades(context, user.id)
            AttendanceDestination.title -> studentDashboardViewModel?.refreshActiveAttendance(context, user.id)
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
                            if (destination == MoreDestination) {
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
            } else if (
                !showingMore && context.role == MobileRole.STUDENT &&
                currentDestination.title == HomeDestination.title && studentDashboardViewModel != null
            ) {
                val dashboardState by studentDashboardViewModel.state.collectAsState()
                StudentDashboardScreen(
                    state = dashboardState,
                    institutionName = institution.schoolName,
                    onRetry = { studentDashboardViewModel.load(context, user.id) },
                    onRefresh = { studentDashboardViewModel.refresh(context, user.id) },
                    modifier = Modifier.weight(1f)
                )
            } else if (
                !showingMore && context.role == MobileRole.STUDENT &&
                currentDestination.title == SubjectsDestination.title && studentDashboardViewModel != null
            ) {
                val subjectsState by studentDashboardViewModel.subjectsState.collectAsState()
                val detailState by studentDashboardViewModel.subjectDetailState.collectAsState()
                val hideOffline = offlineVerificationRequired &&
                    (subjectsState as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline == true
                StudentSubjectsScreen(
                    subjectsState = if (hideOffline) StudentSubjectsUiState.NetworkUnavailable else subjectsState,
                    detailState = if (hideOffline) StudentSubjectDetailUiState.Idle else detailState,
                    onOpenSubject = { assignmentId -> studentDashboardViewModel.loadSubjectDetail(context, assignmentId, user.id) },
                    onBack = { studentDashboardViewModel.clearSubjectDetail() },
                    onRetrySubjects = {
                        if (offlineVerificationRequired || subjectsState == StudentSubjectsUiState.NetworkUnavailable) {
                            onRetryConnection()
                        } else studentDashboardViewModel.loadSubjects(context, user.id)
                    },
                    onRetry = { assignmentId -> studentDashboardViewModel.loadSubjectDetail(context, assignmentId, user.id) },
                    modifier = Modifier.weight(1f),
                    onRefresh = {
                        if (offlineVerificationRequired || subjectsState == StudentSubjectsUiState.NetworkUnavailable) {
                            onRetryConnection()
                        } else studentDashboardViewModel.loadSubjects(context, user.id)
                    },
                )
            } else if (
                !showingMore && context.role == MobileRole.STUDENT &&
                currentDestination.title == ScheduleDestination.title && studentDashboardViewModel != null
            ) {
                val scheduleState by studentDashboardViewModel.scheduleState.collectAsState()
                val hideOffline = offlineVerificationRequired &&
                    (scheduleState as? StudentScheduleUiState.Success)?.snapshotStatus?.offline == true
                StudentScheduleScreen(
                    state = if (hideOffline) StudentScheduleUiState.NetworkUnavailable else scheduleState,
                    onRetry = {
                        if (offlineVerificationRequired || scheduleState == StudentScheduleUiState.NetworkUnavailable) {
                            onRetryConnection()
                        } else studentDashboardViewModel.loadSchedule(context, user.id)
                    },
                    onClear = studentDashboardViewModel::clearSchedule,
                    modifier = Modifier.weight(1f),
                    onRefresh = {
                        if (offlineVerificationRequired || scheduleState == StudentScheduleUiState.NetworkUnavailable) {
                            onRetryConnection()
                        } else studentDashboardViewModel.loadSchedule(context, user.id)
                    },
                )
            } else if (
                !showingMore && context.role == MobileRole.STUDENT &&
                currentDestination.title == GradesDestination.title && studentDashboardViewModel != null
            ) {
                val gradesState by studentDashboardViewModel.gradesState.collectAsState()
                StudentGradesScreen(
                    state = gradesState,
                    selectionScopeKey = "${user.id}:${context.schoolId}:${context.role.name}",
                    onPeriodSelected = { periodId -> studentDashboardViewModel.loadGrades(context, periodId, user.id) },
                    onRetry = { periodId -> studentDashboardViewModel.loadGrades(context, periodId, user.id) },
                    modifier = Modifier.weight(1f),
                    onRefresh = { periodId -> studentDashboardViewModel.loadGrades(context, periodId, user.id) },
                )
            } else if (
                !showingMore && context.role == MobileRole.STUDENT &&
                currentDestination.title == AttendanceDestination.title && studentDashboardViewModel != null
            ) {
                val attendanceState by studentDashboardViewModel.attendanceState.collectAsState()
                StudentAttendanceScreen(
                    state = attendanceState,
                    selectionScopeKey = "${user.id}:${context.schoolId}:${context.role.name}",
                    onPeriodSelected = { periodId -> studentDashboardViewModel.loadAttendance(context, periodId, user.id) },
                    onRetry = { periodId -> studentDashboardViewModel.loadAttendance(context, periodId, user.id) },
                    modifier = Modifier.weight(1f),
                    onRefresh = { periodId -> studentDashboardViewModel.loadAttendance(context, periodId, user.id) },
                )
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ContextGlyph(currentDestination.icon, Modifier.size(36.dp), MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(currentDestination.title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.portal_placeholder_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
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

private fun destination(label: Int, icon: ContextIcon) = PortalDestination(label = label, icon = icon)

private fun MobileRole.stringRes(): Int = when (this) {
    MobileRole.STUDENT -> R.string.profile_student
    MobileRole.GUARDIAN -> R.string.profile_guardian
    MobileRole.TEACHER -> R.string.profile_teacher
}

private fun MobileRole.icon(): ContextIcon = when (this) {
    MobileRole.STUDENT -> ContextIcon.Student
    MobileRole.GUARDIAN -> ContextIcon.Guardian
    MobileRole.TEACHER -> ContextIcon.Teacher
}

@Composable
private fun IconBadge(icon: ContextIcon) {
    Surface(
        modifier = Modifier.size(48.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
        contentColor = MaterialTheme.colorScheme.secondary
    ) {
        Box(contentAlignment = Alignment.Center) {
            ContextGlyph(icon, Modifier.size(26.dp), MaterialTheme.colorScheme.secondary)
        }
    }
}

private enum class ContextIcon {
    Institution, Student, Guardian, Teacher, Home, Calendar, Subjects, Tasks, Grades, Attendance, More,
    Reports, Messages, Notifications, Events, Profile, Settings, News, Treasury, Enrollments, Documents,
    SignOut, SignOutAll, Chevron, AccessDenied
}

@Composable
private fun ContextGlyph(
    icon: ContextIcon,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Icon(imageVector = icon.imageVector(), contentDescription = null, modifier = modifier, tint = tint)
}

private fun ContextIcon.imageVector(): ImageVector = when (this) {
    ContextIcon.Institution -> Icons.Outlined.Business
    ContextIcon.Student -> Icons.Outlined.School
    ContextIcon.Guardian -> Icons.Outlined.People
    ContextIcon.Teacher -> Icons.Outlined.AccountCircle
    ContextIcon.Home -> Icons.Outlined.Home
    ContextIcon.Calendar -> Icons.Outlined.CalendarMonth
    ContextIcon.Subjects -> Icons.AutoMirrored.Outlined.MenuBook
    ContextIcon.Tasks -> Icons.AutoMirrored.Outlined.Assignment
    ContextIcon.Grades -> Icons.Outlined.BarChart
    ContextIcon.Attendance -> Icons.Outlined.CheckCircle
    ContextIcon.More -> Icons.Outlined.MoreHoriz
    ContextIcon.Reports -> Icons.Outlined.Assessment
    ContextIcon.Messages -> Icons.Outlined.ChatBubbleOutline
    ContextIcon.Notifications -> Icons.Outlined.NotificationsNone
    ContextIcon.Events -> Icons.Outlined.Event
    ContextIcon.Profile -> Icons.Outlined.AccountCircle
    ContextIcon.Settings -> Icons.Outlined.Settings
    ContextIcon.News -> Icons.Outlined.Newspaper
    ContextIcon.Treasury -> Icons.Outlined.AccountBalanceWallet
    ContextIcon.Enrollments -> Icons.Outlined.HowToReg
    ContextIcon.Documents -> Icons.Outlined.Description
    ContextIcon.SignOut, ContextIcon.SignOutAll -> Icons.AutoMirrored.Outlined.Logout
    ContextIcon.Chevron -> Icons.Outlined.ChevronRight
    ContextIcon.AccessDenied -> Icons.Outlined.PersonOff
}
