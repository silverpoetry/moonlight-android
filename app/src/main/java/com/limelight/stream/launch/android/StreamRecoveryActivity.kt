package com.limelight.stream.launch.android

import android.content.ComponentName
import android.app.Activity
import android.content.res.Configuration
import android.content.Intent
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.WindowManager
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.limelight.BaseActivity
import com.limelight.LimeLog
import com.limelight.MoonlightApplication
import com.limelight.R
import com.limelight.computers.ComputerManagerService
import com.limelight.computers.model.HostId
import com.limelight.nvstream.http.NvApp
import com.limelight.settings.android.AndroidSettingsRepository
import com.limelight.settings.stream.StreamVideoSettingKeys
import com.limelight.settings.stream.StreamVideoSettings.ScreenOnPolicy
import com.limelight.stream.launch.StreamLaunchRequest
import com.limelight.stream.launch.android.AndroidStreamLaunchContract.*
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.utils.StreamOrientationController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Replaces the retired singleTask player without exposing the launcher or reusing its
 * decoder. This foreground owner is the only one allowed to start/cancel a resume.
 */
open class StreamRecoveryActivity : BaseActivity() {
    private val coordinator get() = (application as MoonlightApplication).streamSessionCoordinator
    private val manager by lazy { getSystemService(ConnectivityManager::class.java)!! }
    private lateinit var policy: StreamRecoveryPolicy
    private lateinit var target: RecoveryTarget
    private var screen by mutableStateOf(RecoveryScreen())
    private var foreground = false
    private var handingOff = false
    private var transferred = false
    private var bound = false
    private var observing = false
    private var currentRoute: Network? = null
    private var token: String? = null
    private var work: Job? = null
    private var service: ComputerManagerService.ComputerManagerBinder? = null

    private val binding = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = binder as ComputerManagerService.ComputerManagerBinder
        }

        override fun onServiceDisconnected(name: ComponentName) {
            service = null
        }
    }

    private val routes = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = routeChanged(network)
        override fun onLost(network: Network) {
            if (network == currentRoute) routeChanged(null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pending = AndroidPendingStreamReconnectMapper.fromIntent(intent)
        val client = intent.getStringExtra(EXTRA_UNIQUE_ID)
        val certificate = intent.getByteArrayExtra(EXTRA_SERVER_CERTIFICATE)
        if (savedInstanceState != null || pending == null || pending.appId <= 0 ||
            client.isNullOrBlank() || certificate == null || certificate.isEmpty()
        ) {
            finish()
            return
        }
        target = RecoveryTarget(pending.hostId, client, certificate,
            NvApp(pending.appName ?: "app", pending.appId, pending.supportsHdr()))
        // Register cancellation before the first composition, including the first
        // frame after the player gives up its window.
        onBackPressedDispatcher.addCallback(this) { finish() }
        policy = StreamRecoveryPolicy(intent.getIntExtra(EXTRA_RECOVERY_ATTEMPTS, 0))
        val host = intent.getStringExtra(EXTRA_HOST_NAME) ?: pending.hostId
        setContent {
            MoonlightThemeFromSettings {
                RecoveryPanel(host, screen, ::retry, ::finish)
            }
        }
        bindManager()
    }

    private fun bindManager() {
        if (bound) return
        bound = try {
            bindService(Intent(this, ComputerManagerService::class.java), binding, BIND_AUTO_CREATE)
        } catch (error: RuntimeException) {
            LimeLog.warning("Cannot bind to host service for recovery", error)
            false
        }
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing || transferred) return
        // A player that disappeared before it could attach cannot own the token.
        if (handingOff) {
            handingOff = false
            cancelAttempt()
        }
        foreground = true
        currentRoute = manager.activeNetwork
        try {
            manager.registerDefaultNetworkCallback(routes, Handler(Looper.getMainLooper()))
            observing = true
        } catch (error: RuntimeException) {
            LimeLog.warning("Cannot observe the recovery route", error)
        }
        if (!screen.paused) schedule()
    }

    override fun onPause() {
        foreground = false
        if (observing) {
            try {
                manager.unregisterNetworkCallback(routes)
            } catch (error: RuntimeException) {
                LimeLog.warning("Cannot unregister the recovery route observer", error)
            }
            observing = false
        }
        if (!handingOff) cancelAttempt()
        super.onPause()
    }

    override fun onDestroy() {
        cancelAttempt()
        if (bound) unbindService(binding)
        super.onDestroy()
    }

    override fun finish() {
        cancelAttempt()
        if (!transferred && ::target.isInitialized && !isFinishing) {
            val app = application as MoonlightApplication
            app.pendingClipboardFilePullStore.clear()
            // Match an explicit exit in Game, but preserve this setting across a successful resume.
            val settings = AndroidSettingsRepository.create(this)
            val key = StreamVideoSettingKeys.SCREEN_ON_POLICY
            if (settings.get(key) == ScreenOnPolicy.CURRENT_SESSION.storageValue) {
                settings.edit().put(key, ScreenOnPolicy.DISABLED.storageValue).apply()
            }
        }
        super.finish()
    }

    private fun cancelAttempt() {
        work?.cancel()
        work = null
        token?.let(coordinator::cancel)
        token = null
    }

    private fun routeChanged(network: Network?) {
        if (network == currentRoute || !foreground || isFinishing || handingOff || transferred) return
        currentRoute = network
        if (screen.paused) return
        cancelAttempt()
        schedule()
    }

    private fun retry() {
        if (!screen.canRetry || !foreground || isFinishing || handingOff || transferred) return
        cancelAttempt()
        bindManager()
        if (screen.paused) policy.retryNow()
        schedule()
    }

    private fun pause(message: Int) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        screen = RecoveryScreen(getString(message), canRetry = true, paused = true)
    }

    private fun schedule(waitMs: Long = 0) {
        if (!foreground || isFinishing || handingOff || transferred) return
        if (!bound) return pause(R.string.recovery_rejected)
        if (policy.exhausted) return pause(R.string.recovery_exhausted)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        work = lifecycleScope.launch {
            currentRoute = manager.activeNetwork
            if (currentRoute != null) {
                for (seconds in (waitMs / 1000).toInt() downTo 1) {
                    screen = RecoveryScreen(getString(R.string.recovery_retry_in, seconds), canRetry = true)
                    delay(1000)
                }
            }
            // Offline time does not consume attempts. No Internet validation is required for LAN.
            while (currentRoute == null) {
                screen = RecoveryScreen(getString(R.string.recovery_wait_network))
                delay(2000)
                currentRoute = manager.activeNetwork
            }
            screen = RecoveryScreen(getString(R.string.recovery_wait_close))
            val ready = withTimeoutOrNull(8_000) {
                while (!coordinator.canResume() || service == null) delay(100)
                true
            }
            val binder = service
            if (ready != true || binder == null) return@launch pause(R.string.recovery_rejected)
            if (manager.activeNetwork != currentRoute) return@launch schedule()
            policy.beginAttempt()
            screen = RecoveryScreen(getString(R.string.conn_check_host))
            val hostId = HostId.of(target.hostId)
            val snapshot = try {
                runInterruptible(Dispatchers.IO) { binder.probeHostForRecovery(hostId) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LimeLog.warning("Recovery probe failed", error)
                null
            }
            if (!foreground || transferred || isFinishing) return@launch
            if (manager.activeNetwork != currentRoute) return@launch schedule()
            if (snapshot == null) {
                if (binder.getHost(hostId) == null) return@launch pause(R.string.recovery_changed)
                return@launch schedule(policy.delayMs)
            }
            val request = target.request(snapshot, binder.uniqueId) ?: return@launch pause(R.string.recovery_changed)
            val begin = coordinator.resume(this@StreamRecoveryActivity, request, ResumeListener(request))
            if (begin.outcome == AndroidStreamSessionCoordinator.BeginOutcome.STARTED) {
                token = begin.sessionToken
            } else {
                pause(R.string.recovery_rejected)
            }
        }
    }

    private inner class ResumeListener(private val request: StreamLaunchRequest) : AndroidStreamSessionCoordinator.Listener {
        override fun onProgress(message: String) {
            screen = RecoveryScreen(message)
        }

        override fun onReady(sessionToken: String, initialOrientation: StreamInitialOrientation) {
            if (token != sessionToken || !foreground || isFinishing) {
                coordinator.cancel(sessionToken)
                return
            }
            try {
                startActivity(AndroidStreamLaunchIntentFactory.create(
                    this@StreamRecoveryActivity, request, sessionToken, initialOrientation,
                ).putExtra(EXTRA_RECOVERY_ATTEMPTS, policy.attempts))
            } catch (error: RuntimeException) {
                LimeLog.warning("Cannot reopen the stream", error)
                coordinator.cancel(sessionToken)
                token = null
                pause(R.string.recovery_rejected)
                return
            }
            handingOff = true
        }

        override fun onAttached() {
            // startActivity alone does not guarantee ownership. Only retire the
            // recovery UI once the visible decoder surface has been installed.
            token = null
            transferred = true
            finish()
        }

        override fun onFailure(failure: AndroidPreparedStreamSession.Failure) {
            if (token == null || transferred || isFinishing) return
            handingOff = false
            token = null
            if (StreamRecoveryPolicy.retryable(failure.stage, failure.errorCode)) {
                if (foreground) schedule(policy.delayMs)
            } else {
                pause(if (failure.errorCode == 409) R.string.recovery_changed else R.string.recovery_rejected)
            }
        }
    }

    companion object {
        // A runtime setRequestedOrientation comes too late for the initial window.
        // Match the visible player before launch to avoid a second rotation and
        // a transient loss of focus while the first Back event is dispatched.
        internal fun entryFor(adaptive: Boolean, orientation: Int): Class<out StreamRecoveryActivity> =
            when {
                adaptive -> StreamRecoveryActivity::class.java
                orientation == Configuration.ORIENTATION_PORTRAIT -> PortraitRecoveryActivity::class.java
                else -> LandscapeRecoveryActivity::class.java
            }

        @JvmStatic
        fun intentFor(context: Activity, source: StreamLaunchRequest, attempts: Int): Intent {
            val configuration = context.resources.configuration
            val entry = entryFor(StreamOrientationController.isAdaptiveWindow(context, configuration),
                configuration.orientation)
            return Intent(context, entry)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(EXTRA_HOST_ID, source.hostId)
                .putExtra(EXTRA_HOST_NAME, source.hostName)
                .putExtra(EXTRA_UNIQUE_ID, source.clientId)
                .putExtra(EXTRA_SERVER_CERTIFICATE, source.serverCertificate)
                .putExtra(EXTRA_APP_ID, source.appId)
                .putExtra(EXTRA_APP_NAME, source.appName)
                .putExtra(EXTRA_APP_HDR, source.supportsHdr())
                .putExtra(EXTRA_RECOVERY_ATTEMPTS, attempts)
        }
    }
}

/** Compact-screen entry that inherits the landscape player's initial window shape. */
class LandscapeRecoveryActivity : StreamRecoveryActivity()

/** Compact-screen entry that inherits the portrait player's initial window shape. */
class PortraitRecoveryActivity : StreamRecoveryActivity()
