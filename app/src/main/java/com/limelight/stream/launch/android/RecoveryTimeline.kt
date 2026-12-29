package com.limelight.stream.launch.android

import java.io.PrintWriter

/**
 * Main-thread events shared by the player and launcher for an explicit Android
 * activity dump. No logcat, disk writes, addresses, identifiers or input data.
 * The framework dispatches Activity.dump on the main thread.
 */
internal object RecoveryTimeline {
    private const val CAPACITY = 96
    private val entries = ArrayDeque<String>(CAPACITY)

    fun record(timeMs: Long, event: String) {
        if (entries.size == CAPACITY) entries.removeFirst()
        entries.addLast("$timeMs $event")
    }

    @JvmStatic
    fun dump(writer: PrintWriter) {
        writer.println("Stream recovery (elapsed ms)")
        for (entry in entries) writer.println(entry)
    }
}
