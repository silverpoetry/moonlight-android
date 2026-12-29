package com.limelight.computers;

import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import com.limelight.LimeLog;
import com.limelight.binding.PlatformBinding;
import com.limelight.computers.discovery.AndroidMdnsDiscoverySource;
import com.limelight.computers.discovery.HostDiscoveryCandidate;
import com.limelight.computers.discovery.HostDiscoverySource;
import com.limelight.computers.http.android.AndroidNvHttpClientFactory;
import com.limelight.computers.model.HostConnectionState;
import com.limelight.computers.model.HostEndpoint;
import com.limelight.computers.model.HostId;
import com.limelight.computers.model.HostRuntimeMergePolicy;
import com.limelight.computers.model.HostRuntimeObservation;
import com.limelight.computers.model.HostRuntimeSnapshot;
import com.limelight.computers.model.PersistedHost;
import com.limelight.computers.reachability.HostReachabilityCoordinator;
import com.limelight.computers.reachability.HostReachabilityPlan;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.utils.CacheHelper;
import com.limelight.utils.NetHelper;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

import org.xmlpull.v1.XmlPullParserException;

public class ComputerManagerService extends Service {
    private static final int SERVERINFO_POLLING_PERIOD_MS = 1500;
    private static final int APPLIST_POLLING_PERIOD_MS = 30000;
    private static final int APPLIST_FAILED_POLLING_RETRY_MS = 2000;
    private static final int MDNS_QUERY_PERIOD_MS = 1000;
    private static final int FAILED_POLL_RETRY_MS = 500;
    private static final int EMPTY_LIST_THRESHOLD = 3;
    private static final int POLL_DATA_TTL_MS = 5000;
    private static final int ENDPOINT_PROBE_THREADS = 8;
    private static final int ENDPOINT_PROBE_QUEUE_CAPACITY = 32;
    private static final AtomicInteger endpointProbeThreadId =
            new AtomicInteger();

    private final ComputerManagerBinder binder = new ComputerManagerBinder();

    private HostRepository hostRepository;
    private HostRepositoryLeaseManager repositoryLeases;

    private IdentityManager idManager;
    // Lock order for host state is networkLock -> stateLock -> hostSlots.
    // Code holding hostSlots must never acquire either slot lock.
    private final List<HostRuntimeSlot> hostSlots = new ArrayList<>();
    private final Object pollingLifecycleLock = new Object();
    private final HostPollingOwnership<ComputerManagerListener>
            pollingOwnership = new HostPollingOwnership<>();
    private final InFlightOperationTracker activePolls =
            new InFlightOperationTracker();
    private final HostAdmissionGate hostAdmissionGate =
            new HostAdmissionGate();
    private volatile boolean pollingActive;
    private volatile boolean serviceDestroyed;
    private final Lock defaultNetworkLock = new ReentrantLock();

    private ConnectivityManager.NetworkCallback networkCallback;

    private HostDiscoverySource discoverySource;
    private ExecutorService endpointProbeExecutor;
    private HostReachabilityCoordinator reachabilityCoordinator;

    private boolean runPoll(
            HostRuntimeSlot slot,
            int offlineCount) throws InterruptedException {
        HostRepositoryLeaseManager.Lease repositoryLease =
                acquireRepositoryLease();
        if (repositoryLease == null) {
            return false;
        }

        try (InFlightOperationTracker.Lease ignoredOperation =
                        activePolls.begin();
                HostRepositoryLeaseManager.Lease ignoredRepository =
                        repositoryLease) {
            HostRuntimeSnapshot source;
            synchronized (slot.stateLock) {
                if (!isPollingThreadCurrent(slot, Thread.currentThread())) {
                    return false;
                }
                source = slot.snapshot;
            }

            HostRuntimeObservation observation = pollRuntimeHost(
                    source,
                    false);
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            if (observation == null && offlineCount == 0 &&
                    source.getConnectionState().getReachability() != HostConnectionState.Reachability.OFFLINE) {
                // Preserve the last published state during the retry window.
                return false;
            }

            HostRuntimeSnapshot published;
            synchronized (slot.stateLock) {
                if (!isPollingThreadCurrent(slot, Thread.currentThread())) {
                    return false;
                }
                HostRuntimeSnapshot current = slot.snapshot;
                if (observation != null) {
                    if (hostRepository.findHost(
                            current.getRecord().getIdentity().getId()) == null) {
                        return false;
                    }
                    published = HostRuntimeMergePolicy.merge(
                            current,
                            observation);
                    persistHostMetadata(published);
                    slot.lastSuccessfulPollMs = SystemClock.elapsedRealtime();
                }
                else {
                    published = current.withReachability(
                            HostConnectionState.Reachability.OFFLINE);
                }
                slot.snapshot = published;
            }

            if (isPollingThreadCurrent(slot, Thread.currentThread()) && published == slot.snapshot) {
                ApplistPoller apps = slot.appPoller;
                if (apps != null && apps.canFetchApps(published) && !apps.canFetchApps(source)) {
                    apps.pollNow();
                }
                notifyComputerUpdated(published);
            }
            return true;
        }
    }

    private HostRuntimeSnapshot runNewComputerPoll(
            HostRuntimeSnapshot source,
            HostRuntimeSlot expectedExistingSlot)
            throws InterruptedException {
        HostRepositoryLeaseManager.Lease repositoryLease =
                acquireRepositoryLease();
        if (repositoryLease == null) {
            return null;
        }
        try (InFlightOperationTracker.Lease ignoredOperation =
                        activePolls.begin();
                HostRepositoryLeaseManager.Lease ignoredRepository =
                        repositoryLease) {
            PersistedHost persistedHost = hostRepository.findHost(
                    source.getRecord().getIdentity().getId());
            boolean newHost = persistedHost == null;
            HostRuntimeSnapshot pollSource = source;
            if (expectedExistingSlot == null && persistedHost != null) {
                pollSource = HostRuntimeMergePolicy
                        .rebaseOnPersistedHost(source, persistedHost);
            }
            HostRuntimeObservation observation = pollRuntimeHost(
                    pollSource,
                    newHost);
            if (observation == null) {
                return null;
            }
            HostRuntimeSnapshot published;
            if (expectedExistingSlot == null) {
                published = HostRuntimeMergePolicy.merge(
                        pollSource,
                        observation);
                persistHostMetadata(published);
            }
            else {
                synchronized (expectedExistingSlot.stateLock) {
                    if (!isRegistered(expectedExistingSlot)) {
                        return null;
                    }
                    published = HostRuntimeMergePolicy.merge(
                            expectedExistingSlot.snapshot,
                            observation);
                    persistHostMetadata(published);
                    expectedExistingSlot.snapshot = published;
                }
            }
            if (expectedExistingSlot != null) notifyComputerUpdated(published);
            return published;
        }
    }

    private void persistHostMetadata(HostRuntimeSnapshot snapshot) {
        if (!hostRepository.updateHostMetadata(snapshot.getRecord())) {
            throw new IllegalStateException(
                    "Unable to persist host metadata");
        }
    }

    private Thread createPollingThread(final HostRuntimeSlot slot) {
        Thread t = new Thread() {
            @Override
            public void run() {

                int offlineCount = 0;
                while (!isInterrupted() && pollingActive && slot.thread == this) {
                    try {
                        // Serialize reachability probes with credential-aware admission.
                        slot.networkLock.lockInterruptibly();
                        try {
                            // A network switch may have invalidated this worker while waiting.
                            if (!isPollingThreadCurrent(slot, this)) {
                                break;
                            }
                            // Check if this poll has modified the details
                            if (!runPoll(slot, offlineCount)) {
                                LimeLog.warning("Host is offline (attempt " + offlineCount + ")");
                                offlineCount++;
                            } else {
                                offlineCount = 0;
                            }
                        }
                        finally {
                            slot.networkLock.unlock();
                        }

                        // Wait until the next polling interval
                        Thread.sleep(offlineCount == 0 ? SERVERINFO_POLLING_PERIOD_MS : FAILED_POLL_RETRY_MS);
                    } catch (InterruptedException e) {
                        break;
                    } catch (RuntimeException error) {
                        // A broken metadata response or listener must not permanently
                        // remove this host's only polling worker.
                        LimeLog.warning("Host poll failed, retrying", error);
                        try {
                            Thread.sleep(SERVERINFO_POLLING_PERIOD_MS);
                        } catch (InterruptedException interrupted) {
                            break;
                        }
                    }
                }
            }
        };
        t.setName("Host polling");
        return t;
    }

    public class ComputerManagerBinder extends Binder {
        /**
         * Pins the repository for one pairing transaction. The returned
         * session must be closed after the remote pair/persist boundary.
         */
        public HostCredentialWriteSession openHostCredentialWriteSession(
                HostId hostId) {
            HostRepositoryLeaseManager.Lease repositoryLease =
                    acquireRepositoryLease();
            return repositoryLease == null ? null :
                    new HostCredentialWriteSession(hostId, repositoryLease);
        }

        public HostPollingSubscription startPolling(
                ComputerManagerListener listener) {
            HostPollingOwnership.Token ownerToken;
            synchronized (pollingLifecycleLock) {
                if (serviceDestroyed) {
                    throw new IllegalStateException(
                            "Computer manager service is destroyed");
                }
                ownerToken = pollingOwnership.replace(listener);
                if (!pollingActive) {
                    try {
                        discoverySource.start(MDNS_QUERY_PERIOD_MS);
                        pollingActive = true;
                    }
                    catch (RuntimeException | Error error) {
                        pollingOwnership.release(ownerToken);
                        throw error;
                    }
                }
            }

            try {
                initializePolling(ownerToken);
                return new HostPollingSubscription(ownerToken);
            }
            catch (RuntimeException | Error error) {
                stopPolling(ownerToken);
                throw error;
            }
        }

        public boolean waitForReady() {
            try {
                discoverySource.awaitReady();
                return true;
            }
            catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                return false;
            }
            catch (IllegalStateException error) {
                // Service destruction closes the discovery source and wakes
                // any client still waiting for its binding.
                return false;
            }
        }

        public void waitForPollingStopped() {
            try {
                activePolls.awaitIdle();
            }
            catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        }

        public boolean addHostBlocking(HostEndpoint endpoint)
                throws InterruptedException {
            return ComputerManagerService.this.addHostBlocking(endpoint);
        }

        public void removeHost(HostId hostId) {
            ComputerManagerService.this.removeHost(hostId);
        }

        public String getUniqueId() {
            return idManager.getUniqueId();
        }

        /** Read-only. Does not take ownership of the launcher's polling subscription. */
        public HostRuntimeSnapshot probeHostForRecovery(HostId hostId) throws InterruptedException {
            return probeHostForRecovery(hostId, null);
        }

        public HostRuntimeSnapshot probeHostForRecovery(HostId hostId, Network route) throws InterruptedException {
            HostRuntimeSlot slot = findHostSlot(hostId.getValue());
            if (slot == null || !slot.networkLock.tryLock(1, TimeUnit.SECONDS)) return null;
            try {
                if (!isRegistered(slot)) return null;
                HostRuntimeSnapshot source = slot.snapshot;
                HostRuntimeObservation result = pollRuntimeHost(source, false, route);
                if (result == null || !isRegistered(slot)) return null;
                return HostRuntimeMergePolicy.merge(slot.snapshot, result);
            } finally {
                slot.networkLock.unlock();
            }
        }

        public HostRuntimeSnapshot getHost(HostId hostId) {
            HostId checkedHostId = Objects.requireNonNull(
                    hostId,
                    "hostId");
            HostRuntimeSlot match = null;
            synchronized (hostSlots) {
                for (HostRuntimeSlot slot : hostSlots) {
                    if (checkedHostId.equals(slot.snapshot.getRecord()
                            .getIdentity().getId())) {
                        match = slot;
                        break;
                    }
                }
            }
            if (match == null) {
                return null;
            }
            synchronized (match.stateLock) {
                return match.snapshot;
            }
        }

        public HostRuntimeSnapshot getHostByName(String name) {
            HostRuntimeSlot match = null;
            synchronized (hostSlots) {
                for (HostRuntimeSlot slot : hostSlots) {
                    if (Objects.equals(
                            name,
                            slot.snapshot.getRecord().getIdentity()
                                    .getAdvertisedName())) {
                        match = slot;
                        break;
                    }
                }
            }
            if (match == null) {
                return null;
            }
            synchronized (match.stateLock) {
                return match.snapshot;
            }
        }

        public int getHostCount() {
            synchronized (hostSlots) {
                return hostSlots.size();
            }
        }

        public void invalidateHostState(HostId hostId) {
            HostRuntimeSlot slot = findHostSlot(hostId.getValue());
            if (slot != null) {
                restartPoll(slot, HostConnectionState.Reachability.UNKNOWN);
            }
        }

        public void refreshHosts() {
            updateAllHostStates(HostConnectionState.Reachability.UNKNOWN);
        }
    }

    private void initializePolling(
            HostPollingOwnership.Token ownerToken) {
        List<HostRuntimeSlot> slots;
        synchronized (hostSlots) {
            slots = new ArrayList<>(hostSlots);
        }
        for (HostRuntimeSlot slot : slots) {
            HostRuntimeSnapshot initialSnapshot;
            synchronized (slot.stateLock) {
                if (SystemClock.elapsedRealtime() -
                        slot.lastSuccessfulPollMs > POLL_DATA_TTL_MS) {
                    LimeLog.info("Timing out stale host state");
                    slot.snapshot = slot.snapshot.withReachability(
                            HostConnectionState.Reachability.UNKNOWN);
                }
                initialSnapshot = slot.snapshot;
            }

            notifyComputerUpdated(ownerToken, initialSnapshot);

            synchronized (hostSlots) {
                // This slot or owner may have changed during its callback.
                if (pollingOwnership.owns(ownerToken) &&
                        hostSlots.contains(slot) &&
                        slot.thread == null) {
                    slot.thread = createPollingThread(slot);
                    slot.thread.start();
                }
            }
        }
    }

    public final class HostPollingSubscription implements AutoCloseable {
        private final HostPollingOwnership.Token ownerToken;
        private ApplistPoller appListPoller;
        private boolean closed;

        private HostPollingSubscription(
                HostPollingOwnership.Token ownerToken) {
            this.ownerToken = ownerToken;
        }

        /**
         * Creates the optional app-list worker as a child of this host
         * subscription. Closing the parent always closes the child first.
         */
        public synchronized ApplistPoller startAppListPolling(
                HostId hostId) {
            if (closed) {
                throw new IllegalStateException(
                        "Host polling subscription is closed");
            }
            if (appListPoller != null) {
                throw new IllegalStateException(
                        "App-list polling is already active");
            }
            synchronized (pollingLifecycleLock) {
                if (!pollingOwnership.owns(ownerToken)) {
                    return null;
                }
                ApplistPoller poller = new ApplistPoller(hostId);
                appListPoller = poller;
                HostRuntimeSlot slot = poller.getHostSlot();
                if (slot != null) slot.appPoller = poller;
                poller.start();
                return poller;
            }
        }

        @Override
        public synchronized void close() {
            if (closed) {
                return;
            }
            closed = true;
            if (appListPoller != null) {
                appListPoller.stop();
                appListPoller = null;
            }
            stopPolling(ownerToken);
        }
    }

    private void stopPolling(HostPollingOwnership.Token ownerToken) {
        synchronized (pollingLifecycleLock) {
            if (!pollingOwnership.release(ownerToken)) {
                return;
            }
            stopPollingInfrastructure();
        }
    }

    private void stopPollingInfrastructure() {
        pollingActive = false;
        synchronized (hostSlots) {
            for (HostRuntimeSlot slot : hostSlots) {
                if (slot.thread != null) {
                    slot.thread.interrupt();
                    slot.thread = null;
                }
            }
        }
        try {
            discoverySource.stop();
        }
        catch (RuntimeException error) {
            LimeLog.warning("Unable to stop host discovery cleanly");
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        stopAllPolling();

        return false;
    }

    private void stopAllPolling() {
        synchronized (pollingLifecycleLock) {
            pollingOwnership.clear();
            stopPollingInfrastructure();
        }
    }

    /**
     * Performs one synchronous non-VPN network snapshot for native STUN.
     * The callback API cannot provide the required point-in-time enumeration.
     */
    @SuppressWarnings("deprecation")
    private void populateExternalAddress(ComputerDetails details) {
        boolean boundToNetwork = false;
        boolean activeNetworkIsVpn = NetHelper.isActiveNetworkVpn(this);
        ConnectivityManager connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);

        if (activeNetworkIsVpn) {
            defaultNetworkLock.lock();
        }

        try {
            // When a VPN is active, bind STUN to a non-VPN network or skip it.
            if (activeNetworkIsVpn) {
                Network[] networks = connMgr.getAllNetworks();
                for (Network net : networks) {
                    NetworkCapabilities netCaps =
                            connMgr.getNetworkCapabilities(net);
                    if (netCaps != null &&
                            !netCaps.hasTransport(
                                    NetworkCapabilities.TRANSPORT_CELLULAR) &&
                            !netCaps.hasTransport(
                                    NetworkCapabilities.TRANSPORT_VPN)) {
                        if (connMgr.bindProcessToNetwork(net)) {
                            boundToNetwork = true;
                            break;
                        }
                    }
                }
            }

            if (!activeNetworkIsVpn || boundToNetwork) {
                String resolvedAddress =
                        NvConnection.findExternalAddressForMdns(
                                "stun.moonlight-stream.org",
                                3478);
                if (resolvedAddress != null) {
                    details.remoteAddress =
                            new ComputerDetails.AddressTuple(
                                    resolvedAddress,
                                    details.guessExternalPort());
                }
            }
        }
        finally {
            if (boundToNetwork) {
                connMgr.bindProcessToNetwork(null);
            }
            if (activeNetworkIsVpn) {
                defaultNetworkLock.unlock();
            }
        }
    }

    private void handleDiscoveredHost(HostDiscoveryCandidate candidate) {
        ComputerDetails details = new ComputerDetails();
        HostEndpoint localIpv4 = candidate.getEndpoint(
                HostEndpoint.Kind.LOCAL_IPV4);
        if (localIpv4 != null) {
            details.localAddress = new ComputerDetails.AddressTuple(
                    localIpv4.getAddress(),
                    localIpv4.getPort());
            populateExternalAddress(details);
        }
        HostEndpoint localIpv6 = candidate.getEndpoint(
                HostEndpoint.Kind.LOCAL_IPV6);
        if (localIpv6 != null) {
            details.ipv6Address = new ComputerDetails.AddressTuple(
                    localIpv6.getAddress(),
                    localIpv6.getPort());
        }

        try {
            if (!addComputerBlocking(details)) {
                LimeLog.warning("Auto-discovered host failed to respond");
            }
        }
        catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    public final class HostCredentialWriteSession implements AutoCloseable {
        private final Object stateLock = new Object();
        private final HostId hostId;
        private HostRepositoryLeaseManager.Lease repositoryLease;

        private HostCredentialWriteSession(
                HostId hostId,
                HostRepositoryLeaseManager.Lease repositoryLease) {
            this.hostId = Objects.requireNonNull(
                    hostId,
                    "hostId");
            this.repositoryLease = Objects.requireNonNull(
                    repositoryLease,
                    "repositoryLease");
        }

        public boolean updatePinnedCertificate(
                X509Certificate certificate) {
            synchronized (stateLock) {
                if (repositoryLease == null) {
                    return false;
                }
                HostRuntimeSlot match = null;
                synchronized (hostSlots) {
                    for (HostRuntimeSlot slot : hostSlots) {
                        if (!hostId.equals(slot.snapshot.getRecord()
                                .getIdentity().getId())) {
                            continue;
                        }
                        match = slot;
                        break;
                    }
                }
                if (match == null) {
                    return false;
                }
                synchronized (match.stateLock) {
                    if (!isRegistered(match)) {
                        return false;
                    }
                    HostId persistedHostId = match.snapshot.getRecord()
                            .getIdentity().getId();
                    hostRepository.updatePinnedCertificate(
                            persistedHostId,
                            certificate);
                    match.snapshot = match.snapshot
                            .withPinnedCertificate(certificate);
                    return true;
                }
            }
        }

        @Override
        public void close() {
            synchronized (stateLock) {
                if (repositoryLease == null) {
                    return;
                }
                repositoryLease.close();
                repositoryLease = null;
            }
        }
    }

    private boolean isRegistered(HostRuntimeSlot slot) {
        synchronized (hostSlots) {
            return hostSlots.contains(slot);
        }
    }

    private HostRuntimeSlot findHostSlot(String uuid) {
        if (uuid == null) {
            return null;
        }
        synchronized (hostSlots) {
            for (HostRuntimeSlot slot : hostSlots) {
                if (sameHostIdentity(
                        uuid,
                        slot.snapshot.getRecord()
                                .getIdentity().getId().getValue())) {
                    return slot;
                }
            }
        }
        return null;
    }

    private boolean isPollingThreadCurrent(
            HostRuntimeSlot slot,
            Thread worker) {
        return pollingActive &&
                slot.thread == worker &&
                isRegistered(slot);
    }

    private void notifyComputerUpdated(HostRuntimeSnapshot snapshot) {
        ComputerManagerListener currentListener =
                pollingOwnership.getListener();
        if (currentListener != null) {
            currentListener.notifyComputerUpdated(snapshot);
        }
    }

    private void notifyComputerUpdated(
            HostPollingOwnership.Token ownerToken,
            HostRuntimeSnapshot snapshot) {
        ComputerManagerListener currentListener =
                pollingOwnership.getListener(ownerToken);
        if (currentListener != null) {
            currentListener.notifyComputerUpdated(snapshot);
        }
    }

    private void addHostSlot(HostRuntimeSnapshot snapshot) {
        HostRuntimeSlot slot = null;
        Thread threadToStart = null;
        boolean created = false;
        synchronized (hostSlots) {
            for (HostRuntimeSlot candidate : hostSlots) {
                // Check if this is the same computer
                if (candidate.snapshot.getRecord().getIdentity().getId()
                        .equals(snapshot.getRecord().getIdentity().getId())) {
                    slot = candidate;
                    break;
                }
            }

            if (slot == null) {
                slot = new HostRuntimeSlot(snapshot, null);
                hostSlots.add(slot);
                created = true;
            }
        }

        if (!created) {
            synchronized (slot.stateLock) {
                if (!isRegistered(slot)) {
                    return;
                }
                HostRuntimeSnapshot current = slot.snapshot;
                slot.snapshot = new HostRuntimeSnapshot(
                        new PersistedHost(
                                snapshot.getRecord(),
                                current.getPersistedHost()
                                        .getPinnedCertificate()),
                        snapshot.getConnectionState(),
                        current.getRawAppList(),
                        snapshot.isNvidiaServer());
            }
        }

        synchronized (hostSlots) {
            if (pollingActive &&
                    hostSlots.contains(slot) &&
                    slot.thread == null) {
                slot.thread = createPollingThread(slot);
                threadToStart = slot.thread;
            }
        }
        if (threadToStart != null) {
            threadToStart.start();
        }
    }

    private boolean addHostBlocking(HostEndpoint endpoint)
            throws InterruptedException {
        HostEndpoint checkedEndpoint = Objects.requireNonNull(
                endpoint,
                "endpoint");
        ComputerDetails candidate = new ComputerDetails();
        ComputerDetails.AddressTuple address =
                new ComputerDetails.AddressTuple(
                        checkedEndpoint.getAddress(),
                        checkedEndpoint.getPort());
        switch (checkedEndpoint.getKind()) {
            case LOCAL_IPV4:
                candidate.localAddress = address;
                break;
            case LOCAL_IPV6:
                candidate.ipv6Address = address;
                break;
            case REMOTE:
                candidate.remoteAddress = address;
                break;
            case MANUAL:
                candidate.manualAddress = address;
                break;
            default:
                throw new AssertionError("Unhandled endpoint kind");
        }
        return addComputerBlocking(candidate);
    }

    private boolean addComputerBlocking(ComputerDetails candidate)
            throws InterruptedException {
        Objects.requireNonNull(candidate, "candidate");
        HostAdmissionGate.Lease admission;
        try {
            admission = hostAdmissionGate.acquire();
        }
        catch (IllegalStateException error) {
            // Service teardown closes the admission owner before disposing its
            // discovery and repository dependencies.
            return false;
        }
        try (HostAdmissionGate.Lease ignoredAdmission = admission;
                InFlightOperationTracker.Lease ignoredOperation =
                        activePolls.begin()) {
            if (serviceDestroyed) {
                return false;
            }
            return addComputerSerialized(candidate);
        }
    }

    private boolean addComputerSerialized(ComputerDetails candidate)
            throws InterruptedException {
        // The first probe resolves stable identity without persisting anything;
        // no pinned certificate is available at this boundary yet.
        if (!pollComputer(candidate)) {
            return false;
        }

        HostRuntimeSnapshot candidateSnapshot;
        HostRuntimeObservation candidateObservation;
        try {
            candidateSnapshot =
                    LegacyHostRuntimeAdapter.fromComputerDetails(
                            candidate,
                            null);
            candidateObservation =
                    LegacyHostRuntimeAdapter.toObservation(candidate);
        }
        catch (IllegalArgumentException error) {
            LimeLog.warning("Host returned invalid runtime state");
            return false;
        }

        HostRuntimeSlot match = findHostSlot(candidate.uuid);
        if (match == null) {
            return finishComputerAdmission(
                    candidateSnapshot,
                    null);
        }

        // Once identity is known, serialize with existing server-info probes.
        HostRuntimeSlot lockedSlot = match;
        lockedSlot.networkLock.lockInterruptibly();
        try {
            HostRuntimeSnapshot seed;
            HostRuntimeSlot expectedExistingSlot;
            synchronized (lockedSlot.stateLock) {
                if (!isRegistered(lockedSlot)) {
                    return false;
                }
                seed = HostRuntimeMergePolicy.merge(
                        lockedSlot.snapshot,
                        candidateObservation);
                expectedExistingSlot = lockedSlot;
            }
            return finishComputerAdmission(
                    seed,
                    expectedExistingSlot);
        }
        finally {
            lockedSlot.networkLock.unlock();
        }
    }

    private boolean finishComputerAdmission(
            HostRuntimeSnapshot seed,
            HostRuntimeSlot expectedExistingSlot)
            throws InterruptedException {
        // Probe again with the pinned certificate, if one was found, to obtain
        // authoritative pairing state before committing the host record.
        HostRuntimeSnapshot admitted = runNewComputerPoll(
                seed,
                expectedExistingSlot);
        if (admitted == null || admitted.getConnectionState()
                .getReachability() !=
                HostConnectionState.Reachability.ONLINE) {
            return false;
        }

        LimeLog.info("Host admission completed");
        if (expectedExistingSlot == null) {
            addHostSlot(admitted);
            notifyComputerUpdated(admitted);
        }
        return true;
    }

    private void removeHost(HostId hostId) {
        HostId checkedHostId = Objects.requireNonNull(hostId, "hostId");
        HostRepositoryLeaseManager.Lease repositoryLease =
                acquireRepositoryLease();
        if (repositoryLease == null) {
            return;
        }

        try (HostRepositoryLeaseManager.Lease ignored = repositoryLease) {
            HostRuntimeSlot removed = null;
            synchronized (hostSlots) {
                Iterator<HostRuntimeSlot> iterator =
                        hostSlots.iterator();
                while (iterator.hasNext()) {
                    HostRuntimeSlot slot = iterator.next();
                    if (checkedHostId.equals(slot.snapshot.getRecord()
                            .getIdentity().getId())) {
                        if (slot.thread != null) {
                            slot.thread.interrupt();
                            slot.thread = null;
                        }
                        iterator.remove();
                        removed = slot;
                        break;
                    }
                }
            }

            if (removed == null) {
                hostRepository.deleteHost(checkedHostId);
                return;
            }
            // A poll already committing wins before this delete. A poll that
            // completes later observes that the slot is no longer registered.
            synchronized (removed.stateLock) {
                hostRepository.deleteHost(removed.snapshot.getRecord()
                        .getIdentity().getId());
            }
        }
    }

    private HostRepositoryLeaseManager.Lease acquireRepositoryLease() {
        HostRepositoryLeaseManager leases = repositoryLeases;
        return leases == null ? null : leases.tryAcquire();
    }

    private ComputerDetails tryPollIp(EndpointProbeBatch details, ComputerDetails.AddressTuple address,
            EndpointProbeBatch batch) {
        try {
            // If the current address's port number matches the active address's port number, we can also assume
            // the HTTPS port will also match. This assumption is currently safe because Sunshine sets all ports
            // as offsets from the base HTTP port and doesn't allow custom HttpsPort responses for WAN vs LAN.
            boolean portMatchesActiveAddress = details.state == ComputerDetails.State.ONLINE &&
                    details.activeAddress != null && address.port == details.activeAddress.port;

            NvHTTP http = new NvHTTP(address, portMatchesActiveAddress ? details.httpsPort : 0, idManager.getUniqueId(), details.serverCert,
                    PlatformBinding.getCryptoProvider(ComputerManagerService.this));
            if (!batch.register(http)) {
                return null;
            }

            // If this PC is currently online at this address, extend the timeouts to allow more time for the PC to respond.
            boolean isLikelyOnline = details.state == ComputerDetails.State.ONLINE && address.equals(details.activeAddress);

            http.useRoute(batch.route);
            ComputerDetails newDetails = batch.route == null ? http.getComputerDetails(isLikelyOnline)
                    : http.probePairedHost();

            // Check if this is the PC we expected
            if (newDetails.uuid == null) {
                LimeLog.severe("Polling returned no UUID!");
                return null;
            }
            // details.uuid can be null on initial PC add
            else if (details.uuid != null &&
                    !sameHostIdentity(
                            details.uuid,
                            newDetails.uuid)) {
                // We got the wrong PC!
                LimeLog.info("Polling returned the wrong PC!");
                return null;
            }

            return newDetails;
        } catch (XmlPullParserException e) {
            LimeLog.warning("Host poll returned invalid server information");
            return null;
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean sameHostIdentity(
            String expected,
            String actual) {
        try {
            return HostId.of(expected).equals(HostId.of(actual));
        }
        catch (IllegalArgumentException error) {
            // Preserve exact matching for malformed identifiers already in a
            // legacy database without allowing them to match another host.
            return Objects.equals(expected, actual);
        }
    }

    private HostReachabilityCoordinator.Result<ComputerDetails>
            parallelPollPcWithEndpoint(ComputerDetails details)
            throws InterruptedException {
        return parallelPollPcWithEndpoint(details, null);
    }

    private HostReachabilityCoordinator.Result<ComputerDetails>
            parallelPollPcWithEndpoint(ComputerDetails details, Network route)
            throws InterruptedException {
        HostReachabilityPlan plan = HostReachabilityPlan.create(
                toHostEndpoint(
                        HostEndpoint.Kind.LOCAL_IPV4,
                        details.localAddress),
                toHostEndpoint(
                        HostEndpoint.Kind.MANUAL,
                        details.manualAddress),
                toHostEndpoint(
                        HostEndpoint.Kind.REMOTE,
                        details.remoteAddress),
                toHostEndpoint(
                        HostEndpoint.Kind.LOCAL_IPV6,
                        details.ipv6Address));
        return reachabilityCoordinator.probe(plan, new EndpointProbeBatch(details, route));
    }

    private final class EndpointProbeBatch implements HostReachabilityCoordinator.Probe<ComputerDetails> {
        private final String uuid;
        private final ComputerDetails.State state;
        private final ComputerDetails.AddressTuple activeAddress;
        private final int httpsPort;
        private final X509Certificate serverCert;
        private final List<NvHTTP> requests = new ArrayList<>();
        private boolean canceled;

        private final Network route;

        private EndpointProbeBatch(ComputerDetails details, Network route) {
            this.route = route;
            uuid = details.uuid;
            state = details.state;
            activeAddress = details.activeAddress;
            httpsPort = details.httpsPort;
            serverCert = details.serverCert;
        }

        private synchronized boolean register(NvHTTP http) {
            if (canceled) {
                return false;
            }
            http.trackPendingRequests();
            requests.add(http);
            return true;
        }

        @Override
        public ComputerDetails probe(HostEndpoint endpoint) {
            ComputerDetails.AddressTuple address = new ComputerDetails.AddressTuple(
                    endpoint.getAddress(), endpoint.getPort());
            ComputerDetails returnedDetails = tryPollIp(this, address, this);
            if (returnedDetails != null) {
                returnedDetails.activeAddress = address;
            }
            return returnedDetails;
        }

        @Override
        public synchronized void cancel() {
            canceled = true;
            for (NvHTTP http : requests) {
                http.cancelPendingRequests();
            }
            requests.clear();
        }
    }

    private ComputerDetails parallelPollPc(ComputerDetails details)
            throws InterruptedException {
        HostReachabilityCoordinator.Result<ComputerDetails> result =
                parallelPollPcWithEndpoint(details);
        return result == null ? null : result.getValue();
    }

    private static HostEndpoint toHostEndpoint(
            HostEndpoint.Kind kind,
            ComputerDetails.AddressTuple address) {
        if (address == null) {
            return null;
        }
        try {
            return new HostEndpoint(
                    kind,
                    address.address,
                    address.port);
        }
        catch (IllegalArgumentException error) {
            return null;
        }
    }

    private boolean pollComputer(ComputerDetails details) throws InterruptedException {
        // Poll all addresses in parallel to speed up the process
        LimeLog.info("Starting host reachability poll");
        ComputerDetails polledDetails = parallelPollPc(details);
        LimeLog.info("Host reachability poll completed: " +
                (polledDetails == null ? "offline" : "online"));

        if (polledDetails != null) {
            LegacyComputerDetailsMergePolicy.mergeObservation(
                    details,
                    polledDetails);
            return true;
        }
        else {
            return false;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        endpointProbeExecutor = createEndpointProbeExecutor();
        reachabilityCoordinator = new HostReachabilityCoordinator(
                endpointProbeExecutor);
        discoverySource = new AndroidMdnsDiscoverySource(
                this,
                new HostDiscoverySource.Listener() {
                    @Override
                    public void onHostDiscovered(
                            HostDiscoveryCandidate candidate) {
                        handleDiscoveredHost(candidate);
                    }

                    @Override
                    public void onDiscoveryFailure() {
                        LimeLog.severe("mDNS discovery failed");
                    }
                });

        // Lookup or generate this device's UID
        idManager = new IdentityManager(this);

        // Initialize the DB
        hostRepository = new ComputerDatabaseManager(this);
        repositoryLeases = new HostRepositoryLeaseManager(
                hostRepository::close);

        // Grab known machines into our computer list
        HostRepositoryLeaseManager.Lease repositoryLease =
                acquireRepositoryLease();
        if (repositoryLease == null) {
            return;
        }
        try (HostRepositoryLeaseManager.Lease ignored = repositoryLease) {
            for (PersistedHost host : hostRepository.getAllHosts()) {
                // Add slots for each computer
                addHostSlot(LegacyHostRuntimeAdapter.fromPersistedHost(host));
            }
        }

        // Monitor for network changes to invalidate our PC state
        networkCallback = new ConnectivityManager.NetworkCallback() {
            private final DefaultNetworkState<Network> networks = new DefaultNetworkState<>();

            @Override
            public void onAvailable(Network network) {
                if (networks.available(network)) {
                    updateAllHostStates(HostConnectionState.Reachability.UNKNOWN);
                }
            }

            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                // A cellular or Wi-Fi network may become usable well after onAvailable.
                // LAN-only hosts are still polled without Internet validation.
                if (networks.validationChanged(network, capabilities.hasCapability(
                        NetworkCapabilities.NET_CAPABILITY_VALIDATED))) {
                    updateAllHostStates(null);
                }
            }

            @Override
            public void onLost(Network network) {
                if (networks.lost(network)) {
                    updateAllHostStates(HostConnectionState.Reachability.OFFLINE);
                }
            }
        };

        ConnectivityManager connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        connMgr.registerDefaultNetworkCallback(networkCallback);
    }

    @Override
    public void onDestroy() {
        serviceDestroyed = true;
        hostAdmissionGate.close();
        try {
            stopAllPolling();

            if (networkCallback != null) {
                ConnectivityManager connMgr =
                        (ConnectivityManager) getSystemService(
                                Context.CONNECTIVITY_SERVICE);
                try {
                    connMgr.unregisterNetworkCallback(networkCallback);
                }
                catch (RuntimeException error) {
                    LimeLog.warning(
                            "Unable to unregister host network callback cleanly");
                }
                networkCallback = null;
            }

            if (discoverySource != null) {
                try {
                    discoverySource.close();
                }
                catch (RuntimeException error) {
                    LimeLog.warning(
                            "Unable to close host discovery cleanly");
                }
                discoverySource = null;
            }
            if (endpointProbeExecutor != null) {
                try {
                    endpointProbeExecutor.shutdownNow();
                }
                catch (RuntimeException error) {
                    LimeLog.warning(
                            "Unable to stop endpoint probing cleanly");
                }
                endpointProbeExecutor = null;
            }

            HostRepositoryLeaseManager leases = repositoryLeases;
            repositoryLeases = null;
            if (leases != null) {
                try {
                    leases.close();
                }
                catch (RuntimeException error) {
                    LimeLog.warning(
                            "Unable to close host repository cleanly");
                }
            }
        }
        finally {
            super.onDestroy();
        }
    }

    private HostRuntimeObservation pollRuntimeHost(
            HostRuntimeSnapshot snapshot,
            boolean populateNewExternalEndpoint)
            throws InterruptedException {
        return pollRuntimeHost(snapshot, populateNewExternalEndpoint, null);
    }

    private HostRuntimeObservation pollRuntimeHost(
            HostRuntimeSnapshot snapshot, boolean populateNewExternalEndpoint, Network route)
            throws InterruptedException {
        ComputerDetails pollInput =
                LegacyHostRuntimeAdapter.toComputerDetails(snapshot);
        LimeLog.info("Starting host reachability poll");
        HostReachabilityCoordinator.Result<ComputerDetails> result =
                parallelPollPcWithEndpoint(pollInput, route);
        LimeLog.info("Host reachability poll completed: " +
                (result == null ? "offline" : "online"));
        if (result == null) {
            return null;
        }

        ComputerDetails observation = result.getValue();
        if (populateNewExternalEndpoint &&
                observation.remoteAddress == null) {
            try {
                InetAddress address = InetAddress.getByName(
                        result.getEndpoint().getAddress());
                if (address.isSiteLocalAddress()) {
                    populateExternalAddress(observation);
                }
            }
            catch (UnknownHostException ignoredError) {
            }
        }
        try {
            return LegacyHostRuntimeAdapter.toObservation(
                    observation,
                    result.getEndpoint());
        }
        catch (IllegalArgumentException error) {
            LimeLog.warning("Host returned invalid runtime state");
            return null;
        }
    }

    private void updateAllHostStates(
            HostConnectionState.Reachability reachability) {
        List<HostRuntimeSlot> slots;
        synchronized (hostSlots) {
            slots = new ArrayList<>(hostSlots);
        }
        for (HostRuntimeSlot slot : slots) {
            restartPoll(slot, reachability);
        }
    }

    // Retire the previous worker before publishing a network transition. Interrupting
    // its completion wait cancels transport calls without waiting on networkLock.
    private void restartPoll(HostRuntimeSlot slot, HostConnectionState.Reachability reachability) {
        Thread replacement;
        HostRuntimeSnapshot snapshot;
        ApplistPoller apps;
        synchronized (slot.stateLock) {
            synchronized (hostSlots) {
                if (serviceDestroyed || !hostSlots.contains(slot)) return;
                Thread old = slot.thread;
                if (old != null) old.interrupt();
                slot.networkGeneration++;
                if (reachability != null) {
                    slot.snapshot = slot.snapshot.withReachability(reachability);
                    slot.lastSuccessfulPollMs = 0;
                }
                snapshot = slot.snapshot;
                apps = slot.appPoller;
                replacement = pollingActive ? createPollingThread(slot) : null;
                slot.thread = replacement;
            }
        }
        try {
            if (apps != null) apps.networkChanged();
            if (reachability != null && snapshot == slot.snapshot) notifyComputerUpdated(snapshot);
        } finally {
            if (replacement != null && replacement == slot.thread) replacement.start();
        }
    }

    private static ExecutorService createEndpointProbeExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                ENDPOINT_PROBE_THREADS,
                ENDPOINT_PROBE_THREADS,
                30L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(
                        ENDPOINT_PROBE_QUEUE_CAPACITY),
                command -> new Thread(
                        command,
                        "Host endpoint probe " +
                                endpointProbeThreadId.incrementAndGet()),
                new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    public class ApplistPoller {
        private final Object lifecycleLock = new Object();
        private volatile Thread thread;
        private final HostId hostId;
        private final Object pollEvent = new Object();
        private volatile boolean receivedAppList;
        private boolean pollRequested;
        private NvHTTP currentRequest;
        private boolean closed;

        private ApplistPoller(HostId hostId) {
            this.hostId = Objects.requireNonNull(hostId, "hostId");
        }

        public void pollNow() {
            synchronized (lifecycleLock) {
                if (closed) {
                    return;
                }
            }
            synchronized (pollEvent) {
                pollRequested = true;
                pollEvent.notifyAll();
            }
        }

        private void networkChanged() {
            NvHTTP http;
            synchronized (lifecycleLock) {
                http = currentRequest;
                receivedAppList = false;
            }
            if (http != null) http.cancelPendingRequests();
            pollNow();
        }

        private boolean canFetchApps(HostRuntimeSnapshot snapshot) {
            HostConnectionState state = snapshot.getConnectionState();
            return state.getReachability() == HostConnectionState.Reachability.ONLINE &&
                    state.getPairingStatus() == HostConnectionState.PairingStatus.PAIRED;
        }

        private boolean waitPollingDelay(Thread ownerThread) {
            try {
                synchronized (pollEvent) {
                    if (!pollRequested) {
                        pollEvent.wait(receivedAppList ? APPLIST_POLLING_PERIOD_MS : APPLIST_FAILED_POLLING_RETRY_MS);
                    }
                    pollRequested = false;
                }
            } catch (InterruptedException e) {
                return false;
            }

            return thread == ownerThread &&
                    !ownerThread.isInterrupted();
        }

        private HostRuntimeSlot getHostSlot() {
            synchronized (hostSlots) {
                for (HostRuntimeSlot slot : hostSlots) {
                    if (hostId.equals(slot.snapshot.getRecord()
                            .getIdentity().getId())) {
                        return slot;
                    }
                }
            }

            return null;
        }

        private void start() {
            Thread worker = new Thread() {
                @Override
                public void run() {
                    int emptyAppListResponses = 0;
                    do {
                        if (thread != this || isInterrupted()) {
                            break;
                        }
                        HostRuntimeSlot slot = getHostSlot();
                        if (slot == null) {
                            continue;
                        }
                        HostRuntimeSnapshot currentSnapshot;
                        synchronized (slot.stateLock) {
                            if (!isRegistered(slot)) {
                                continue;
                            }
                            currentSnapshot = slot.snapshot;
                        }

                        // Can't poll if it's not online or paired
                        if (currentSnapshot.getConnectionState()
                                .getReachability() !=
                                HostConnectionState.Reachability.ONLINE ||
                                currentSnapshot.getConnectionState()
                                        .getPairingStatus() !=
                                        HostConnectionState.PairingStatus.PAIRED) {
                            notifyComputerUpdated(currentSnapshot);
                            continue;
                        }

                        try {
                            // A hung application list must not block reachability probes.
                            // The pinned certificate, endpoint and network generation are
                            // checked again before publishing the response.
                            HostRuntimeSnapshot requestSnapshot;
                            long generation;
                            synchronized (slot.stateLock) {
                                if (!isRegistered(slot) || thread != this) continue;
                                requestSnapshot = slot.snapshot;
                                generation = slot.networkGeneration;
                            }
                            if (!canFetchApps(requestSnapshot)) continue;
                            NvHTTP http = AndroidNvHttpClientFactory.create(
                                    ComputerManagerService.this, requestSnapshot, idManager.getUniqueId());
                            http.trackPendingRequests();
                            synchronized (lifecycleLock) {
                                if (closed || thread != this || generation != slot.networkGeneration) continue;
                                currentRequest = http;
                            }
                            String appList;
                            try {
                                appList = http.getAppListRaw();
                            } finally {
                                synchronized (lifecycleLock) {
                                    currentRequest = null;
                                }
                            }
                            if (generation != slot.networkGeneration || thread != this) continue;

                            List<NvApp> list = NvHTTP.getAppListByReader(new StringReader(appList));
                            if (list.isEmpty()) {
                                LimeLog.warning("Empty app list received from host");

                                // The app list might actually be empty, so if we get an empty response a few times
                                // in a row, we'll go ahead and believe it.
                                emptyAppListResponses++;
                            }
                            if (!appList.isEmpty() &&
                                    (!list.isEmpty() || emptyAppListResponses >= EMPTY_LIST_THRESHOLD)) {
                                HostRuntimeSnapshot update;
                                synchronized (slot.stateLock) {
                                    HostRuntimeSnapshot latest = slot.snapshot;
                                    if (thread != this || !isRegistered(slot) ||
                                            generation != slot.networkGeneration || !canFetchApps(latest) ||
                                            !Objects.equals(requestSnapshot.getConnectionState().getActiveEndpoint(),
                                                    latest.getConnectionState().getActiveEndpoint()) ||
                                            !Objects.equals(requestSnapshot.getPersistedHost().getPinnedCertificate(),
                                                    latest.getPersistedHost().getPinnedCertificate())) {
                                        continue;
                                    }
                                    update = latest.withRawAppList(appList);
                                    slot.snapshot = update;
                                }
                                // Open the cache file
                                try (final OutputStream cacheOut = CacheHelper.openCacheFileForOutput(
                                        getCacheDir(), "applist", hostId.getValue())
                                ) {
                                    CacheHelper.writeStringToOutputStream(cacheOut, appList);
                                } catch (IOException e) {
                                    LimeLog.warning("Unable to cache host app list");
                                }

                                // Reset empty count if it wasn't empty this time
                                if (!list.isEmpty()) {
                                    emptyAppListResponses = 0;
                                }

                                receivedAppList = true;

                                // Notify that the app list has been updated
                                // and ensure that the thread is still active
                                if (thread == this) {
                                    if (slot.snapshot == update) notifyComputerUpdated(update);
                                }
                            }
                            else if (appList.isEmpty()) {
                                LimeLog.warning("Null app list received from host");
                            }
                        } catch (IOException e) {
                            receivedAppList = false;
                            LimeLog.warning("Unable to retrieve host app list");
                        } catch (XmlPullParserException | RuntimeException e) {
                            receivedAppList = false;
                            LimeLog.warning("Host returned an invalid app list");
                        }
                    } while (waitPollingDelay(this));
                }
            };
            worker.setName("Host app-list polling");
            synchronized (lifecycleLock) {
                if (thread != null || closed) {
                    return;
                }
                thread = worker;
                worker.start();
            }
        }

        public void stop() {
            Thread worker;
            NvHTTP http;
            synchronized (lifecycleLock) {
                closed = true;
                worker = thread;
                thread = null;
                http = currentRequest;
            }
            HostRuntimeSlot slot = getHostSlot();
            synchronized (pollingLifecycleLock) {
                if (slot != null && slot.appPoller == this) slot.appPoller = null;
            }
            if (http != null) http.cancelPendingRequests();
            if (worker != null) {
                // Don't join here because we might be blocked on network I/O.
                worker.interrupt();
            }
        }
    }

    private static final class HostRuntimeSlot {
        private volatile Thread thread;
        private volatile HostRuntimeSnapshot snapshot;
        private final Lock networkLock = new ReentrantLock(true);
        private final Object stateLock = new Object();
        private volatile long lastSuccessfulPollMs;
        private volatile long networkGeneration;
        private volatile ApplistPoller appPoller;

        private HostRuntimeSlot(
                HostRuntimeSnapshot snapshot,
                Thread thread) {
            this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
            this.thread = thread;
        }
    }
}
