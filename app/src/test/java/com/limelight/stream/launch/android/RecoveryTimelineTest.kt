package com.limelight.stream.launch.android

import java.io.PrintWriter
import java.io.StringWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class RecoveryTimelineTest {
    @Test fun onlyMostRecentEventsAreRetainedInOrder() {
        repeat(110) { RecoveryTimeline.record(it.toLong(), "probe") }
        val buffer = StringWriter()
        RecoveryTimeline.dump(PrintWriter(buffer))
        val lines = buffer.toString().trim().lines()
        assertEquals(97, lines.size)
        assertEquals("14 probe", lines[1])
        assertEquals("109 probe", lines.last())
    }
}
