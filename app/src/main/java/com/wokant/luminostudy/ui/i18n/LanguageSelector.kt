package com.wokant.luminostudy.ui.i18n

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.wokant.luminostudy.R
import com.wokant.luminostudy.app.AppLocale

@Composable
fun LanguageSelector(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val currentLanguage = LocalConfiguration.current.locales[0]?.language ?: AppLocale.SPANISH
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.language_label), style = MaterialTheme.typography.labelLarge)
        TextButton(
            onClick = { selectLanguage(context, activity, AppLocale.SPANISH) },
            enabled = currentLanguage != AppLocale.SPANISH,
            modifier = Modifier.semantics { selected = currentLanguage == AppLocale.SPANISH }
        ) { Text(stringResource(R.string.language_spanish)) }
        TextButton(
            onClick = { selectLanguage(context, activity, AppLocale.ENGLISH) },
            enabled = currentLanguage != AppLocale.ENGLISH,
            modifier = Modifier.semantics { selected = currentLanguage == AppLocale.ENGLISH }
        ) { Text(stringResource(R.string.language_english)) }
    }
}

private fun selectLanguage(context: Context, activity: Activity?, language: String) {
    AppLocale.select(context, language)
    activity?.recreate()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
