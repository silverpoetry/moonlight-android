package com.limelight.nvstream.http;

import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import okhttp3.OkHttpClient;
import okhttp3.Response;
import static org.junit.Assert.*;

/** Same-device TLS comparison; not a claim about Wi-Fi, FRP or storage throughput. */
@RunWith(AndroidJUnit4.class)
public final class ClipboardFileThroughputTest {
    private static final class VerifiedSink extends OutputStream {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long count;
        VerifiedSink() throws Exception { }
        @Override public void write(int value) { digest.update((byte)value); count++; }
        @Override public void write(byte[] bytes, int offset, int length) { digest.update(bytes, offset, length); count += length; }
    }
    @Test(timeout = 60000) public void continuousClientKeepsPaceWithDirectHttps() throws Exception {
        byte[] payload = ClipboardTlsFixture.payload(32 * 1024 * 1024);
        byte[] expectedHash = MessageDigest.getInstance("SHA-256").digest(payload);
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(InstrumentationRegistry.getInstrumentation().getTargetContext())) {
            server.files.put(0, payload);
            server.responseDelayMs = 80;
            NvHTTP streaming = server.client();
            OkHttpClient direct = server.directClient();
            long[] directTimes = new long[3], streamTimes = new long[3];
            try {
                for (int iteration = -1; iteration < 3; iteration++) {
                    VerifiedSink directSink = new VerifiedSink();
                    long started = SystemClock.elapsedRealtimeNanos();
                    try (Response response = direct.newCall(server.directRequest(0)).execute()) {
                        assertEquals(200, response.code());
                        assertNotNull(response.body());
                        InputStream input = response.body().byteStream();
                        byte[] buffer = new byte[256 * 1024];
                        int count;
                        while ((count = input.read(buffer)) >= 0) directSink.write(buffer, 0, count);
                    }
                    long directElapsed = SystemClock.elapsedRealtimeNanos() - started;
                    assertEquals(payload.length, directSink.count);
                    assertArrayEquals(expectedHash, directSink.digest.digest());
                    VerifiedSink streamSink = new VerifiedSink();
                    started = SystemClock.elapsedRealtimeNanos();
                    streaming.downloadClipboardFile(ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, 0, payload.length, streamSink, null, null);
                    long streamElapsed = SystemClock.elapsedRealtimeNanos() - started;
                    assertEquals(payload.length, streamSink.count);
                    assertArrayEquals(expectedHash, streamSink.digest.digest());
                    if (iteration >= 0) { directTimes[iteration] = directElapsed; streamTimes[iteration] = streamElapsed; }
                }
                Arrays.sort(directTimes); Arrays.sort(streamTimes);
                double directMbps = payload.length * 8.0 * 1000 / directTimes[1];
                double streamMbps = payload.length * 8.0 * 1000 / streamTimes[1];
                Bundle metrics = new Bundle();
                metrics.putString("stream", "TLS benchmark (32 MiB, 80 ms request delay, median of 3): direct=" + directMbps +
                        " Mbps, clipboard=" + streamMbps + " Mbps, requests=" + server.requests.get() + ", connections=" + server.connections.get() + "\n");
                InstrumentationRegistry.getInstrumentation().sendStatus(2, metrics);
                assertEquals("Exactly one response per file", 8, server.requests.get());
                assertEquals("One pooled connection per client", 2, server.connections.get());
                assertTrue("Continuous client regressed relative to direct HTTPS", streamTimes[1] < directTimes[1] * 2 + 100_000_000L);
            } finally {
                direct.connectionPool().evictAll();
                direct.dispatcher().executorService().shutdownNow();
            }
        }
    }
}
