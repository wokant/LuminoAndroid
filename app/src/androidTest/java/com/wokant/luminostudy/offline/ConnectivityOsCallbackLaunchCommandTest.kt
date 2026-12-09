package com.wokant.luminostudy.offline

import com.wokant.luminostudy.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectivityOsCallbackLaunchCommandTest {
    @Test
    fun launchTargetsTheDevMainActivityInTheForegroundSyntheticUser() {
        val command = osCallbackMainActivityLaunchCommand()

        assertEquals(
            "am start --user current -W -n ${BuildConfig.APPLICATION_ID}/com.wokant.luminostudy.MainActivity",
            command,
        )
        assertTrue(command.contains("--user current"))
        assertTrue(command.endsWith("/com.wokant.luminostudy.MainActivity"))
    }
}
