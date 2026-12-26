package com.limelight.computers;

import org.junit.Test;
import static org.junit.Assert.*;

public final class DefaultNetworkStateTest {
    @Test public void delayedWifiLossDoesNotOfflineCellular() {
        DefaultNetworkState<String> state = new DefaultNetworkState<>();
        assertTrue(state.available("wifi"));
        assertTrue(state.available("cellular"));
        assertFalse(state.lost("wifi"));
        assertFalse(state.validationChanged("wifi", true));
        assertTrue(state.validationChanged("cellular", true));
        assertTrue(state.lost("cellular"));
        assertFalse(state.lost("cellular"));
        assertTrue(state.available("wifi"));
    }

    @Test public void recoveryOnSameNetworkTriggersExactlyOneNewProbe() {
        DefaultNetworkState<String> state = new DefaultNetworkState<>();
        assertTrue(state.available("vpn"));
        assertTrue(state.validationChanged("vpn", true));
        assertFalse(state.available("vpn"));
        assertFalse(state.validationChanged("vpn", true));
        assertFalse(state.validationChanged("vpn", false));
        assertTrue(state.validationChanged("vpn", true));
    }
}
