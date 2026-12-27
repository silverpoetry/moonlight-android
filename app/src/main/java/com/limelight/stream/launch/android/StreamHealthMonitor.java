package com.limelight.stream.launch.android;

import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.SystemClock;

import com.limelight.LimeLog;
import com.limelight.nvstream.jni.MoonBridge;

import java.util.function.IntSupplier;

/** One main-thread sampler per attached decoder. No timer work on the decode path. */
public final class StreamHealthMonitor {
    private static final long SAMPLE_MS = 1_000;
    private static final long ROUTE_GRACE_MS = 3_000;
    private static final long STALL_MS = 9_000;

    private final Handler handler;
    private final ConnectivityManager networks;
    private final IntSupplier frame;
    private final Runnable stalled;
    private final Runnable sample = this::sample;
    private Network route;
    private long lastProgress;
    private long firstProgress;
    private int lastFrame;
    private boolean running;
    private boolean stable;

    public StreamHealthMonitor(Handler handler, ConnectivityManager networks,
                               IntSupplier frame, Runnable stalled) {
        this.handler = handler;
        this.networks = networks;
        this.frame = frame;
        this.stalled = stalled;
    }

    public void start() {
        if (running) return;
        running = true;
        lastFrame = frame.getAsInt();
        firstProgress = 0;
        lastProgress = SystemClock.elapsedRealtime();
        route = activeRoute();
        handler.postDelayed(sample, SAMPLE_MS);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(sample);
    }

    public boolean isStable() {
        return stable;
    }

    private Network activeRoute() {
        try {
            return networks == null ? null : networks.getActiveNetwork();
        } catch (RuntimeException error) {
            return null;
        }
    }

    private void sample() {
        if (!running) return;
        long now = SystemClock.elapsedRealtime();
        int next = frame.getAsInt();
        if (next != lastFrame) {
            if (firstProgress == 0 || now - lastProgress >= ROUTE_GRACE_MS) firstProgress = now;
            if (now - firstProgress >= 15_000) stable = true;
            lastFrame = next;
            lastProgress = now;
        } else {
            long gap = now - lastProgress;
            // Do not tear down healthy Wi-Fi/VPN streams on a default-route notification.
            if (gap >= ROUTE_GRACE_MS && timedOut(gap, route != null && !route.equals(activeRoute()))) {
                running = false;
                LimeLog.warning("No incoming video frames for " + gap + " ms");
                stalled.run();
                return;
            }
        }
        handler.postDelayed(sample, SAMPLE_MS);
    }

    static boolean timedOut(long silenceMs, boolean changedRoute) {
        return silenceMs >= (changedRoute ? ROUTE_GRACE_MS : STALL_MS);
    }

    public static boolean isTransportFailure(int code) {
        // common-c reports generic disconnects as -1 and socket errors as errno.
        return code == -1 || (code > 0 && code <= 133) ||
                code == MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC ||
                code == MoonBridge.ML_ERROR_NO_VIDEO_FRAME;
    }
}
