package com.limelight.stream.launch.android

import com.limelight.nvstream.jni.MoonBridge
import org.junit.Assert.*
import org.junit.Test

class StreamRecoveryPolicyTest {
    @Test fun stallBudgetIsShorterOnlyOnChangedRoutes() {
        assertFalse(StreamHealthMonitor.timedOut(2_999, true))
        assertTrue(StreamHealthMonitor.timedOut(3_000, true))
        assertFalse(StreamHealthMonitor.timedOut(8_999, false))
        assertTrue(StreamHealthMonitor.timedOut(9_000, false))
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
