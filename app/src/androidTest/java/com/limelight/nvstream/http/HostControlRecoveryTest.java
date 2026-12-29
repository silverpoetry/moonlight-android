package com.limelight.nvstream.http;

import android.content.Context;
import com.limelight.binding.PlatformBinding;
import com.limelight.nvstream.ConnectionContext;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.jni.MoonBridge;
import javax.crypto.spec.SecretKeySpec;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import static org.junit.Assert.*;

/** Drive real pinned HTTPS calls, including a server that stops after the headers. */
@RunWith(AndroidJUnit4.class)
public final class HostControlRecoveryTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void discoveryRemainsAvailableButCannotAssertPairing() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5000);
            NvHTTP http = new NvHTTP("127.0.0.1", server.getLocalPort(), 0, "test", null,
                    PlatformBinding.getCryptoProvider(context));
            try {
                http.getPairedServerInfo();
                fail("A paired request requires a pinned certificate");
            } catch (HostHttpResponseException expected) {
                assertEquals(401, expected.getErrorCode());
            }
            FutureTask<Void> discovery = new FutureTask<>(() -> {
                try (Socket client = server.accept()) {
                    client.setSoTimeout(3000);
                    BufferedReader reader = new BufferedReader(new InputStreamReader(
                            client.getInputStream(), StandardCharsets.US_ASCII));
                    assertTrue(reader.readLine().startsWith("GET /serverinfo"));
                    while (!reader.readLine().isEmpty()) { }
                    String xml = "<root status_code=\"200\"><uniqueid>local-a</uniqueid>"
                            + "<PairStatus>1</PairStatus><state>SUNSHINE_SERVER_FREE</state>"
                            + "<HttpsPort>47984</HttpsPort><ExternalPort>47989</ExternalPort></root>";
                    String response = "HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: "
                            + xml.length() + "\r\n\r\n" + xml;
                    client.getOutputStream().write(response.getBytes(StandardCharsets.US_ASCII));
                }
                return null;
            });
            new Thread(discovery, "test-discovery").start();
            ComputerDetails host = http.getComputerDetails(true);
            discovery.get(5, TimeUnit.SECONDS);
            assertEquals("local-a", host.uuid);
            assertEquals(ComputerDetails.State.ONLINE, host.state);
            assertEquals(PairingManager.PairState.NOT_PAIRED, host.pairState);
        }
    }

    @Test public void metadataBudgetAlsoCoversUnknownLengthAndRetryBodies() throws Exception {
        byte[] bytes = new byte[NvHTTP.MAX_SERVER_INFO_BYTES + 1];
        for (long length : new long[]{-1L, bytes.length}) {
            try (okhttp3.ResponseBody body = okhttp3.ResponseBody.create(
                    new okio.Buffer().write(bytes), null, length)) {
                NvHTTP.readControlXml(body, "serverinfo");
                fail("Oversized metadata accepted");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("size limit"));
            }
        }
        try (okhttp3.ResponseBody body = okhttp3.ResponseBody.create(bytes, null)) {
            assertEquals(bytes.length, NvHTTP.readControlXml(body, "applist").length());
        }
    }

    @Test public void discoveryAndTlsMustIdentifyTheSameHost() throws Exception {
        String xml = "<root status_code=\"200\"><uniqueid>Test-A</uniqueid></root>";
        NvHTTP.verifyDiscoveredHost("test-a", xml);
        try {
            NvHTTP.verifyDiscoveredHost("test-b", xml);
            fail("Mismatched identity accepted");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("identities differ"));
        }
    }

    @Test public void malformedStatusAndStrayTextDoNotCrashThePoller() throws Exception {
        try {
            NvHTTP.getXmlString("<root status_code=\"x\"><state>busy</state></root>", "state", true);
            fail("Invalid status accepted");
        } catch (HostHttpResponseException expected) {
            assertEquals(-1, expected.getErrorCode());
        }
        String apps = "<root status_code=\"200\">noise<App><AppTitle>Desktop</AppTitle>" +
                "<ID>42</ID></App><ID>99</ID></root>";
        assertEquals(42, NvHTTP.getAppListByReader(new java.io.StringReader(apps)).getFirst().getAppId());
    }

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
