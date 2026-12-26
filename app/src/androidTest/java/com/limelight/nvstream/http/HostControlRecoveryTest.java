package com.limelight.nvstream.http;

import android.content.Context;
import com.limelight.nvstream.ConnectionContext;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.jni.MoonBridge;
import javax.crypto.spec.SecretKeySpec;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.concurrent.*;
import static org.junit.Assert.*;

/** Drive real pinned HTTPS calls, including a server that stops after the headers. */
@RunWith(AndroidJUnit4.class)
public final class HostControlRecoveryTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void incompleteServerInfoRetriesOnceWithSamePinnedHost() throws Exception {
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            server.fault = "shortFirst";
            NvHTTP http = server.client();
            assertEquals("7.1.431", http.getServerVersion(http.getServerInfo(false)));
            assertEquals(2, server.requests.get());
            assertTrue(server.paths.stream().allMatch(p -> p.startsWith("/serverinfo?")));
        }
    }

    @Test public void consistentlyIncompleteServerInfoStopsAfterSecondResponse() throws Exception {
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            server.fault = "short";
            try {
                server.client().getServerInfo(true);
                fail("Incomplete response accepted");
            } catch (IOException expected) {
                assertEquals(2, server.requests.get());
            }
        }
    }

    @Test public void cancelDuringBodyReadDoesNotPoisonNextLaunch() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            NvHTTP http = server.client();
            http.trackPendingRequests();
            server.fault = "stall";
            Future<String> call = worker.submit(() -> http.getServerInfo(true));
            assertTrue(server.bodyStarted.await(5, TimeUnit.SECONDS));
            http.cancelPendingRequests();
            try {
                call.get(2, TimeUnit.SECONDS);
                fail("Canceled request completed normally");
            } catch (ExecutionException expected) {
                assertTrue(expected.getCause() instanceof IOException);
            }
            int requests = server.requests.get();
            try {
                http.getServerInfo(true);
                fail("Canceled transport was reused");
            } catch (IOException expected) {
                assertEquals(requests, server.requests.get());
            }
            server.fault = "";
            NvHTTP next = server.client();
            assertEquals("7.1.431", next.getServerVersion(next.getServerInfo(true)));
            assertTrue(next.getConnectedAddress().isLoopbackAddress());
        } finally {
            worker.shutdownNow();
        }
    }

    @Test public void lostResumeResponseIsNeverReplayedAndCanBeRetried() throws Exception {
        ConnectionContext stream = new ConnectionContext();
        stream.riKey = new SecretKeySpec(new byte[16], "AES");
        stream.streamConfig = new StreamConfiguration.Builder()
                .setAudioConfiguration(MoonBridge.AUDIO_CONFIGURATION_STEREO).build();
        stream.negotiatedWidth = 1280;
        stream.negotiatedHeight = 720;
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            for (String failure : new String[]{"drop", "short", "stall"}) {
                server.fault = failure;
                int before = server.requests.get();
                long start = System.nanoTime();
                try {
                    server.client().launchApp(stream, "resume", 7, false);
                    fail("Missing resume response was accepted");
                } catch (IOException expected) {
                    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                    assertEquals(before + 1, server.requests.get());
                    if ("stall".equals(failure)) {
                        System.out.println("Silent resume timed out in " + elapsed + " ms");
                        assertTrue("Unexpected resume timeout " + elapsed, elapsed >= 14000 && elapsed < 18000);
                    }
                }
            }
            server.fault = "";
            assertTrue(server.client().launchApp(stream, "resume", 7, false));
            assertEquals(4, server.requests.get());
        }
    }

    @Test public void tricklingPeerCannotKeepForegroundProbeAlive() throws Exception {
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            server.fault = "trickle";
            long start = System.nanoTime();
            try {
                server.client().getServerInfo(false);
                fail("A slow stream of bytes evaded the whole-call deadline");
            } catch (IOException expected) {
                long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                assertEquals(1, server.requests.get());
                assertTrue("Unexpected timeout " + elapsed, elapsed >= 3000 && elapsed < 6500);
            }
        }
    }
}
