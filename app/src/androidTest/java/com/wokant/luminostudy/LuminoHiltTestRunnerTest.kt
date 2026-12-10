package com.wokant.luminostudy

import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Test

class LuminoHiltTestRunnerTest {
    @Test
    fun documentedProductionApplicationModeSelectsManifestApplication() {
        val manifestApplication = "com.wokant.luminostudy.app.LuminoStudyApplication"

        assertEquals(
            manifestApplication,
            LuminoHiltTestRunner.selectedApplicationName("production-application", manifestApplication),
        )
        assertEquals(
            manifestApplication,
            LuminoHiltTestRunner.selectedApplicationName("production", manifestApplication),
        )
        assertEquals(
            HiltTestApplication::class.java.name,
            LuminoHiltTestRunner.selectedApplicationName(null, manifestApplication),
        )
    }
}
