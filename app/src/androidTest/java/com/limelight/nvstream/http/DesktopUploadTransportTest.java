package com.limelight.nvstream.http;

import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import com.limelight.transfer.FileManifest;
import java.util.Arrays;
import java.util.UUID;
import static org.junit.Assert.*;

/** Real mutual-TLS regression for the desktop push, separate from clipboard pulls. */
@RunWith(AndroidJUnit4.class)
public final class DesktopUploadTransportTest {
    @Test(timeout = 60000)
    public void desktopPushReusesConnectionAndPreservesEveryByte() throws Exception {
        byte[] payload = ClipboardTlsFixture.payload(12 * 1024 * 1024 + 137);
        String token = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(InstrumentationRegistry.getInstrumentation().getTargetContext())) {
            NvHTTP client = server.client();
            // The fixture checks the returned manifest size/digest independently.
            NvHTTP.DesktopFileUploadResult transfer = client.beginDesktopFileUpload(new byte[]{1, 2, 3}, token, UUID.randomUUID().toString());
            long started = SystemClock.elapsedRealtimeNanos();
            int chunks = 0;
            for (int offset = 0; offset < payload.length; offset += FileManifest.MAX_CHUNK_BYTES) {
                client.uploadDesktopFileChunk(transfer.id, token, 0, offset,
                        Arrays.copyOfRange(payload, offset, Math.min(payload.length, offset + FileManifest.MAX_CHUNK_BYTES)));
                chunks++;
            }
            client.completeDesktopFileUpload(transfer.id, token);
            long elapsed = SystemClock.elapsedRealtimeNanos() - started;
            assertTrue(server.desktopCompleted);
            assertArrayEquals(payload, server.desktopUpload.toByteArray());
            assertEquals(chunks + 2, server.requests.get());
            assertEquals("All desktop upload operations must share one TLS connection", 1, server.connections.get());
            Bundle metrics = new Bundle();
            metrics.putString("stream", "Desktop upload TLS regression: " + (payload.length * 8.0 * 1000 / elapsed)
                    + " Mbps, " + chunks + " chunks, " + server.connections.get() + " connection, bytes verified\n");
            InstrumentationRegistry.getInstrumentation().sendStatus(2, metrics);
        }
    }
}
