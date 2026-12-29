package com.limelight.stream.launch.android

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.limelight.MoonlightApplication
import com.limelight.R
import com.limelight.binding.PlatformBinding
import com.limelight.computers.model.HostConnectionState
import com.limelight.computers.model.HostEndpoint
import com.limelight.computers.model.HostId
import com.limelight.computers.model.HostIdentity
import com.limelight.computers.model.HostRecord
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.computers.model.PersistedHost
import com.limelight.nvstream.http.NvApp
import com.limelight.settings.android.InterfaceStyle
import com.limelight.settings.android.InterfaceStyleStore
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.utils.ActivityDialogs
import com.limelight.utils.Dialog
import com.limelight.utils.SpinnerDialog
import java.net.InetAddress
import java.net.ServerSocket
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class StreamPreparationRecoveryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun onlyAnAddressChangeIsAcceptedDuringRecovery() {
        val cert = PlatformBinding.getCryptoProvider(rule.activity).clientCertificate
        val app = NvApp("Desktop", 7, false)
        val target = RecoveryTarget("office", "local", cert.encoded, app)
        fun host(key: String = "office", running: Int = 7, paired: Boolean = true): HostRuntimeSnapshot {
            val id = HostId.of(key)
            val route = HostEndpoint(HostEndpoint.Kind.REMOTE, "remote.example.com", 17989)
            return HostRuntimeSnapshot(
                PersistedHost(HostRecord(HostIdentity(id, "Office", null), listOf(route), null), cert),
                HostConnectionState(id, HostConnectionState.Reachability.ONLINE,
                    if (paired) HostConnectionState.PairingStatus.PAIRED else HostConnectionState.PairingStatus.NOT_PAIRED,
                    route, 17984, running), null, false,
            )
        }
        val request = checkNotNull(target.request(host(), "local"))
        assertEquals("remote.example.com", request.hostAddress)
        assertEquals(17984, request.httpsPort)
        assertEquals(17989, request.hostPort)
        assertEquals(7, request.appId)
        assertNull(target.request(host("different"), "local"))
        assertNull(target.request(host(), "other"))
        assertNull(target.request(host(running = 8), "local"))
        assertNull(target.request(host(running = 0), "local"))
        assertNull(target.request(host(paired = false), "local"))
        assertNull(RecoveryTarget("office", "local", byteArrayOf(1), app).request(host(), "local"))
    }

    @Test fun miuixLaunchShowsOnePhaseAndCanBeCancelled() {
        val store = InterfaceStyleStore(rule.activity)
        val original = store.current
        var cancellations = 0
        rule.runOnUiThread { store.update(InterfaceStyle()) }
        val dialog = SpinnerDialog.displayDialog(rule.activity, "Connecting", "Preparing", true)
        try {
            dialog.setCancelAction { cancellations++ }
            rule.onNodeWithText("Preparing").assertIsDisplayed()
            dialog.setMessage("Negotiating")
            rule.onNodeWithText("Preparing").assertDoesNotExist()
            rule.onNodeWithText("Negotiating").assertIsDisplayed()
            val bar = rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
                .assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(bar.bottom - bar.top <= 5.dp && bar.right - bar.left > 80.dp)
            rule.onNodeWithText(rule.activity.getString(android.R.string.cancel)).performClick()
            rule.runOnIdle { assertEquals(1, cancellations) }
        } finally {
            dialog.dismiss()
            rule.runOnUiThread { store.update(original) }
        }
    }

    @Test fun pausedRecoveryStopsProgressAndOffersRetryAndExit() {
        val store = InterfaceStyleStore(rule.activity)
        val original = store.current
        val state = mutableStateOf(RecoveryScreen("Waiting"))
        var retries = 0
        var exits = 0
        try {
            rule.runOnUiThread { store.update(InterfaceStyle()) }
            rule.setContent {
                MoonlightThemeFromSettings {
                    RecoveryPanel("Office", state.value, { retries++ }, { exits++ })
                }
            }
            val progress = rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            progress.assertIsDisplayed()
            rule.runOnIdle { state.value = RecoveryScreen("Offline", paused = true, canRetry = true) }
            progress.assertDoesNotExist()
            rule.onNodeWithText(rule.activity.getString(R.string.recovery_retry_now)).performClick()
            rule.onNodeWithText(rule.activity.getString(R.string.recovery_exit)).performClick()
            rule.runOnIdle {
                assertEquals(1, retries)
                assertEquals(1, exits)
            }
        } finally {
            rule.runOnUiThread { store.update(original) }
        }
    }

    @Test fun dismissTwiceNeverShowsTheDialogAgain() {
        rule.runOnUiThread {
            val spinner = SpinnerDialog.displayDialog(rule.activity, "Waiting", "Probe", true)
            spinner.dismiss()
            spinner.dismiss()
        }
        rule.onNodeWithText("Waiting").assertDoesNotExist()
    }

    @Test fun recoveryStartsWithThePlayersOrientationBeforeWindowCreation() {
        val owner = rule.activity
        fun orientation(adaptive: Boolean, orientation: Int): Int {
            val entry = StreamRecoveryActivity.entryFor(adaptive, orientation)
            val info = owner.packageManager.getActivityInfo(
                ComponentName(owner, entry), PackageManager.ComponentInfoFlags.of(0))
            assertFalse(info.exported)
            return info.screenOrientation
        }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            orientation(false, Configuration.ORIENTATION_LANDSCAPE))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            orientation(false, Configuration.ORIENTATION_PORTRAIT))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            orientation(true, Configuration.ORIENTATION_LANDSCAPE))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            orientation(true, Configuration.ORIENTATION_PORTRAIT))
    }

    @Test fun staleOwnerCannotDismissAnotherPlayersWindowOrRunItsAction() {
        val owner = rule.activity
        var completions = 0
        Dialog.displayDialog(owner, "Previous failure", "Connection stopped") { completions++ }
        rule.onNodeWithText("Previous failure").assertIsDisplayed()
        rule.activityRule.scenario.recreate()
        val current = rule.activity
        assertNotSame(owner, current)
        rule.runOnUiThread {
            assertNull(ActivityDialogs.existing(owner))
            Dialog.displayDialog(current, "Current session", "Connection failed") { completions++ }
            Dialog.closeDialogs(owner)
            assertEquals(1, ActivityDialogs.existing(current)?.messages?.size)
        }
        rule.onNodeWithText("Current session").assertIsDisplayed()
        rule.onNodeWithText(current.getString(android.R.string.ok)).performClick()
        rule.runOnIdle { assertEquals(1, completions) }
    }

    @Test fun programmaticDismissalIsIdempotentAndDoesNotTriggerCancellation() {
        val owner = rule.activity
        var callbacks = 0
        rule.runOnUiThread {
            Dialog.displayDialog(owner, "Failure", "Message") { callbacks++ }
            val progress = SpinnerDialog.displayDialog(owner, "Launch", "Waiting", true)
            progress.setCancelAction { callbacks++ }
            repeat(2) {
                Dialog.closeDialogs(owner)
                SpinnerDialog.closeDialogs(owner)
            }
        }
        rule.runOnIdle {
            assertEquals(0, callbacks)
            assertTrue(ActivityDialogs.existing(owner)!!.messages.isEmpty())
            assertTrue(ActivityDialogs.existing(owner)!!.progress.isEmpty())
        }
    }

    @Test fun cancelAndImmediatelyRelaunchOnSilentHost() = exerciseSilentHost(false)

    @Test fun timeoutAndImmediatelyRelaunchOnSilentHost() = exerciseSilentHost(true)

    @Test fun changingDefaultRouteReleasesPreparationOnEmulator() {
        // Only run on an explicitly selected, disposable emulator.
        org.junit.Assume.assumeTrue(Build.HARDWARE in setOf("ranchu", "goldfish") &&
            InstrumentationRegistry.getArguments().getString("testRouteChange") == "true")
        val manager = rule.activity.getSystemService(ConnectivityManager::class.java)!!
        fun onWifi() = manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        assertTrue(onWifi())
        try {
            exerciseSilentHost(false, switchRoute = true)
        } finally {
            wifiCommand("enable")
            rule.waitUntil(15_000) { onWifi() }
        }
    }

    private fun wifiCommand(command: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("svc wifi $command"))
            .use { it.readBytes() }
    }

    private fun exerciseSilentHost(waitForTimeout: Boolean, switchRoute: Boolean = false) {
        val activity = rule.activity
        val application = activity.application as MoonlightApplication
        val title = activity.getString(R.string.conn_establishing_title)
        val cancel = activity.getString(android.R.string.cancel)
        val launcher = AndroidStreamLauncher(activity)
        val loopback = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 4, loopback).use { server ->
            server.soTimeout = 5000
            val endpoint = HostEndpoint(HostEndpoint.Kind.MANUAL, "127.0.0.1", server.localPort)
            val id = HostId.of("recovery-loopback")
            // Reproduce a paired host with an unknown HTTPS port. The silent endpoint
            // never returns discovery data, so no TLS handshake is reached.
            val cert = PlatformBinding.getCryptoProvider(activity).clientCertificate
            val snapshot = HostRuntimeSnapshot(
                PersistedHost(HostRecord(HostIdentity(id, "Recovery", null), listOf(endpoint), null), cert),
                HostConnectionState(id, HostConnectionState.Reachability.ONLINE,
                    HostConnectionState.PairingStatus.PAIRED, endpoint, 0, 7), null, false,
            )
            try {
                repeat(2) {
                    rule.runOnUiThread {
                        val result = launcher.launch(snapshot, NvApp("app", 7, false), "test")
                        assertTrue("Launch failed: ${result.failure}", result.isStarted)
                    }
                    server.accept().use { socket ->
                        socket.soTimeout = 2500
                        val reader = socket.getInputStream().bufferedReader()
                        assertTrue(reader.readLine().startsWith("GET /serverinfo"))
                        while (!reader.readLine().isNullOrEmpty()) { }
                        rule.onNodeWithText(title).assertExists()
                        if ((waitForTimeout || switchRoute) && it == 0) {
                            if (switchRoute) wifiCommand("disable")
                            val error = activity.getString(R.string.conn_error_title)
                            // The progress window is detached and replaced by an error window.
                            // Wait for that handoff outside Compose's frame clock. A semantics
                            // query during detach can otherwise wait for a frame on a dead root.
                            rule.waitUntil(18_000) {
                                rule.runOnUiThread { !application.streamSessionCoordinator.isBusy }
                            }
                            rule.onNodeWithText(error).assertExists()
                            val message = if (switchRoute) R.string.conn_network_changed else R.string.conn_host_unreachable
                            rule.onNodeWithText(activity.getString(message)).assertExists()
                            rule.onNodeWithText(activity.getString(android.R.string.ok)).performClick()
                        } else {
                            rule.onNodeWithText(cancel).performClick()
                        }
                        rule.waitUntil(2000) { rule.runOnUiThread { !application.streamSessionCoordinator.isBusy } }
                        assertFalse(activity.isFinishing)
                        rule.onNodeWithText(title).assertDoesNotExist()
                        try {
                            assertEquals(-1, reader.read())
                        } catch (_: java.net.SocketException) {
                            // A reset is also a valid close.
                        }
                    }
                }
            } finally {
                rule.runOnUiThread { launcher.onOwnerDestroyed() }
            }
        }
    }
}
