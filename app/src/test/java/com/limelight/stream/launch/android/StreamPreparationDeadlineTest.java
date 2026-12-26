package com.limelight.stream.launch.android;

import com.limelight.nvstream.NvConnectionListener.HostStage;
import org.junit.Test;
import static org.junit.Assert.*;

public final class StreamPreparationDeadlineTest {
    @Test public void stalledHostAndRepeatedProgressCannotExtendTheWait() {
        StreamPreparationDeadline deadline = new StreamPreparationDeadline(100);
        deadline.enter(HostStage.CHECK_HOST, 14000);
        assertEquals(1100, deadline.remaining(14000));
        assertEquals(0, deadline.remaining(15100));
    }

    @Test public void resumeAndBridgeHaveShortIndependentBudgets() {
        StreamPreparationDeadline deadline = new StreamPreparationDeadline(0);
        deadline.enter(HostStage.RESUME, 300);
        assertEquals(1, deadline.remaining(16299));
        deadline.enter(HostStage.WAIT_FOR_BRIDGE, 16299);
        assertEquals(1, deadline.remaining(23298));
        assertEquals(0, deadline.remaining(23299));
    }

    @Test public void delayedCallbackCannotReviveAnExpiredPhase() {
        StreamPreparationDeadline deadline = new StreamPreparationDeadline(0);
        deadline.enter(HostStage.RESUME, 15_000);
        deadline.enterNative(15_001);
        assertEquals(0, deadline.remaining(15_002));
    }

    @Test public void applicationLaunchDoesNotGiveNativeStagesUnlimitedTime() {
        StreamPreparationDeadline deadline = new StreamPreparationDeadline(0);
        deadline.enter(HostStage.QUIT_APP, 5000);
        deadline.enter(HostStage.START_APP, 40000);
        deadline.enter(HostStage.WAIT_FOR_BRIDGE, 158000);
        deadline.enterNative(159000);
        deadline.enterNative(170000);
        assertEquals(10000, deadline.remaining(170000));
        assertEquals(0, deadline.remaining(180000));
    }
}
