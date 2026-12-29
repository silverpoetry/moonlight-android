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

/** Opt-in disposable host. Radio controls are restricted to the emulator. */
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
            SystemClock.sleep(40)
        }
        fail("Timeout waiting for $label, last activity $last")
    }

    @Test fun offlineThenOnlineResumesWithoutLeavingThePlayer() = runSession(false)

    @Test fun switchToMobileThenCancelSecondOutage() = runSession(true)

    @Test fun briefGapsKeepTheSamePlayerAndSession() = runSession(false, gaps = true)

    @Test fun wifiReturnsBeforeMobileStopsDeliveringVideo() = runSession(true, delayedLoss = true)

    @Test fun wifiReturnsWhileOnlyTheControlUplinkFails() =
        runSession(true, delayedLoss = true, controlOnly = true)

    private fun runSession(
        useMobile: Boolean, gaps: Boolean = false, delayedLoss: Boolean = false, controlOnly: Boolean = false,
    ) {
        val pem = InstrumentationRegistry.getArguments().getString("recoveryHostCert")
        org.junit.Assume.assumeNotNull(pem)
        val args = InstrumentationRegistry.getArguments()
        val lab = args.getString("loopbackFixture") == "true"
        val rounds = args.getString("roamRounds")?.toInt()?.coerceIn(1, 30) ?: 1
        val control = args.getString("fullHandoff") == "true"
        if (gaps || delayedLoss) org.junit.Assume.assumeTrue(lab)
        check(if (gaps) context.packageName.endsWith(".debug") else Build.HARDWARE in setOf("ranchu", "goldfish"))
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(
            Base64.decode(pem, Base64.DEFAULT).inputStream(),
        ) as X509Certificate
        val client = IdentityManager(context).uniqueId
        val address = HostEndpoint(HostEndpoint.Kind.MANUAL, if (lab) "127.0.0.1" else "10.0.2.2", 29089)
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
            if (delayedLoss) {
                shell("svc wifi disable")
                await("initial cellular route") {
                    manager.getNetworkCapabilities(manager.activeNetwork)
                        ?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
                }
            }
            check(database.importHost(record))
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                lateinit var launcher: ComponentActivity
                scenario.onActivity {
                    launcher = it
                    assertTrue(AndroidStreamLauncher(it).launch(snapshot, app, client).isStarted)
                }
                var player: Game? = null
                await("first player") {
                    player = it as? Game
                    player?.isSessionConnected == true
                }
                val first = requireNotNull(player)
                val oldSurface = first.findViewById<android.view.SurfaceView>(com.limelight.R.id.surfaceView).holder.surface
                var surfaceDestroyed = false
                val holder = first.findViewById<android.view.SurfaceView>(com.limelight.R.id.surfaceView).holder
                instrumentation.runOnMainSync {
                    holder.addCallback(object : android.view.SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: android.view.SurfaceHolder) = Unit
                        override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, w: Int, h: Int) = Unit
                        override fun surfaceDestroyed(holder: android.view.SurfaceHolder) { surfaceDestroyed = true }
                    })
                }
                val tokenKey = AndroidStreamLaunchContract.EXTRA_SESSION_TOKEN
                var token = first.intent.getStringExtra(tokenKey)
                if (control) instrumentation.runOnMainSync { first.intent.putExtra("testFullHandoff", true) }
                SystemClock.sleep(2_000)
                fun marker(name: String) {
                    if (!lab && args.getString("inputFixture") != "true") return
                    val sent = SystemClock.elapsedRealtime()
                    // Only the acknowledgement channel uses ADB reverse. The
                    // F24 packet must reach Sunshine through the stream.
                    java.net.Socket("127.0.0.1", 29977).use { socket ->
                        socket.soTimeout = 3_000
                        val input = socket.getInputStream().bufferedReader()
                        check(input.readLine() == "READY")
                        instrumentation.runOnMainSync {
                            check(first.isInputReady)
                            first.sendKeyboardChord(shortArrayOf(0x8087.toShort())) // VK_F24
                        }
                        check(input.readLine() == "ACK") { "Test marker did not reach the host" }
                        android.util.Log.i("RoamLab", "echo $name ms=" + (SystemClock.elapsedRealtime() - sent))
                    }
                }
                fun wifi() = manager.getNetworkCapabilities(manager.activeNetwork)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                fun cellular() = manager.getNetworkCapabilities(manager.activeNetwork)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
                fun awaitPicture(name: String, start: Long, same: Boolean?): Long {
                    var presented = 0L
                    val baseNanos = System.nanoTime()
                    await("fresh video $name", 35_000) {
                        if (it !== first || !first.isInputReady || first.isRecoveringStream) return@await false
                        if (same == false && first.intent.getStringExtra(tokenKey) == token) return@await false
                        presented = first.lastPresentedFrameNanos()
                        presented > baseNanos && System.nanoTime() - presented < 300_000_000L
                    }
                    val current = first.intent.getStringExtra(tokenKey)
                    val kept = token == current
                    if (same != null) assertEquals(same, kept)
                    token = current
                    assertFalse(surfaceDestroyed)
                    assertSame(oldSurface, holder.surface)
                    assertTrue(oldSurface.isValid)
                    assertEquals(app.appId, first.intent.getIntExtra(AndroidStreamLaunchContract.EXTRA_APP_ID, 0))
                    val elapsed = SystemClock.elapsedRealtime() - start
                    android.util.Log.i("RoamLab", "fresh $name ms=" + elapsed +
                        " frameAgeMs=" + ((System.nanoTime() - presented) / 1_000_000) + " kept=" + kept)
                    marker(name)
                    return elapsed
                }
                fun relay(command: String) {
                    java.net.Socket("127.0.0.1", 29976).use { socket ->
                        socket.soTimeout = 2_000
                        socket.getOutputStream().write("$command\n".toByteArray())
                        check(socket.getInputStream().bufferedReader().readLine() == "OK")
                    }
                }
                if (!delayedLoss) assertTrue(wifi())
                if (delayedLoss) {
                    // Mobile is still registered after Wi-Fi wins. Leave video healthy until
                    // the first candidate has expired, then blackhole only the old sockets.
                    val old = requireNotNull(manager.activeNetwork)
                    assertTrue(cellular())
                    shell("svc wifi enable")
                    await("return to Wi-Fi") { wifi() }
                    SystemClock.sleep(3_200)
                    assertNotNull(manager.getNetworkCapabilities(old))
                    awaitPicture("overlap", SystemClock.elapsedRealtime(), true)
                    val lost = SystemClock.elapsedRealtime()
                    relay(if (controlOnly) "lose-uplink" else "retire")
                    if (controlOnly) {
                        // Verify this really is an asymmetric failure: the old decoder
                        // must still render fresh video during the control outage.
                        val oldFrame = first.lastPresentedFrameNanos()
                        await("video while control is lost", 1_000) {
                            first.intent.getStringExtra(tokenKey) == token &&
                                first.lastPresentedFrameNanos() > oldFrame
                        }
                    }
                    val elapsed = awaitPicture(if (controlOnly) "control-wifi" else "return-wifi", lost, false)
                    assertTrue("Wi-Fi takeover took $elapsed ms", elapsed < 4_000)
                    assertTrue(wifi())
                    assertNotNull(manager.getNetworkCapabilities(old))
                    instrumentation.runOnMainSync { first.disconnect() }
                } else if (gaps) {
                    marker("initial")
                    repeat(rounds) { round ->
                        for (ms in listOf(300, 1_000, 3_000)) {
                            relay(ms.toString())
                            SystemClock.sleep(ms.toLong())
                            awaitPicture("gap-$round-$ms", SystemClock.elapsedRealtime(), true)
                            SystemClock.sleep(350)
                        }
                    }
                    instrumentation.runOnMainSync { first.disconnect() }
                } else {
                    if (!useMobile) shell("svc data disable")
                    repeat(if (useMobile && !control) rounds else 1) { round ->
                        shell("svc wifi disable")
                        if (useMobile) {
                            await("mobile network") { cellular() }
                        } else {
                            await("no default route") { manager.activeNetwork == null }
                            SystemClock.sleep(1_000)
                            shell("svc wifi enable")
                            await("restore wifi") { wifi() }
                        }
                        if (control) {
                            await("full handoff", 50_000) { it is Game && it !== first && it.isSessionConnected }
                            return@repeat
                        }
                        val start = SystemClock.elapsedRealtime()
                        if (useMobile) {
                            awaitPicture("cell-$round", start, if (round == 0) false else null)
                            SystemClock.sleep(800)
                            shell("svc wifi enable")
                            await("back to wifi") { wifi() }
                            awaitPicture("wifi-$round", SystemClock.elapsedRealtime(), null)
                            SystemClock.sleep(800)
                            if (args.getString("retireCellular") == "true") {
                                shell("svc data disable")
                                val lost = SystemClock.elapsedRealtime()
                                SystemClock.sleep(500)
                                awaitPicture("wifi-only-$round", lost, null)
                                shell("svc data enable")
                                SystemClock.sleep(1_200)
                            }
                        } else {
                            awaitPicture("offline-$round", start, null)
                            instrumentation.runOnMainSync { first.disconnect() }
                        }
                    }
                    if (control) {
                        instrumentation.runOnMainSync {
                            (ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                                .first { it is Game } as Game).disconnect()
                        }
                    } else if (useMobile) {
                        shell("svc data disable")
                        shell("svc wifi disable")
                        await("second recovery", 20_000) {
                            it === first && first.isRecoveringStream && first.hasWindowFocus() && manager.activeNetwork == null
                        }
                        shell("input keyevent KEYCODE_BACK")
                        await("leave recovery") { it?.javaClass == ComponentActivity::class.java }
                        shell("svc wifi enable")
                        await("Wi-Fi") { wifi() }
                        SystemClock.sleep(3_000)
                        await("no relaunch after cancel", 1000) { it?.javaClass == ComponentActivity::class.java }
                    }
                }
                await("release") { !application.streamSessionCoordinator.isBusy }
                // Finish our own activity. Avoid an external empty-activity launch on MIUI.
                instrumentation.runOnMainSync { launcher.finish() }
                await("launcher destroyed") { launcher.isDestroyed }
            }
        } finally {
            if (!gaps) {
                shell("svc wifi enable")
                shell("svc data enable")
            }
            database.deleteHost(id)
            database.close()
            if (!gaps) await("restore emulator route", 15_000) {
                manager.getNetworkCapabilities(manager.activeNetwork)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        }
    }
}
