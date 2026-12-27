package com.limelight.nvstream;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;
import org.junit.Test;
import static org.junit.Assert.*;

public class ResumeGuardTest {
    @Test public void resumeOnlyChecksTheFreshHostBeforeChangingASession() {
        ComputerDetails current = new ComputerDetails();
        current.uuid = "Host";
        current.runningGameId = 7;
        current.pairState = PairingManager.PairState.PAIRED;
        assertTrue(NvConnection.canResume("host", current, 7));
        assertFalse(NvConnection.canResume("other", current, 7));
        assertFalse(NvConnection.canResume("host", current, 8));
        current.runningGameId = 0;
        assertFalse(NvConnection.canResume("host", current, 7));
        assertFalse(NvConnection.canResume("host", current, 0));
        current.runningGameId = 7;
        current.pairState = PairingManager.PairState.NOT_PAIRED;
        assertFalse(NvConnection.canResume("host", current, 7));
    }
}
