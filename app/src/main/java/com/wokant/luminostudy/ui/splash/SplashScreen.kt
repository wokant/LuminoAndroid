package com.wokant.luminostudy.ui.splash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.designsystem.brand.LuminoLogo
import com.wokant.luminostudy.ui.i18n.LanguageSelector

@Composable
fun SplashScreen() {
    val loadingDescription = "${stringResource(R.string.loading)} ${stringResource(R.string.app_name)}"
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LuminoLogo(Modifier.size(width = 168.dp, height = 132.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp).semantics {
                    contentDescription = loadingDescription
                },
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.dp
            )
            androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
            LanguageSelector()
        }
    }
}
