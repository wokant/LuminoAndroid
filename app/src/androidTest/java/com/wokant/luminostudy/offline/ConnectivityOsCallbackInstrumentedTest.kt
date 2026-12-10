package com.wokant.luminostudy.offline

import android.app.UiAutomation
import android.content.Context
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.BuildConfig
import com.wokant.luminostudy.MainActivity
import com.wokant.luminostudy.R
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore

/** Exercises the production Application callback after a manually established synthetic session. */
@RunWith(AndroidJUnit4::class)
class ConnectivityOsCallbackInstrumentedTest {
    private var refreshKeyExistedBefore = false
    private var diagnosticPhase = "test_setup"

    @get:Rule
    val diagnosticWatcher: TestWatcher = object : TestWatcher() {
        override fun starting(description: Description) {
            diagnosticPhase = "test_entered"
        }

        override fun failed(error: Throwable, description: Description) {
            fun safeFrames(throwable: Throwable): org.json.JSONArray = org.json.JSONArray().apply {
                throwable.stackTrace.asSequence()
                    .filter { it.className.startsWith("com.wokant.luminostudy.") }
                    .take(5)
                    .forEach { frame ->
                        put(JSONObject()
                            .put("class", frame.className.take(160))
                            .put("method", frame.methodName.take(100))
                            .put("line", frame.lineNumber.takeIf { line -> line > 0 } ?: JSONObject.NULL))
                    }
            }
            val causes = org.json.JSONArray()
            val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
            var cause: Throwable? = error
            repeat(5) {
                val current = cause ?: return@repeat
                if (!seen.add(current)) return@repeat
                val simpleName = current.javaClass.simpleName.take(80)
                    .takeIf { it.matches(Regex("^[A-Za-z_$][A-Za-z0-9_$]*(Exception|Error)$")) }
                    ?: "Exception"
                causes.put(JSONObject()
                    .put("exceptionClass", simpleName)
                    .put("frames", safeFrames(current)))
                cause = current.cause
            }
            val exceptionClass = causes.optJSONObject(0)?.optString("exceptionClass") ?: "Exception"
            val frame = causes.optJSONObject(0)?.optJSONArray("frames")?.optJSONObject(0)
                ?: JSONObject.NULL
            val marker = JSONObject()
                .put("phase", diagnosticPhase)
                .put("exceptionClass", exceptionClass)
                .put("frame", frame)
                .put("causes", causes)
            InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                putString("ls_sp02_05_failure", marker.toString())
            })
        }
    }

    @Before
    fun captureRefreshKeyBaseline() {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        refreshKeyExistedBefore = store.containsAlias("lumino.mobile.refresh.v1")
        val offlineAliases = store.aliases().asSequence().count { it.startsWith("lumino.offline.") }
        assertEquals("Precondition requires no pre-existing offline key aliases", 0, offlineAliases)
    }

    @After
    fun removeOnlyRefreshKeyCreatedByThisRun() {
        if (!refreshKeyExistedBefore) {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias("lumino.mobile.refresh.v1")) store.deleteEntry("lumino.mobile.refresh.v1")
        }
    }

    @Test
    fun validatedSystemNetworkRestorationRefreshesVisibleSubjectsAndSchedule() {
        diagnosticPhase = "os_run_id_validated"
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val arguments = InstrumentationRegistry.getArguments()
        val runId = arguments.getString("runId").orEmpty()
        require(runId.matches(Regex("^[0-9a-f]{32}$")))
        val bridgeToken = arguments.getString("bridgeToken").orEmpty()
        require(bridgeToken.matches(Regex("^[0-9a-f]{64}$")))
        val deviceHost = arguments.getString("deviceHost")?.takeIf {
            it == "10.0.2.2" || it == "127.0.0.1"
        } ?: error("OS callback scenario requires an allowlisted device bridge host")
        val expectedDeviceHost = if (BuildConfig.APPLICATION_ID == "com.wokant.luminostudy.dev.sp02physical.ls0505") {
            "127.0.0.1"
        } else {
            "10.0.2.2"
        }
        require(BuildConfig.APPLICATION_ID == "com.wokant.luminostudy.dev.sp02physical.ls0505") {
            "Offline process-relaunch validation is limited to the isolated LS-SP02-05 package"
        }
        require(deviceHost == expectedDeviceHost) { "Device bridge host does not match the isolated application variant" }
        val bridgePort = arguments.getString("bridgePort")?.toIntOrNull() ?: -1
        require(bridgePort in 1..65535)
        val apiPort = arguments.getString("apiPort")?.toIntOrNull() ?: -1
        require(apiPort in 1024..65535 && apiPort != 3215)
        diagnosticPhase = "os_ports_validated"
        diagnosticPhase = "os_api_url_validated"
        assertTrue(
            "OS callback scenario requires a run-owned dev API endpoint",
            BuildConfig.API_BASE_URL == "http://$deviceHost:$apiPort/api/v1/",
        )

        diagnosticPhase = "os_context_loaded"
        validateSyntheticContext(bridgePort, deviceHost)
        val manager = instrumentation.targetContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        diagnosticPhase = "os_network_validated"
        assertTrue("Precondition requires a validated emulator network", isValidated(manager))
        val wasAirplaneEnabled = readAirplaneMode(instrumentation.uiAutomation)
        check(!wasAirplaneEnabled) { "Emulator was already offline before the callback scenario" }

        try {
            val automation = instrumentation.uiAutomation
            val launchCommand = osCallbackMainActivityLaunchCommand()
            check(launchCommand == "am start --user current -W -n ${BuildConfig.APPLICATION_ID}/com.wokant.luminostudy.MainActivity") {
                "MainActivity launch command did not target the current synthetic user and expected component"
            }
            val launchOutput = automation.executeShellCommand(launchCommand)
                .use { descriptor ->
                    ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use(BufferedReader::readText)
                }
            check(launchOutput.lineSequence().any { it.trim() == "Status: ok" }) {
                "MainActivity launch command did not report success"
            }
            // The Owner completes the real login, institution, role, and Subjects navigation
            // in the normal UI. Do not resolve AuthRepository from the androidTest Hilt graph.
            diagnosticPhase = "await_owner_authenticated_subjects"
            val subjectsLabel = instrumentation.targetContext.getString(R.string.nav_subjects)
            val scheduleLabel = instrumentation.targetContext.getString(R.string.nav_schedule)
            waitForText(automation, "Synthetic Mobile Mathematics", timeoutMillis = 180_000)
            check(findText(automation.rootInActiveWindow, subjectsLabel) != null) {
                "Owner must leave the synthetic student app on the Subjects screen"
            }
            diagnosticPhase = "owner_authenticated_subjects_ready"
            postPhase(bridgePort, deviceHost, "online_subjects_loaded")
            check(clickText(automation, scheduleLabel)) { "Schedule navigation was not accessible" }
            waitForText(automation, "Synthetic Mobile Room 9A")
            postPhase(bridgePort, deviceHost, "online_schedule_loaded")
            diagnosticPhase = "os_schedule_loaded"

            diagnosticPhase = "os_network_lost"
            postPhase(bridgePort, deviceHost, "network_loss_requested")
            executeShell(automation, "cmd connectivity airplane-mode enable")
            waitForValidated(manager, expected = false)
            postPhase(bridgePort, deviceHost, "network_lost")
            check(clickText(automation, subjectsLabel)) { "Subjects navigation was not accessible while offline" }
            waitForText(automation, "Synthetic Mobile Mathematics")
            postPhase(bridgePort, deviceHost, "offline_subjects_visible")
            check(clickText(automation, scheduleLabel)) { "Schedule navigation was not accessible while offline" }
            waitForText(automation, "Synthetic Mobile Room 9A")
            postPhase(bridgePort, deviceHost, "offline_schedule_visible")
            check(clickText(automation, subjectsLabel)) { "Subjects navigation was not accessible before reconnection" }
            waitForText(automation, "Synthetic Mobile Mathematics")
            postPhase(bridgePort, deviceHost, "offline_subjects_visible_before_reconnect")

            postPhase(bridgePort, deviceHost, "offline_process_stop_requested")
            executeShell(automation, "am force-stop --user current ${BuildConfig.APPLICATION_ID}")
            val processDeadline = SystemClock.uptimeMillis() + 10_000
            var appProcess = executeShell(automation, "pidof ${BuildConfig.APPLICATION_ID}")
            while (appProcess.isNotBlank() && SystemClock.uptimeMillis() < processDeadline) {
                SystemClock.sleep(100)
                appProcess = executeShell(automation, "pidof ${BuildConfig.APPLICATION_ID}")
            }
            check(appProcess.isBlank()) { "Isolated app process remained active after force-stop" }
            postPhase(bridgePort, deviceHost, "offline_process_stopped")
            val relaunchOutput = executeShell(automation, osCallbackMainActivityLaunchCommand())
            check(relaunchOutput.lineSequence().any { it.trim() == "Status: ok" }) {
                "Isolated MainActivity did not relaunch while API transport was offline"
            }
            postPhase(bridgePort, deviceHost, "offline_main_activity_relaunched")
            check(clickText(automation, subjectsLabel)) { "Subjects were not available after offline process relaunch" }
            waitForText(automation, "Synthetic Mobile Mathematics")
            postPhase(bridgePort, deviceHost, "offline_subjects_visible_after_relaunch")
            check(clickText(automation, scheduleLabel)) { "Schedule was not available after offline process relaunch" }
            waitForText(automation, "Synthetic Mobile Room 9A")
            postPhase(bridgePort, deviceHost, "offline_schedule_visible_after_relaunch")

            diagnosticPhase = "os_network_restored"
            postPhase(bridgePort, deviceHost, "network_restore_requested")
            executeShell(automation, "cmd connectivity airplane-mode disable")
            waitForValidated(manager, expected = true)
            postPhase(bridgePort, deviceHost, "system_network_validated")
            waitForText(automation, "Synthetic Mobile Mathematics Updated")
            postPhase(bridgePort, deviceHost, "subjects_recovered_in_ui")

            check(clickText(automation, scheduleLabel)) { "Schedule navigation was not accessible after reconnection" }
            waitForText(automation, "Synthetic Mobile Room 9B")
            postPhase(bridgePort, deviceHost, "online_schedule_updated_loaded")

            diagnosticPhase = "os_schedule_network_lost"
            postPhase(bridgePort, deviceHost, "network_loss_requested")
            executeShell(automation, "cmd connectivity airplane-mode enable")
            waitForValidated(manager, expected = false)
            postPhase(bridgePort, deviceHost, "network_lost")
            check(clickText(automation, subjectsLabel)) { "Subjects navigation was not accessible during the second offline period" }
            waitForText(automation, "Synthetic Mobile Mathematics Updated")
            postPhase(bridgePort, deviceHost, "offline_subjects_visible_after_second_loss")
            check(clickText(automation, scheduleLabel)) { "Schedule navigation was not accessible during the second offline period" }
            waitForText(automation, "Synthetic Mobile Room 9B")
            postPhase(bridgePort, deviceHost, "offline_schedule_visible_after_second_loss")

            diagnosticPhase = "os_schedule_network_restored"
            postPhase(bridgePort, deviceHost, "network_restore_requested")
            executeShell(automation, "cmd connectivity airplane-mode disable")
            waitForValidated(manager, expected = true)
            postPhase(bridgePort, deviceHost, "system_network_validated")

            // The run-owned bridge changes the fixture only while offline. Seeing 9C without
            // a UI refresh action proves the app reacted to the real OS callback.
            waitForText(automation, "Synthetic Mobile Room 9C")
            diagnosticPhase = "os_schedule_refreshed"
            postPhase(bridgePort, deviceHost, "schedule_recovered_in_ui")

            diagnosticPhase = "os_logout_in_progress"
            logoutFromPortal(automation, instrumentation.targetContext)
        } finally {
            if (readAirplaneMode(instrumentation.uiAutomation) != wasAirplaneEnabled) {
                executeShell(instrumentation.uiAutomation, "cmd connectivity airplane-mode disable")
            }
        }
    }

    private fun validateSyntheticContext(port: Int, host: String) {
        val credentials = readSyntheticContext(port, host)
        try {
            require(credentials.email.contains('@') && credentials.password.length >= 12) {
                "Synthetic login fixture does not satisfy the client input rules"
            }
        } finally {
            credentials.clear()
        }
    }

    private fun readSyntheticContext(port: Int, host: String): SyntheticLogin {
        val socket = Socket()
        socket.connect(InetSocketAddress(host, port), 3_000)
        socket.soTimeout = 3_000
        socket.getOutputStream().write(
            "GET /context HTTP/1.1\r\nHost: $host:$port\r\nX-Lumino-Test-Token: ${InstrumentationRegistry.getArguments().getString("bridgeToken").orEmpty()}\r\nConnection: close\r\n\r\n".toByteArray(),
        )
        val response = socket.getInputStream().bufferedReader().use(BufferedReader::readText)
        socket.close()
        val body = response.substringAfter("\r\n\r\n", "")
        val payload = JSONObject(body)
        return SyntheticLogin(payload.getString("email"), payload.getString("password"))
    }

    private fun postPhase(port: Int, host: String, phase: String) {
        val socket = Socket()
        socket.connect(InetSocketAddress(host, port), 3_000)
        socket.soTimeout = 3_000
        val body = JSONObject().put("phase", phase).toString()
        socket.getOutputStream().write(
            ("POST /os-connectivity-phase HTTP/1.1\r\nHost: $host:$port\r\nX-Lumino-Test-Token: ${InstrumentationRegistry.getArguments().getString("bridgeToken").orEmpty()}\r\nContent-Type: application/json\r\n" +
                "Content-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body").toByteArray(),
        )
        val response = socket.getInputStream().bufferedReader().use(BufferedReader::readText)
        socket.close()
        assertTrue("Run phase marker was not accepted", response.startsWith("HTTP/1.1 204"))
    }

    private fun clickText(automation: UiAutomation, value: String): Boolean {
        val deadline = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < deadline) {
            findText(automation.rootInActiveWindow, value)?.let { node ->
                if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                var parent = node.parent
                repeat(3) {
                    if (parent?.isClickable == true && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                    parent = parent?.parent
                }
            }
            SystemClock.sleep(100)
        }
        return false
    }

    private fun waitForText(automation: UiAutomation, value: String, timeoutMillis: Long = 20_000) {
        val deadline = SystemClock.uptimeMillis() + timeoutMillis
        while (SystemClock.uptimeMillis() < deadline) {
            if (findText(automation.rootInActiveWindow, value) != null) return
            SystemClock.sleep(100)
        }
        error("Expected synthetic UI state was not visible")
    }


    private fun findText(node: AccessibilityNodeInfo?, value: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isVisibleToUser && (node.text?.toString() == value || node.contentDescription?.toString() == value)) return node
        for (index in 0 until node.childCount) findText(node.getChild(index), value)?.let { return it }
        return null
    }

    private fun isValidated(manager: android.net.ConnectivityManager): Boolean {
        val network = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(network)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    private fun waitForValidated(manager: android.net.ConnectivityManager, expected: Boolean) {
        val deadline = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (isValidated(manager) == expected) return
            SystemClock.sleep(200)
        }
        error("Emulator system network did not reach the expected validation state")
    }

    private fun executeShell(automation: UiAutomation, command: String): String {
        val descriptor = automation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
            val result = input.readBytes().toString(Charsets.UTF_8)
            check(!result.contains("Exception", ignoreCase = true) && !result.contains("Error", ignoreCase = true)) {
                "Emulator connectivity control command failed"
            }
            result
        }
    }

    private fun readAirplaneMode(automation: UiAutomation): Boolean {
        val descriptor = automation.executeShellCommand("settings get global airplane_mode_on")
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
            input.readBytes().toString(Charsets.UTF_8).trim() == "1"
        }
    }

    private fun logoutFromPortal(automation: UiAutomation, context: Context) {
        val institutionLabel = context.getString(R.string.portal_actions_accessibility, "Synthetic Schedule School")
        check(clickText(automation, institutionLabel)) { "Portal context actions were not accessible for cleanup" }
        check(clickText(automation, context.getString(R.string.sign_out))) { "Synthetic test session logout was not accessible" }
        waitForText(automation, context.getString(R.string.email))
    }

    private data class SyntheticLogin(var email: String, var password: String) {
        fun clear() {
            email = ""
            password = ""
        }
    }
}

internal fun osCallbackMainActivityLaunchCommand(): String =
    "am start --user current -W -n ${BuildConfig.APPLICATION_ID}/${MainActivity::class.java.name}"
