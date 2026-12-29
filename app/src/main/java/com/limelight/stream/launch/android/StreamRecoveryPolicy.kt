package com.limelight.stream.launch.android

import com.limelight.computers.model.HostConnectionState
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.nvstream.http.NvApp
import com.limelight.stream.launch.StreamLaunchRequest
import java.security.cert.CertificateEncodingException

/** One interrupted foreground stream, including short-lived successful handoffs. */
internal class StreamRecoveryPolicy(attempts: Int) {
    var attempts = attempts.coerceIn(0, MAX_ATTEMPTS)
        private set
    val exhausted get() = attempts >= MAX_ATTEMPTS
    val delayMs get() = minOf(10_000L, 1_000L shl (attempts - 1).coerceAtLeast(0))

    fun beginAttempt() {
        check(!exhausted)
        attempts++
    }

    // A verified, presented frame invalidates the probe failure streak. A
    // succession of short-lived transports on the very same path still counts
    // against the old anti-loop budget until it has streamed stably.
    private var consecutiveFailures = 0

    fun pictureRestored(differentNetwork: Boolean) {
        consecutiveFailures = 0
        if (differentNetwork) attempts = 0
    }

    fun failureDelayMs(readOnly: Boolean): Long {
        consecutiveFailures = (consecutiveFailures + 1).coerceAtMost(MAX_ATTEMPTS)
        val initial = if (readOnly) 250L else 1_000L
        return minOf(10_000L, initial shl (consecutiveFailures - 1))
    }

    fun retryNow() {
        consecutiveFailures = 0
        attempts = 0
    }

    companion object {
        const val MAX_ATTEMPTS = 10

        fun retryable(stage: String, code: Int): Boolean = when (stage) {
            "host-network", "network-changed", "bridge-timeout", "preparation-timeout",
            "name resolution", "RTSP handshake", "control stream establishment",
            "video stream establishment", "audio stream establishment", "input stream establishment" -> true
            "connection" -> StreamHealthMonitor.isTransportFailure(code)
            "resume-rejected" -> code == 408 || code == 429 || code in 502..504
            else -> false
        }
    }
}

/** Only an address can change. Keep host, certificate, client and application fixed. */
internal class RecoveryTarget(
    val hostId: String,
    val clientId: String,
    val certificate: ByteArray,
    val app: NvApp,
) {
    fun stillPaired(snapshot: HostRuntimeSnapshot, currentClient: String): Boolean {
        if (clientId != currentClient || !snapshot.connectionState.hostId.value.equals(hostId, ignoreCase = true)) return false
        return try {
            certificate.contentEquals(snapshot.persistedHost.pinnedCertificate?.encoded)
        } catch (_: CertificateEncodingException) {
            false
        }
    }

    fun request(snapshot: HostRuntimeSnapshot, currentClient: String): StreamLaunchRequest? {
        val state = snapshot.connectionState
        if (!state.hostId.value.equals(hostId, ignoreCase = true) || clientId != currentClient ||
            state.reachability != HostConnectionState.Reachability.ONLINE || state.activeEndpoint == null ||
            state.pairingStatus != HostConnectionState.PairingStatus.PAIRED || state.runningAppId != app.appId
        ) return null
        return try {
            AndroidStreamLaunchRequestFactory.create(snapshot, app, clientId)
                .takeIf { certificate.contentEquals(it.serverCertificate) }
        } catch (_: CertificateEncodingException) {
            null
        }
    }
}
