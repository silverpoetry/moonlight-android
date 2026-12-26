package com.limelight.stream.launch.android;

import com.limelight.nvstream.NvConnectionListener.HostStage;

/** Monotonic time budgets. Repeated notifications never extend the same phase. */
final class StreamPreparationDeadline {
    private final long totalDeadline;
    private long phaseDeadline;
    private HostStage phase;
    private boolean nativeStartup;

    StreamPreparationDeadline(long now) {
        totalDeadline = now + 180_000;
        enter(HostStage.CHECK_HOST, now);
    }

    void enter(HostStage stage, long now) {
        if (phase == stage || nativeStartup || (phase != null && remaining(now) == 0)) return;
        phase = stage;
        long budget;
        switch (stage) {
            case CHECK_HOST: budget = 15_000; break;
            case RESUME: budget = 16_000; break;
            case QUIT_APP: budget = 40_000; break;
            case START_APP: budget = 121_000; break;
            case WAIT_FOR_BRIDGE: budget = 7_000; break;
            default: throw new AssertionError(stage);
        }
        phaseDeadline = now + budget;
    }

    void enterNative(long now) {
        if (!nativeStartup && remaining(now) > 0) {
            nativeStartup = true;
            phaseDeadline = now + 45_000;
        }
    }

    long remaining(long now) {
        return Math.max(0, Math.min(phaseDeadline, totalDeadline) - now);
    }
}
