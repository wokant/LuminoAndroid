package com.wokant.luminostudy.app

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
import com.wokant.luminostudy.auth.presentation.ConnectionRequiredScreen
import com.wokant.luminostudy.auth.presentation.ContextUnavailableScreen
import com.wokant.luminostudy.auth.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.auth.presentation.LoginScreen
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.MobileContextLoadingScreen
import com.wokant.luminostudy.auth.presentation.MobileContextUiState
import com.wokant.luminostudy.auth.presentation.MobileContextViewModel
import com.wokant.luminostudy.auth.presentation.NoAuthorizedContextScreen
import com.wokant.luminostudy.auth.presentation.RolePortalScreen
import com.wokant.luminostudy.auth.presentation.RoleSelectionScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.ui.splash.SplashScreen
import kotlinx.coroutines.delay

@Composable
fun LuminoStudyApp(
    loginViewModel: LoginViewModel,
    contextViewModel: MobileContextViewModel,
    studentDashboardViewModel: StudentDashboardViewModel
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
        if (portal == null) {
            studentDashboardViewModel.clear()
        } else {
            studentDashboardViewModel.confirmOnlineContext(portal.validatedNetworkRevision)
            studentDashboardViewModel.load(portal.context, portal.user.id)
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
                } else RolePortalScreen(
                    user = portal.user,
                    context = portal.context,
                    institution = institution,
                    loginViewModel = loginViewModel,
                    onChangeInstitution = contextViewModel::changeInstitution,
                    onChangeRole = contextViewModel::changeRole,
                    studentDashboardViewModel = studentDashboardViewModel,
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
