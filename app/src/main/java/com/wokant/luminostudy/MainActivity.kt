package com.wokant.luminostudy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wokant.luminostudy.app.LuminoStudyApp
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LuminoStudyTheme {
                LuminoStudyApp()
            }
        }
    }
}
