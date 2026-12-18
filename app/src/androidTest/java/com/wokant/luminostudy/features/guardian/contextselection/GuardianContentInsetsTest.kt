package com.wokant.luminostudy.features.guardian.contextselection

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContentInsets
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GuardianContentInsetsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun contentRespectsTopSystemInset() {
        compose.setContent {
            GuardianContentInsets(insets = WindowInsets(top = 24.dp)) {
                Text("Guardian", Modifier.testTag("guardian-content"))
            }
        }
        val bounds = compose.onNodeWithTag("guardian-content").getUnclippedBoundsInRoot()
        assertTrue(bounds.top >= 24.dp)
    }
}
