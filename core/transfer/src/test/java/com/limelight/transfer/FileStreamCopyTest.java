package com.limelight.transfer;

import org.junit.Test;
import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class FileStreamCopyTest {
    @Test public void copiesManyBuffersWithBoundedReads() throws Exception {
        final long size = 32L * 1024 * 1024 + 7;
        InputStream input = new InputStream() {
            long remaining = size;
            public int read() { return remaining-- > 0 ? 0 : -1; }
            public int read(byte[] bytes, int offset, int length) {
                assertTrue(length <= 256 * 1024);
                int count = (int)Math.min(remaining, Math.min(length, 12347));
                remaining -= count;
                return count == 0 ? -1 : count;
            }
        };
        long[] written = {0}, progress = {0};
        OutputStream output = new OutputStream() {
            public void write(int value) { written[0]++; }
            public void write(byte[] bytes, int offset, int length) { written[0] += length; }
        };
        FileStreamCopy.copy(input, output, size, () -> {}, value -> progress[0] = value);
        assertEquals(size, written[0]);
        assertEquals(size, progress[0]);
    }

    @Test public void rejectsTruncatedAndOversizedBodies() {
        for (int actual : new int[] {3, 5}) {
            assertThrows(IOException.class, () -> FileStreamCopy.copy(
                    new ByteArrayInputStream(new byte[actual]), new ByteArrayOutputStream(),
                    4, () -> {}, value -> {}));
        }
    }

    @Test public void handlesEmptyFile() throws Exception {
        FileStreamCopy.copy(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream(),
                0, () -> {}, value -> fail("No progress for empty body"));
    }

    @Test public void progressListenerIsOptional() throws Exception {
        byte[] content = {1, 2, 3};
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        FileStreamCopy.copy(new ByteArrayInputStream(content), output, content.length, () -> {}, null);
        assertArrayEquals(content, output.toByteArray());
    }

    @Test public void cancelsBeforeWritingAndPropagatesDiskFailure() {
        AtomicInteger checks = new AtomicInteger();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertThrows(IllegalStateException.class, () -> FileStreamCopy.copy(
                new ByteArrayInputStream(new byte[8]), output, 8,
                () -> { if (checks.incrementAndGet() == 2) { throw new IllegalStateException("canceled"); } },
                value -> {}));
        assertEquals(0, output.size());
        assertThrows(IOException.class, () -> FileStreamCopy.copy(
                new ByteArrayInputStream(new byte[8]), new OutputStream() {
                    public void write(int value) throws IOException { throw new IOException("disk full"); }
                }, 8, () -> {}, value -> {}));
    }
}
