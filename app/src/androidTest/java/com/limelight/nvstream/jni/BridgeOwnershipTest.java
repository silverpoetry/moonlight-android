package com.limelight.nvstream.jni;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.limelight.nvstream.NvConnectionListener;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

@RunWith(AndroidJUnit4.class)
public final class BridgeOwnershipTest {
    @Test
    public void delayedDisconnectCannotTerminateTheNextAttempt() {
        List<Integer> events = new ArrayList<>();
        NvConnectionListener listener = (NvConnectionListener) Proxy.newProxyInstance(
                NvConnectionListener.class.getClassLoader(),
                new Class<?>[] {NvConnectionListener.class},
                (receiver, method, args) -> {
                    if ("connectionTerminated".equals(method.getName())) {
                        events.add((Integer) args[0]);
                    }
                    return null;
                });
        try {
            long first = MoonBridge.setupBridge(null, null, listener);
            MoonBridge.cleanupBridge();
            MoonBridge.bridgeClConnectionTerminated(first, 77);
            // Reusing the same listener must not make the old attempt valid again.
            long second = MoonBridge.setupBridge(null, null, listener);
            assertNotEquals(first, second);
            MoonBridge.bridgeClConnectionTerminated(first, 101);
            MoonBridge.bridgeClConnectionTerminated(second, 202);
            MoonBridge.cleanupBridge();
            MoonBridge.bridgeClConnectionTerminated(second, 303);
            assertEquals(Arrays.asList(202), events);
        } finally {
            MoonBridge.cleanupBridge();
        }
    }
}
