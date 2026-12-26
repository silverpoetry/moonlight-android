package com.limelight.transfer;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.LongConsumer;

/** Bounded-memory transfer which never commits a short or oversized HTTP body. */
public final class FileStreamCopy {
    private FileStreamCopy() { }

    public static void copy(InputStream input, OutputStream output, long size,
                            Runnable checkCanceled, LongConsumer progress) throws IOException {
        if (size < 0) {
            throw new IllegalArgumentException("Negative file size");
        }
        byte[] buffer = new byte[256 * 1024];
        long position = 0;
        while (position < size) {
            checkCanceled.run();
            int count = input.read(buffer, 0, (int)Math.min(buffer.length, size - position));
            if (count < 0) {
                throw new EOFException("Incomplete file response");
            }
            if (count == 0) {
                continue;
            }
            checkCanceled.run();
            output.write(buffer, 0, count);
            position += count;
            if (progress != null) {
                progress.accept(position);
            }
        }
        checkCanceled.run();
        if (input.read() != -1) {
            throw new IOException("Oversized file response");
        }
    }
}
