package com.limelight.computers;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.limelight.computers.model.HostConnectionState.Reachability;
import com.limelight.computers.model.HostEndpoint;
import com.limelight.computers.model.HostId;
import com.limelight.computers.model.HostRuntimeSnapshot;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Reproduce loss and recovery on the actual service without changing system connectivity. */
@RunWith(AndroidJUnit4.class)
public final class HostRecoveryTest {
    @Test public void activeProbeCanBeReplacedAndOfflineHostRecoversWithoutRebinding() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ArrayBlockingQueue<ComputerManagerService.ComputerManagerBinder> binders = new ArrayBlockingQueue<>(1);
        ServiceConnection binding = new ServiceConnection() {
            public void onServiceConnected(ComponentName name, IBinder binder) {
                binders.offer((ComputerManagerService.ComputerManagerBinder) binder);
            }
            public void onServiceDisconnected(ComponentName name) {}
        };
        assertTrue(context.bindService(new Intent(context, ComputerManagerService.class),
                binding, Context.BIND_AUTO_CREATE));
        ExecutorService workers = Executors.newCachedThreadPool();
        try (ServerSocket server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))) {
            ComputerManagerService.ComputerManagerBinder binder = binders.poll(5, TimeUnit.SECONDS);
            assertNotNull(binder);
            assertTrue(binder.waitForReady());
            HostId id = HostId.of(UUID.randomUUID().toString());
            AtomicBoolean offline = new AtomicBoolean();
            AtomicBoolean stall = new AtomicBoolean();
            CountDownLatch blocked = new CountDownLatch(1);
            CountDownLatch closed = new CountDownLatch(1);
            workers.execute(() -> {
                while (!server.isClosed()) {
                    try {
                        Socket socket = server.accept();
                        workers.execute(() -> {
                            try (Socket client = socket) {
                                client.setSoTimeout(9000);
                                BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream()));
                                String line;
                                while ((line = reader.readLine()) != null && !line.isEmpty()) { }
                                if (stall.compareAndSet(true, false)) {
                                    blocked.countDown();
                                    if (reader.read() == -1) closed.countDown();
                                    return;
                                }
                                if (offline.get()) return;
                                byte[] body = ("<root status_code=\"200\"><hostname>Loopback</hostname>" +
                                        "<appversion>7.1.431</appversion><uniqueid>" + id.getValue() +
                                        "</uniqueid><PairStatus>0</PairStatus><HttpsPort>47984</HttpsPort>" +
                                        "<state>SUNSHINE_SERVER_FREE</state></root>").getBytes(StandardCharsets.UTF_8);
                                OutputStream out = client.getOutputStream();
                                out.write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: " +
                                        body.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                                out.write(body);
                                out.flush();
                            } catch (SocketException reset) {
                                if (blocked.getCount() == 0) closed.countDown();
                            } catch (IOException ignored) { }
                        });
                    } catch (IOException stopped) { return; }
                }
            });
            try {
                assertTrue(binder.addHostBlocking(new HostEndpoint(HostEndpoint.Kind.MANUAL,
                        "127.0.0.1", server.getLocalPort())));
                try (ComputerManagerService.HostPollingSubscription subscription =
                             binder.startPolling(snapshot -> {})) {
                    stall.set(true);
                    assertTrue(blocked.await(5, TimeUnit.SECONDS));
                    long start = SystemClock.elapsedRealtime();
                    binder.refreshHosts();
                    assertTrue("Refresh blocked on previous I/O", SystemClock.elapsedRealtime() - start < 1000);
                    assertTrue("Old transport was not closed", closed.await(3, TimeUnit.SECONDS));
                    awaitState(binder, id, Reachability.ONLINE, 4000);
                    offline.set(true);
                    awaitState(binder, id, Reachability.OFFLINE, 7000);
                    offline.set(false);
                    awaitState(binder, id, Reachability.ONLINE, 4000);
                }
            } finally {
                if (binder.getHost(id) != null) binder.removeHost(id);
            }
        } finally {
            workers.shutdownNow();
            context.unbindService(binding);
        }
    }

    private static void awaitState(ComputerManagerService.ComputerManagerBinder binder, HostId id,
            Reachability state, long timeout) {
        long start = SystemClock.elapsedRealtime();
        do {
            HostRuntimeSnapshot snapshot = binder.getHost(id);
            if (snapshot != null && snapshot.getConnectionState().getReachability() == state) {
                System.out.println("Host reached " + state + " in " + (SystemClock.elapsedRealtime() - start) + " ms");
                return;
            }
            SystemClock.sleep(40);
        } while (SystemClock.elapsedRealtime() - start < timeout);
        fail("No transition to " + state);
    }
}
