package com.limelight.stream.launch.android

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import com.limelight.BuildConfig
import com.limelight.LimeLog
import com.limelight.R
import com.limelight.computers.ComputerManagerService
import com.limelight.computers.model.HostId
import com.limelight.nvstream.http.NvApp
import com.limelight.nvstream.jni.MoonBridge
import com.limelight.stream.launch.StreamLaunchRequest
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One main-thread owner per player window. Probing a new path is read-only.
 * Starting a transport additionally requires a retired predecessor, a fresh
 * authenticated target, and a still-current default network.
 */
class PlayerRecovery(
    private val player: ComponentActivity,
    private val host: Host,
    private val coordinator: AndroidStreamSessionCoordinator,
    source: StreamLaunchRequest,
    attempts: Int,
) {
    interface Host {
        fun onTransportStall()
        fun retireStream()
        fun attachReplacement(session: AndroidPreparedStreamSession)
        fun freezeInput(frozen: Boolean)
        fun abandonRecovery()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val networks = player.getSystemService(ConnectivityManager::class.java)!!
    private val target = source.serverCertificate?.let { cert ->
        source.hostId?.takeIf { it.isNotBlank() }?.let {
            RecoveryTarget(it, source.clientId, cert, NvApp(source.appName ?: "app", source.appId, source.supportsHdr()))
        }
    }
    private val name = source.hostName ?: source.hostId.orEmpty()
    private val policy = StreamRecoveryPolicy(attempts)
    private var active: AndroidPreparedStreamSession? = null
    private var health: StreamHealthMonitor? = null
    private var original: Network? = networks.activeNetwork
    private var current = original
    private var foreground = false
    private var closed = false
    private var observing = false
    private var bound = false
    private var service: ComputerManagerService.ComputerManagerBinder? = null
    private var generation = 0L
    private var work: Job? = null
    private var token: String? = null
    private var candidate: StreamLaunchRequest? = null
    private var checkedAt = 0L
    private var retired = false
    private var recovering = false
    private var awaitingPicture = false
    private var frozen = false
    private var attachedAtNanos = 0L
    private var newFrames = 0
    private var lastOutput = 0L
    private var screen by mutableStateOf(RecoveryScreen())
    private var panel: ComposeView? = null
    private var startedAt = 0L
    private var lastRouteSample = 0L
    private var transitionAt = 0L
    private var probedRoute = false
    private var lastBoundNetwork: Network? = null
    private var replacedRoute = false
    private val sample = Runnable { sampleTransport() }
    private val deadline = Runnable {
        if (recovering) {
            if (awaitingPicture) host.abandonRecovery() else pause(R.string.recovery_exhausted)
        }
    }
    private val show = Runnable {
        if (recovering && foreground && !closed && panel == null) {
            panel = ComposeView(player).apply {
                setContent {
                    MoonlightThemeFromSettings {
                        RecoveryPanel(name, screen, ::retry, player::finish)
                    }
                }
                player.addContentView(this, ViewGroup.LayoutParams(-1, -1))
            }
        }
    }

    private fun trace(event: String) {
        val time = now()
        RecoveryTimeline.record(time, event)
        if (BuildConfig.DEBUG) LimeLog.info("Roaming " + event + " t=" + time)
    }

    private fun now() = SystemClock.elapsedRealtime()

    private val binding = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (closed) return
            service = binder as ComputerManagerService.ComputerManagerBinder
            drive()
        }
        override fun onServiceDisconnected(name: ComponentName) { service = null }
    }

    private val routes = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            routeChanged(network)
        }
        override fun onLost(network: Network) {
            if (network == current) routeChanged(null)
        }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (network == current) drive()
        }
        override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
            if (network == current && properties.linkAddresses.isNotEmpty()) drive()
        }
    }

    private fun bind() {
        if (!bound) {
            bound = try {
                player.bindService(Intent(player, ComputerManagerService::class.java), binding, Context.BIND_AUTO_CREATE)
            } catch (e: RuntimeException) {
                LimeLog.warning("Unable to bind the stream recovery service", e)
                false
            }
        }
    }

    fun resume() {
        if (closed || foreground) return
        foreground = true
        if (!observing) {
            try {
                networks.registerDefaultNetworkCallback(routes, handler)
                observing = true
            } catch (e: RuntimeException) {
                LimeLog.warning("Using sampled stream network state", e)
            }
        }
        routeChanged(networks.activeNetwork)
        if (recovering) {
            if (now() - startedAt >= MAX_WAIT_MS && !screen.paused) deadline.run()
            else if (!screen.paused) drive()
            if (screen.paused || now() - startedAt >= PANEL_DELAY_MS) show.run()
        } else if (current != original) drive()
        handler.removeCallbacks(sample)
        handler.post(sample)
    }

    fun suspendPlayer() {
        foreground = false
        handler.removeCallbacks(sample)
        if (!awaitingPicture) {
            invalidate()
            probedRoute = false
        }
    }

    fun destroy() {
        if (closed) return
        trace("closed")
        closed = true
        foreground = false
        invalidate()
        handler.removeCallbacksAndMessages(null)
        removePanel()
        if (observing) runCatching { networks.unregisterNetworkCallback(routes) }
        if (bound) player.unbindService(binding)
        service = null
        active = null
    }

    fun isRecovering() = recovering
    fun blocksInput() = frozen || recovering

    fun markTransportLost() {
        val session = active ?: return
        val route = original ?: return
        if (route != networks.activeNetwork && (networks.getNetworkCapabilities(route) == null ||
                health?.lostRoute(now(), current != null) == true)) {
            session.connection.markLostRoute()
        }
    }

    fun connected(session: AndroidPreparedStreamSession) {
        if (closed) return
        active = session
        val media = session.mediaResourceOwner
        if (recovering) {
            replacedRoute = original != null && original != lastBoundNetwork
            original = lastBoundNetwork
        }
        lastOutput = media.lastOutputNanos
        newFrames = 0
        attachedAtNanos = System.nanoTime()
        awaitingPicture = recovering
        health = StreamHealthMonitor(now(), MoonBridge.getVideoPacketProgress(), media.lastFrameNumber,
            lastOutput, MoonBridge.getControlAckProgress())
        health?.route(now(), original != current)
        handler.removeCallbacks(sample)
        if (foreground) handler.post(sample)
        trace(if (recovering) "surface-attached" else "started")
    }

    private fun routeChanged(next: Network?) {
        if (closed || !foreground || current == next) return
        current = next
        transitionAt = now()
        probedRoute = false
        trace(if (next == null) "offline" else "default-changed")
        invalidate()
        health?.route(now(), original != current)
        if (recovering && !screen.paused && next == null) status(R.string.recovery_wait_network)
        drive()
    }

    private fun invalidate() {
        generation++
        candidate = null
        work?.cancel()
        work = null
        token?.let(coordinator::cancel)
        token = null
    }

    private fun freeze(value: Boolean) {
        if (frozen == value) return
        frozen = value
        host.freezeInput(value)
    }

    private fun sampleTransport() {
        if (!foreground || closed) return
        val session = active
        val monitor = health
        val time = now()
        // Network callbacks handle route changes. Poll only as a fallback so
        // ordinary gameplay doesn't pay a binder round trip every video sample.
        val stalled = monitor != null && monitor.silence(time) >= 225
        if (!observing || time - lastRouteSample >= (if (stalled) 300 else 2_000)) {
            lastRouteSample = time
            val network = networks.activeNetwork
            if (network != current && (network == null || networks.getLinkProperties(network) != null)) routeChanged(network)
        }
        if (session != null && monitor != null && session.sessionController.state.isStreaming) {
            val media = session.mediaResourceOwner
            val output = media.lastOutputNanos
            val presented = media.lastPresentedNanos
            val silent = monitor.silence(time) >= 250
            val rtt = if (silent && current != original) (MoonBridge.getEstimatedRttInfo() ushr 32).toInt() else 0
            val gone = silent && original?.let { current != it && networks.getNetworkCapabilities(it) == null } == true
            val freshCandidate = hasFreshCandidate(time)
            val action = monitor.sample(time, MoonBridge.getVideoPacketProgress(), media.lastFrameNumber,
                output, MoonBridge.getControlAckProgress(), current != null, gone, freshCandidate, rtt)
            if (!recovering && current != null && !freshCandidate &&
                action != StreamHealthMonitor.Action.REPLACE && monitor.needsRouteProbe(time)) {
                drive()
            }
            if (monitor.stable() && policy.attempts > 0) policy.retryNow()
            if (output != lastOutput) {
                lastOutput = output
                if (output > attachedAtNanos) newFrames++
            }
            if (awaitingPicture && newFrames > 0 && (presented > attachedAtNanos ||
                    (newFrames >= 2 && System.nanoTime() - attachedAtNanos >= 500_000_000L))) {
                trace(if (presented > attachedAtNanos) "presented" else "output-fallback")
                restored()
            }
            if (!recovering) {
                if (monitor.blocksInput()) freeze(true)
                else if (frozen && output > attachedAtNanos && System.nanoTime() - output < 300_000_000L) {
                    trace("original-stream-continued")
                    freeze(false)
                }
            }
            when (action) {
                StreamHealthMonitor.Action.REQUEST_IDR -> session.connection.requestRecoveryFrame()
                StreamHealthMonitor.Action.REPAIR_DECODER -> {
                    trace("decoder-stall")
                    media.requestStalledOutputRecovery()
                    session.connection.requestRecoveryFrame()
                }
                StreamHealthMonitor.Action.REPLACE -> {
                    if (target != null) {
                        trace("switch videoGapMs=" + monitor.videoSilence(time) +
                            " ackGapMs=" + monitor.ackGap(time) + " verified=" + freshCandidate)
                        // Whether the old sockets can acknowledge a disconnect is
                        // independent of whether the replacement is still fresh.
                        if (monitor.lostRoute(time, current != null)) {
                            session.connection.markLostRoute()
                        }
                        host.onTransportStall()
                    } else host.abandonRecovery()
                }
                else -> Unit
            }
        } else if (recovering && !awaitingPicture && !screen.paused) drive()
        if (foreground && !closed) {
            val fast = awaitingPicture || frozen || stalled || time - transitionAt < 1_000
            handler.postDelayed(sample, if (fast) 65L else 200L)
        }
    }

    /** Called both by the native terminal event and by the silence watchdog. */
    fun interrupt(): Boolean {
        if (closed || target == null || !foreground || player.isFinishing) return false
        if (recovering && !awaitingPicture) return true
        if (!recovering) {
            startedAt = now()
            handler.postDelayed(deadline, MAX_WAIT_MS)
            handler.postDelayed(show, PANEL_DELAY_MS)
        }
        recovering = true
        awaitingPicture = false
        retired = false
        trace("retire")
        freeze(true)
        health = null
        active = null
        status(if (current == null) R.string.recovery_wait_network else R.string.conn_check_host)
        host.retireStream()
        player.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        coordinator.afterRetirement { ok ->
            if (!closed && recovering && !awaitingPicture) {
                trace("retired")
                if (!ok) pause(R.string.recovery_rejected)
                else {
                    retired = true
                    drive()
                }
            }
        }
        drive()
        return true
    }

    private fun status(message: Int) { screen = RecoveryScreen(player.getString(message)) }

    private fun hasFreshCandidate(time: Long) = candidate != null && time - checkedAt <= CANDIDATE_TTL_MS

    private fun drive() {
        if (closed || !foreground || screen.paused || awaitingPicture || player.isFinishing ||
            token != null || work != null || target == null) return
        val network = current ?: return
        val time = now()
        if (!recovering) {
            if (network == original || active == null || hasFreshCandidate(time)) return
            if ((probedRoute || time - transitionAt > 5_000) && health?.needsRouteProbe(time) != true) return
        }
        if (recovering && policy.exhausted) return pause(R.string.recovery_exhausted)
        if (networks.activeNetwork != network || networks.getNetworkCapabilities(network) == null ||
            networks.getLinkProperties(network)?.linkAddresses.isNullOrEmpty()) return
        val binder = service
        if (binder == null) {
            bind()
            return
        }
        val hostId = HostId.of(target.hostId)
        if (!hasFreshCandidate(time)) {
            candidate = null
            health?.routeProbeStarted(time)
            val stamp = generation
            work = player.lifecycleScope.launch(start = CoroutineStart.LAZY) {
                probedRoute = true
                trace("probe")
                val snapshot = try {
                    withTimeoutOrNull(5_800) {
                        runInterruptible(Dispatchers.IO) { binder.probeHostForRecovery(hostId, network) }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (e: Exception) {
                    LimeLog.warning("Recovery probe did not complete", e)
                    null
                }
                if (stamp != generation || !foreground || closed) return@launch
                work = null
                if (networks.activeNetwork != network) return@launch routeChanged(networks.activeNetwork)
                if (snapshot == null) {
                    trace("probe-missed")
                    if (!recovering) return@launch
                    if (binder.getHost(hostId) == null) return@launch pause(R.string.recovery_changed)
                    policy.beginAttempt()
                    return@launch backoff(readOnly = true)
                }
                val request = target.request(snapshot, binder.uniqueId)
                if (request == null) {
                    trace("target-changed")
                    if (recovering) pause(R.string.recovery_changed)
                    return@launch
                }
                candidate = request
                checkedAt = now()
                trace("candidate")
                drive()
            }
            work?.start()
            return
        }
        if (!recovering || !retired || !coordinator.canResume()) return
        val request = candidate ?: return
        val stored = binder.getHost(hostId)
        if (stored == null || !target.stillPaired(stored, binder.uniqueId)) {
            return pause(R.string.recovery_changed)
        }
        candidate = null
        policy.beginAttempt()
        trace("resume")
        val begin = coordinator.resume(player, request, ResumeListener(generation, network, request), network)
        if (begin.outcome == AndroidStreamSessionCoordinator.BeginOutcome.STARTED) token = begin.sessionToken
        else pause(R.string.recovery_rejected)
    }

    private inner class ResumeListener(
        val stamp: Long, val network: Network, val request: StreamLaunchRequest,
    ) : AndroidStreamSessionCoordinator.Listener {
        override fun onProgress(message: String) {
            if (stamp == generation && recovering) screen = RecoveryScreen(message)
        }

        override fun onReady(sessionToken: String, initialOrientation: StreamInitialOrientation) {
            if (closed || !foreground || stamp != generation || sessionToken != token ||
                player.isFinishing || network != networks.activeNetwork) {
                coordinator.cancel(sessionToken)
                if (sessionToken == token) {
                    token = null
                    routeChanged(networks.activeNetwork)
                }
                return
            }
            lastBoundNetwork = network
            val replacement = coordinator.claim(sessionToken) { if (!closed) host.abandonRecovery() }
                ?: return pause(R.string.recovery_rejected)
            token = null
            player.intent = AndroidStreamLaunchIntentFactory.create(player, request, sessionToken, initialOrientation)
                .putExtra(AndroidStreamLaunchContract.EXTRA_RECOVERY_ATTEMPTS, policy.attempts)
            awaitingPicture = true
            try {
                host.attachReplacement(replacement)
            } catch (e: RuntimeException) {
                LimeLog.warning("Unable to attach the recovered stream", e)
                coordinator.release(replacement)
                player.finish()
            }
        }

        override fun onFailure(failure: AndroidPreparedStreamSession.Failure) {
            if (closed || stamp != generation || !recovering) return
            token = null
            if (StreamRecoveryPolicy.retryable(failure.stage, failure.errorCode)) backoff()
            else pause(if (failure.errorCode == 409) R.string.recovery_changed else R.string.recovery_rejected)
        }
    }

    private fun backoff(readOnly: Boolean = false) {
        if (policy.exhausted) return pause(R.string.recovery_exhausted)
        val stamp = generation
        val waitMs = policy.failureDelayMs(readOnly)
        trace("retry-in-$waitMs")
        work = player.lifecycleScope.launch {
            if (waitMs < 1_000) delay(waitMs)
            for (s in (waitMs / 1000).toInt() downTo 1) {
                screen = RecoveryScreen(player.getString(R.string.recovery_retry_in, s), canRetry = true)
                delay(1_000)
            }
            if (stamp == generation) {
                work = null
                drive()
            }
        }
    }

    private fun pause(message: Int) {
        invalidate()
        handler.removeCallbacks(deadline)
        player.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        screen = RecoveryScreen(player.getString(message), canRetry = true, paused = true)
        show.run()
    }

    private fun retry() {
        if (!recovering || !foreground || closed || !screen.canRetry) return
        invalidate()
        if (screen.paused) {
            policy.retryNow()
            startedAt = now()
            handler.postDelayed(deadline, MAX_WAIT_MS)
        }
        player.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status(if (current == null) R.string.recovery_wait_network else R.string.conn_check_host)
        drive()
    }

    private fun restored() {
        policy.pictureRestored(replacedRoute)
        recovering = false
        awaitingPicture = false
        handler.removeCallbacks(show)
        handler.removeCallbacks(deadline)
        removePanel()
        screen = RecoveryScreen()
        freeze(false)
    }

    private fun removePanel() {
        panel?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.disposeComposition()
        }
        panel = null
    }

    private companion object {
        const val CANDIDATE_TTL_MS = 2_000L
        const val PANEL_DELAY_MS = 2_500L
        const val MAX_WAIT_MS = 90_000L
    }
}
