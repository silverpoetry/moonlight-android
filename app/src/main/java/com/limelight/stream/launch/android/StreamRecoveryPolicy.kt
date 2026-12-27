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

    fun retryNow() {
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
