package com.limelight.nvstream.http;

import android.content.Context;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class ClipboardFileStreamTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void negotiatesHybridAndClassicalMutualTls() throws Exception {
        for (String[] groups : new String[][]{
                {"X25519MLKEM768", "X25519"}, {"X25519MLKEM768"}, {"X25519"}}) {
            try (ClipboardTlsFixture server = new ClipboardTlsFixture(context, groups)) {
                server.files.put(0, new byte[]{42});
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                server.client().downloadClipboardFile(ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, 0,
                        1, output, null, null);
                assertArrayEquals(new byte[]{42}, output.toByteArray());
                assertEquals(groups[0], server.negotiatedGroup);
            }
        }
    }

    @Test public void streamsLargeFileAndReusesMutualTlsConnection() throws Exception {
        byte[] payload = ClipboardTlsFixture.payload(16 * 1024 * 1024 + 19);
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            server.files.put(0, payload);
            NvHTTP http = server.client();
            for (int attempt = 0; attempt < 2; ++attempt) {
                final int[] received = {0};
                http.downloadClipboardFile(ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, 0, payload.length,
                        new OutputStream() {
                            @Override public void write(int value) { assertEquals(payload[received[0]++] & 255, value); }
                            @Override public void write(byte[] bytes, int offset, int length) {
                                for (int i = 0; i < length; ++i) assertEquals(payload[received[0]++] & 255, bytes[offset + i] & 255);
                            }
                        }, null, null);
                assertEquals(payload.length, received[0]);
            }
            assertEquals("Sequential files must reuse TLS", 1, server.connections.get());
            assertEquals("One continuous response per file", 2, server.requests.get());
            for (String path : server.paths) assertTrue(path.endsWith("/0/content"));
        }
    }
    @Test public void emptyFileCompletesWithoutInventingBytes() throws Exception {
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            server.files.put(0, new byte[0]);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            server.client().downloadClipboardFile(ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, 0, 0, output, null, null);
            assertEquals(0, output.size());
        }
    }
    @Test public void rejectsMetadataRedirectEncodingAndTruncation() throws Exception {
        for (String fault : new String[]{"etag", "size", "encoding", "redirect", "truncate"}) {
            try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
                byte[] payload = ClipboardTlsFixture.payload(1024 * 1024);
                server.files.put(0, payload);
                server.fault = fault;
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                try {
                    server.client().downloadClipboardFile(ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, 0, payload.length, output, null, null);
                    fail("Accepted " + fault);
                } catch (IOException expected) {
                    assertTrue(output.size() < payload.length);
                    if (!"truncate".equals(fault)) assertEquals(0, output.size());
                }
                assertEquals("Must not follow redirects", 1, server.requests.get());
            }
        }
    }
    @Test public void cancellationInterruptsAnAlreadyStartedBody() throws Exception {
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            server.files.put(0, ClipboardTlsFixture.payload(1024));
            server.fault = "stall";
            NvHTTP http = server.client();
            CancellationSignal cancel = new CancellationSignal();
            ExecutorService worker = Executors.newSingleThreadExecutor();
            try {
                Future<?> result = worker.submit(() -> {
                    try { http.downloadClipboardFile(ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, 0, 1024, new ByteArrayOutputStream(), cancel, null); }
                    catch (IOException error) { throw new UncheckedIOException(error); }
                });
                assertTrue(server.bodyStarted.await(5, TimeUnit.SECONDS));
                cancel.cancel();
                try { result.get(3, TimeUnit.SECONDS); fail("Canceled download completed"); }
                catch (ExecutionException expected) { assertTrue(expected.getCause() instanceof OperationCanceledException); }
            } finally { worker.shutdownNow(); }
        }
    }
    @Test public void destinationWriteFailureIsPropagated() throws Exception {
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            server.files.put(0, ClipboardTlsFixture.payload(1024 * 1024));
            try {
                server.client().downloadClipboardFile(ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, 0, 1024 * 1024,
                        new OutputStream() { @Override public void write(int value) throws IOException { throw new IOException("injected disk failure"); } }, null, null);
                fail("Write failure swallowed");
            } catch (IOException expected) { assertEquals("injected disk failure", expected.getMessage()); }
        }
    }
}
