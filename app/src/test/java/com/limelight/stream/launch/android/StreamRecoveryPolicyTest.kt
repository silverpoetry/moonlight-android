package com.limelight.stream.launch.android

import com.limelight.nvstream.jni.MoonBridge
import org.junit.Assert.*
import org.junit.Test

class StreamRecoveryPolicyTest {
    private fun monitor() = StreamHealthMonitor(0, 0, 0, 0)
    private fun StreamHealthMonitor.tick(t: Long, packets: Int = 0, frames: Int = 0,
                                         route: Boolean = true, gone: Boolean = false,
                                         ready: Boolean = false, rtt: Int = 20) =
        sample(t, packets, frames, frames.toLong(), route, gone, ready, rtt)

    @Test fun briefGapsKeepOriginalTransportEvenIfTheDefaultTemporarilyDisappears() {
        for (gap in listOf(300L, 1_000L, 3_000L)) {
            val monitor = monitor()
            monitor.route(0, true)
            assertEquals(StreamHealthMonitor.Action.KEEP, monitor.tick(gap, route = false))
            monitor.route(gap, false)
            assertEquals(StreamHealthMonitor.Action.KEEP, monitor.tick(gap + 1, 1, 1))
            assertFalse(monitor.waitingForVideo())
        }
        assertEquals(StreamHealthMonitor.Action.KEEP, monitor().tick(8_999))
        assertEquals(StreamHealthMonitor.Action.REPLACE, monitor().tick(9_000))
    }

    @Test fun routeNotificationAndEvenAReachableCandidateCannotKillHealthyVideo() {
        val monitor = monitor()
        monitor.route(100, true)
        repeat(150) { i ->
            assertEquals(StreamHealthMonitor.Action.KEEP,
                monitor.tick(200L + i * 100, i + 1, i + 1, ready = true))
        }
        assertTrue(monitor.stable())
    }

    @Test fun delayedLossOnStillRegisteredMobileRechecksWifiBeforeRetiring() {
        val m = monitor()
        m.route(100, true)
        m.routeProbeStarted(150)
        for (i in 1..80) {
            val now = 100L + i * 100L
            assertEquals(StreamHealthMonitor.Action.KEEP, m.tick(now, i, i, ready = now < 2_150))
            assertFalse(m.needsRouteProbe(now))
        }
        assertEquals(StreamHealthMonitor.Action.KEEP, m.tick(8_350, 80, 80))
        assertTrue(m.needsRouteProbe(8_350))
        m.routeProbeStarted(8_350)
        assertFalse(m.needsRouteProbe(8_400))
        assertEquals(StreamHealthMonitor.Action.REPLACE, m.tick(8_500, 80, 80, ready = true))
        assertTrue(m.lostRoute(8_500, true))
    }

    @Test fun probesAreBoundedAndEarlierResultsCannotKillResumedTraffic() {
        val m = monitor()
        m.route(0, true)
        m.routeProbeStarted(0)
        assertFalse(m.needsRouteProbe(400))
        assertTrue(m.needsRouteProbe(1_000))
        m.routeProbeStarted(1_000)
        assertFalse(m.needsRouteProbe(1_999))
        assertTrue(m.needsRouteProbe(2_000))
        assertEquals(StreamHealthMonitor.Action.KEEP, m.tick(2_100, 1, 1, ready = true))
        assertFalse(m.lostRoute(2_100, true))
        assertFalse(m.needsRouteProbe(2_100))
        m.route(2_200, false)
        assertFalse(m.needsRouteProbe(3_200))
        assertFalse(m.lostRoute(3_200, true))
    }

    @Test fun missingCandidateDoesNotForceOrdinaryLingerOnRetirement() {
        val m = monitor()
        m.route(0, true)
        assertFalse(m.lostRoute(200, true))
        assertEquals(StreamHealthMonitor.Action.REPLACE, m.tick(3_000))
        assertTrue(m.lostRoute(3_000, true))
        assertTrue(m.lostRoute(3_000, false))
    }

    @Test fun latestRouteGetsItsOwnObservationWindowAndSlowRttHasMoreTime() {
        val m = monitor()
        m.route(0, true)
        assertEquals(StreamHealthMonitor.Action.KEEP, m.tick(420, gone = true, rtt = 200))
        m.route(430, true)
        assertEquals(StreamHealthMonitor.Action.KEEP, m.tick(760, ready = true))
        assertEquals(StreamHealthMonitor.Action.REPLACE, m.tick(790, ready = true))
        val uncertain = monitor()
        uncertain.route(0, true)
        assertEquals(StreamHealthMonitor.Action.KEEP, uncertain.tick(2_999))
        assertEquals(StreamHealthMonitor.Action.REPLACE, uncertain.tick(3_000))
    }

    @Test fun activeDecoderInputDoesNotTriggerTransportReplacement() {
        val monitor = monitor()
        monitor.route(0, true)
        fun input(t: Long, index: Int, output: Long) =
            monitor.sample(t, index, index, output, true, true, true, 30)
        assertEquals(StreamHealthMonitor.Action.REPAIR_DECODER, input(2_500, 5, 0))
        assertEquals(StreamHealthMonitor.Action.KEEP, input(3_000, 6, 0))
        assertEquals(StreamHealthMonitor.Action.KEEP, input(3_100, 7, 1))
        assertFalse(monitor.waitingForVideo())
    }

    @Test fun failedCodecRestartCannotKeepInputFrozenIndefinitely() {
        val monitor = monitor()
        fun decoded(t: Long, index: Int, output: Long = 0L) =
            monitor.sample(t, index, index, output, true, false, false, 20)
        assertEquals(StreamHealthMonitor.Action.REPAIR_DECODER, decoded(2_500, 1))
        assertEquals(StreamHealthMonitor.Action.KEEP, decoded(8_999, 2))
        assertTrue(monitor.waitingForVideo())
        assertEquals(StreamHealthMonitor.Action.REPLACE, decoded(9_000, 3))
    }

    @Test fun outputAtDeadlineAllowsRecoveredDecoderToKeepOriginalStream() {
        val monitor = monitor()
        assertEquals(StreamHealthMonitor.Action.REPAIR_DECODER,
            monitor.sample(2_500, 1, 1, 0, true, false, false, 20))
        assertEquals(StreamHealthMonitor.Action.KEEP, monitor.tick(9_000, 2, 2))
        assertFalse(monitor.waitingForVideo())
    }

    @Test fun packetRecoveryRequestsOneKeyframeAndIncompleteVideoHasDeadline() {
        val m = monitor()
        assertEquals(StreamHealthMonitor.Action.REQUEST_IDR, m.tick(1100, 7))
        assertEquals(StreamHealthMonitor.Action.KEEP, m.tick(1250, 8))
        assertEquals(StreamHealthMonitor.Action.REPLACE, m.tick(9000, 8))
    }

    @Test fun onlyTransientInterruptionsAreRetried() {
        for (code in listOf(-1, 110, MoonBridge.ML_ERROR_NO_VIDEO_FRAME, MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC)) {
            assertTrue(StreamHealthMonitor.isTransportFailure(code))
        }
        for (code in listOf(0, MoonBridge.ML_ERROR_PROTECTED_CONTENT, MoonBridge.ML_ERROR_FRAME_CONVERSION,
            MoonBridge.ML_ERROR_UNEXPECTED_EARLY_TERMINATION, 0x100)) {
            assertFalse(StreamHealthMonitor.isTransportFailure(code))
        }
        for (stage in listOf("network-changed", "host-network", "preparation-timeout", "bridge-timeout", "RTSP handshake")) {
            assertTrue(StreamRecoveryPolicy.retryable(stage, 0))
        }
        for (code in listOf(401, 403, 409, 470, 525)) {
            assertFalse(StreamRecoveryPolicy.retryable("resume-rejected", code))
        }
        assertTrue(StreamRecoveryPolicy.retryable("resume-rejected", 503))
        assertFalse(StreamRecoveryPolicy.retryable("video stream initialization", -2))
    }

    @Test fun successfulRouteChangesDoNotConsumeTheFailureBudget() {
        val policy = StreamRecoveryPolicy(0)
        repeat(30) {
            policy.beginAttempt()
            policy.pictureRestored(differentNetwork = true)
            assertFalse(policy.exhausted)
        }
        assertEquals(250L, policy.failureDelayMs(readOnly = true))
        assertEquals(500L, policy.failureDelayMs(readOnly = true))
        policy.pictureRestored(differentNetwork = true)
        assertEquals(1_000L, policy.failureDelayMs(readOnly = false))
        policy.retryNow()
        repeat(StreamRecoveryPolicy.MAX_ATTEMPTS) {
            policy.beginAttempt()
            policy.pictureRestored(differentNetwork = false)
        }
        assertTrue(policy.exhausted)
    }

    @Test fun repeatedShortLivedPlayersCannotResetTheRetryLimit() {
        var policy = StreamRecoveryPolicy(0)
        val expected = listOf(1, 2, 4, 8, 10, 10, 10, 10, 10, 10)
        expected.forEach {
            assertFalse(policy.exhausted)
            policy.beginAttempt()
            assertEquals(it * 1000L, policy.delayMs)
            policy = StreamRecoveryPolicy(policy.attempts)
        }
        assertTrue(policy.exhausted)
        policy.retryNow()
        assertFalse(policy.exhausted)
        assertEquals(0, policy.attempts)
    }
}
