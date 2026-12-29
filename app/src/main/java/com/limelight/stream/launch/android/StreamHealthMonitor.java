package com.limelight.stream.launch.android;

import com.limelight.nvstream.jni.MoonBridge;

/** Tracks video and reliable control acknowledgements independently for one transport. */
public final class StreamHealthMonitor {
    enum Action { KEEP, REQUEST_IDR, REPAIR_DECODER, REPLACE }
    private static final long NO_PROGRESS_MS = 9_000;
    private static final long PROBE_AFTER_SILENCE_MS = 225;
    private static final long PROBE_RETRY_MS = 1_000;

    private long packetAt, frameAt, outputAt, healthySince, routeAt, lastRefresh;
    private long nextRouteProbe, ackAt;
    private int lastAck;
    private int packets, frame;
    private long output;
    private boolean routeChanged;
    private boolean stable;
    private boolean waitingForVideo;
    private boolean waitingForControl;
    private boolean decoderRepairRequested;

    StreamHealthMonitor(long now, int packets, int frame, long output, int controlAck) {
        this.packets = packets;
        this.frame = frame;
        this.output = output;
        lastAck = controlAck;
        packetAt = frameAt = outputAt = healthySince = ackAt = now;
        lastRefresh = now - 2_000;
    }

    void route(long now, boolean changed) {
        routeChanged = changed;
        routeAt = now;
        nextRouteProbe = now;
    }

    boolean stable() { return stable; }
    boolean blocksInput() { return waitingForVideo || waitingForControl; }
    long ackGap(long now) {
        // Zero denotes an unsupported transport or no acknowledgement yet.
        // Never compare ENet clock values with the Android clock.
        return routeChanged && lastAck != 0 ? now - ackAt : 0;
    }

    long videoSilence(long now) { return now - packetAt; }
    long silence(long now) { return Math.max(videoSilence(now), ackGap(now)); }

    // Wi-Fi can become the default seconds before the cellular sockets stop.
    // Re-probe on missing packets or ACKs, even if the earlier read-only probe has
    // expired or failed. A healthy overlapping path needs no periodic traffic.
    boolean needsRouteProbe(long now) {
        return routeChanged && silence(now) >= PROBE_AFTER_SILENCE_MS && now >= nextRouteProbe;
    }

    void routeProbeStarted(long now) {
        nextRouteProbe = now + PROBE_RETRY_MS;
    }

    boolean lostRoute(long now, boolean hasRoute) {
        return (!hasRoute || routeChanged) && (now - packetAt >= 350 || waitingForControl);
    }

    Action sample(long now, int packets, int frame, long output, int controlAck, boolean hasRoute,
                  boolean originalGone, boolean candidateReady, int rttMs) {
        if (lastAck != controlAck) {
            lastAck = controlAck;
            ackAt = now;
        }
        if (this.packets != packets || this.frame != frame) packetAt = now;
        if (this.frame != frame) frameAt = now;
        if (this.output != output) {
            if (now - outputAt >= 1_000) healthySince = now;
            outputAt = now;
            decoderRepairRequested = false;
            if (now - healthySince >= 15_000) stable = true;
        }
        this.packets = packets;
        this.frame = frame;
        this.output = output;
        long gap = now - packetAt;
        long quiet = now - outputAt;
        long grace = Math.max(350, Math.min(750, 300L + 2L * Math.max(0, rttMs)));
        waitingForVideo = quiet >= 350 && (now - frameAt >= 350 || quiet >= 1_500);

        // Video can continue for the host's entire ping timeout after the
        // cellular uplink dies. Allow at least five reliable ping intervals
        // and a full observation window on the new route before acting.
        long ackGrace = Math.max(550, Math.min(1_500, 300L + 3L * Math.max(0, rttMs)));
        waitingForControl = hasRoute && ackGap(now) >= ackGrace && now - routeAt >= ackGrace;
        if (waitingForControl && (originalGone || candidateReady || ackGap(now) >= 3_000)) {
            return Action.REPLACE;
        }

        // A brief outage often leaves all three transports usable. With no
        // alternative route keep them until the ordinary stall watchdog fires.
        // Packets and complete frames can still arrive after an unsuccessful
        // codec restart. They must never extend the decoder output deadline.
        if (quiet >= NO_PROGRESS_MS || now - frameAt >= NO_PROGRESS_MS ||
                gap >= NO_PROGRESS_MS || (routeChanged && hasRoute && gap >= grace &&
                now - routeAt >= grace && (originalGone || candidateReady || gap >= 3_000))) {
            return Action.REPLACE;
        }
        // Complete video frames still arriving means a local presentation
        // problem. Ask the codec owner to recover once per output stall.
        if (quiet >= 2_500 && now - frameAt < 250 && !decoderRepairRequested) {
            decoderRepairRequested = true;
            return Action.REPAIR_DECODER;
        }
        // The socket has recovered but no whole frame is making progress.
        if (gap < 250 && now - frameAt >= 500 && now - lastRefresh >= 1_500) {
            lastRefresh = now;
            return Action.REQUEST_IDR;
        }
        return Action.KEEP;
    }

    public static boolean isTransportFailure(int code) {
        // common-c reports generic disconnects as -1 and socket errors as errno.
        return code == -1 || (code > 0 && code <= 133) ||
                code == MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC ||
                code == MoonBridge.ML_ERROR_NO_VIDEO_FRAME;
    }
}
