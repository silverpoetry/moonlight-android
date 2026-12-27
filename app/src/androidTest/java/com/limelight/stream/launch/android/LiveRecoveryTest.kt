package com.limelight.stream.launch.android

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.limelight.Game
import com.limelight.MoonlightApplication
import com.limelight.binding.PlatformBinding
import com.limelight.computers.ComputerDatabaseManager
import com.limelight.computers.IdentityManager
import com.limelight.computers.model.*
import com.limelight.nvstream.http.NvHTTP
import com.limelight.nvstream.http.PairingManager
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import org.junit.Assert.*
import org.junit.Test

/** Only invoked explicitly against a disposable emulator and a loopback, desktop-only Sunshine. */
class LiveRecoveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService(ConnectivityManager::class.java)!!

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes() }
    }

    private fun await(label: String, timeout: Long = 30_000, matches: (android.app.Activity?) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeout
        var last: String? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            var satisfied = false
            instrumentation.runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .firstOrNull()
                last = activity?.javaClass?.simpleName
                satisfied = matches(activity)
            }
            if (satisfied) return
            SystemClock.sleep(200)
        }
        fail("Timeout waiting for $label, last activity $last")
    }

    @Test fun offlineThenOnlineResumesWithoutLeavingThePlayer() = runSession(false)

    @Test fun switchToMobileThenCancelSecondOutage() = runSession(true)

    private fun runSession(useMobile: Boolean) {
        val pem = InstrumentationRegistry.getArguments().getString("recoveryHostCert")
        org.junit.Assume.assumeNotNull(pem)
        check(Build.HARDWARE in setOf("ranchu", "goldfish"))
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(
            Base64.decode(pem, Base64.DEFAULT).inputStream(),
        ) as X509Certificate
        val client = IdentityManager(context).uniqueId
        val address = HostEndpoint(HostEndpoint.Kind.MANUAL, "10.0.2.2", 29089)
        val http = NvHTTP(address.address, address.port, 29084, client, cert, PlatformBinding.getCryptoProvider(context))
        val host = http.getComputerDetails(http.pairedServerInfo)
        check(host.name == "Moonlight-Recovery-Test" && host.pairState == PairingManager.PairState.PAIRED)
        val app = http.appList.single { it.appName == "Desktop" }
        val id = HostId.of(host.uuid)
        val record = PersistedHost(HostRecord(HostIdentity(id, host.name, null), listOf(address), null), cert)
        val database = ComputerDatabaseManager(context)
        check(database.findHost(id) == null)
        val snapshot = HostRuntimeSnapshot(record,
            HostConnectionState(id, HostConnectionState.Reachability.ONLINE, HostConnectionState.PairingStatus.PAIRED,
                address, 29084, host.runningGameId), null, false)
        val application = context.applicationContext as MoonlightApplication
        try {
            check(database.importHost(record))
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { assertTrue(AndroidStreamLauncher(it).launch(snapshot, app, client).isStarted) }
                var player: Game? = null
                await("first player") {
                    player = it as? Game
                    player?.isSessionConnected == true
                }
                SystemClock.sleep(4_000)
                assertTrue(manager.getNetworkCapabilities(manager.activeNetwork)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true)
                if (!useMobile) shell("svc data disable")
                shell("svc wifi disable")
                if (useMobile) {
                    await("mobile network") {
                        manager.getNetworkCapabilities(manager.activeNetwork)
                            ?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
                    }
                } else {
                    await("waiting for the network", 18_000) {
                        it is StreamRecoveryActivity && manager.activeNetwork == null
                    }
                    SystemClock.sleep(4_000)
                    shell("svc wifi enable")
                }
                await("resumed player", 50_000) { it is Game && it !== player && it.isSessionConnected }
                SystemClock.sleep(11_000)
                await("stable player", 1_500) {
                    if (it !is Game || it === player || !it.isSessionConnected) false else {
                        assertEquals(app.appId, it.intent.getIntExtra(AndroidStreamLaunchContract.EXTRA_APP_ID, 0))
                        assertTrue(it.intent.getIntExtra(AndroidStreamLaunchContract.EXTRA_RECOVERY_ATTEMPTS, 0) > 0)
                        if (!useMobile) it.disconnect()
                        true
                    }
                }
                if (useMobile) {
                    shell("svc data disable")
                    await("second recovery", 20_000) {
                        it is StreamRecoveryActivity && it.hasWindowFocus() && manager.activeNetwork == null
                    }
                    shell("input keyevent KEYCODE_BACK")
                    await("leave recovery") { it?.javaClass == ComponentActivity::class.java }
                    shell("svc wifi enable")
                    await("Wi-Fi") {
                        manager.getNetworkCapabilities(manager.activeNetwork)
                            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                    }
                    SystemClock.sleep(3_000)
                    await("no relaunch after cancel", 1000) { it?.javaClass == ComponentActivity::class.java }
                }
                await("release") { !application.streamSessionCoordinator.isBusy }
            }
        } finally {
            shell("svc wifi enable")
            shell("svc data enable")
            database.deleteHost(id)
            database.close()
            await("restore emulator route", 15_000) {
                manager.getNetworkCapabilities(manager.activeNetwork)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        }
    }
}
