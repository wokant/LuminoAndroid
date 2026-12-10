package com.wokant.luminostudy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.wokant.luminostudy.app.LuminoStudyApp
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.MobileContextViewModel
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val loginViewModel: LoginViewModel by viewModels()
    private val contextViewModel: MobileContextViewModel by viewModels()
    private val studentDashboardViewModel: StudentDashboardViewModel by viewModels()

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.wokant.luminostudy.app.AppLocale.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        studentDashboardViewModel.recheckOfflineSnapshotAccess()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LuminoStudyTheme {
                LuminoStudyApp(loginViewModel, contextViewModel, studentDashboardViewModel)
            }
        }
    }
}
