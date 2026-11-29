package com.wokant.luminostudy.designsystem.brand

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.wokant.luminostudy.R
import com.wokant.luminostudy.ui.theme.LocalLuminoDarkTheme

@Composable
fun LuminoLogo(modifier: Modifier = Modifier, contentDescription: String = stringResource(R.string.brand_description)) {
    val drawable = if (LocalLuminoDarkTheme.current) R.drawable.lumino_logo_dark else R.drawable.lumino_logo
    Image(
        painter = painterResource(drawable),
        contentDescription = contentDescription,
        modifier = modifier
    )
}
