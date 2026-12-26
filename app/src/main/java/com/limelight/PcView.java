package com.limelight;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import com.limelight.binding.PlatformBinding;
import com.limelight.binding.video.AndroidDecoderCrashStore;
import com.limelight.binding.video.gl.GlDeviceSnapshot;
import com.limelight.binding.video.gl.GlDeviceSnapshotStore;
import com.limelight.binding.video.gl.android.AndroidGlRendererProbe;
import com.limelight.binding.video.gl.android.SharedPreferencesGlDeviceSnapshotStore;
import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.computers.HostPollingClientLifecycle;
import com.limelight.computers.network.AndroidLocalNetworkAccess;
import com.limelight.computers.apps.HiddenAppRepository;
import com.limelight.computers.apps.android.SharedPreferencesHiddenAppRepository;
import com.limelight.computers.http.android.AndroidNvHttpClientFactory;
import com.limelight.computers.model.HostConnectionState;
import com.limelight.computers.model.HostEndpoint;
import com.limelight.computers.model.HostId;
import com.limelight.computers.model.HostRuntimeSnapshot;
import com.limelight.computers.pairing.HostPairingUseCase;
import com.limelight.computers.pairing.NvHttpPairingBackend;
import com.limelight.computers.reachability.ClientConnectivityEndpoint;
import com.limelight.computers.session.HostQuitUseCase;
import com.limelight.computers.session.NvHttpHostQuitBackend;
import com.limelight.computers.wol.WakeOnLanTarget;
import com.limelight.grid.PcGridAdapter;
import com.limelight.grid.assets.DiskAssetLoader;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.nvstream.wol.WakeOnLanSender;
import com.limelight.preferences.AddComputerManually;
import com.limelight.preferences.SettingsCoordinator;
import com.limelight.settings.android.AndroidAppPresentationSettingsLoader;
import com.limelight.settings.app.AppPresentationSettings;
import com.limelight.stream.launch.RecentStreamSession;
import com.limelight.stream.launch.android.AndroidStreamAutoReconnectController;
import com.limelight.stream.launch.android.AndroidStreamLaunchFeedback;
import com.limelight.stream.launch.android.AndroidStreamLauncher;
import com.limelight.ui.compose.hosts.HostScreenRenderer;
import com.limelight.ui.compose.components.ActionMenuPresenter;
import com.limelight.ui.decoder.AndroidDecoderCrashNotificationController;
import com.limelight.ui.hosts.HostPairingController;
import com.limelight.ui.hosts.HostQuitMessageResolver;
import com.limelight.ui.hosts.HostDetailsTextFormatter;
import com.limelight.ui.hosts.HostServiceBindingController;
import com.limelight.ui.hosts.HostUiOperationController;
import com.limelight.utils.DeviceUtils;
import com.limelight.utils.Dialog;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.SpinnerDialog;
import com.limelight.utils.UiHelper;

import android.app.ActivityManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.limelight.utils.UiToast;

public class PcView extends BaseActivity {
    private PcGridAdapter pcGridAdapter;
    private ShortcutHelper shortcutHelper;
    private volatile ComputerManagerService.ComputerManagerBinder
            managerBinder;
    private final Object managerBindingLock = new Object();
    private volatile boolean freezeUpdates;
    private volatile boolean inForeground;
    private boolean completeOnCreateCalled;
    private boolean hostListReady, managerHasKnownHosts;
    private boolean managerInitializationFailed;
    private boolean managerServiceBound;
    private volatile boolean activityDestroyed;
    private ActivityResultLauncher<String> localNetworkPermissionLauncher;
    private boolean localNetworkPermissionRequestInFlight;
    private boolean automaticLocalNetworkPermissionRequested;
    private Runnable pendingLocalNetworkPermissionAction;
    private final HostPairingUseCase hostPairingUseCase =
            new HostPairingUseCase();
    private HostPairingController hostPairingController;
    private final HostQuitUseCase hostQuitUseCase =
            new HostQuitUseCase();
    private HostUiOperationController hostOperationController;
    private HostServiceBindingController hostBindingController;
    private AndroidStreamLauncher streamLauncher;
    private AndroidStreamAutoReconnectController
            autoReconnectController;
    private AndroidDecoderCrashNotificationController
            decoderCrashNotificationController;
    private AndroidGlRendererProbe glRendererProbe;
    private HiddenAppRepository hiddenAppRepository;
    private SpinnerDialog hostOperationProgress;
    private static final String SETTINGS_STATE = "moonlight.settings";
    private SettingsCoordinator settings;
    private HostScreenRenderer hostScreenRenderer;
    private ActionMenuPresenter actionMenuPresenter;
    private AppPresentationSettings presentationSettings;
    private final HostPollingClientLifecycle hostPollingLifecycle =
            new HostPollingClientLifecycle();
    private ComputerObject pendingHostMenuComputer;
    private final ServiceConnection serviceConnection = new ServiceConnection() {
        public void onServiceConnected(ComponentName className, IBinder binder) {
            ComputerManagerService.ComputerManagerBinder localBinder =
                    ((ComputerManagerService.ComputerManagerBinder)binder);

            // The service loads its persisted host inventory before Android
            // publishes this binder. Present the genuine empty state as soon
            // as that inventory is known, without waiting for discovery or
            // client-identity initialization. A non-zero count still keeps
            // the host area empty until the initial snapshots arrive, so
            // returning users never see a false "no hosts" state.
            managerHasKnownHosts = localBinder.getHostCount() > 0;
            managerInitializationFailed = false;
            hostListReady = true;
            updateNoPcFoundVisibility();

            HostServiceBindingController controller =
                    hostBindingController;
            if (controller == null) {
                return;
            }
            HostServiceBindingController.ConnectStatus status =
                    controller.connect(
                            cancellation -> initializeManagerBinding(
                                    localBinder,
                                    cancellation),
                            PcView.this::onManagerBindingInitialized);
            if (status != HostServiceBindingController.ConnectStatus.ACCEPTED) {
                LimeLog.severe(
                        "Unable to initialize computer manager binding: " +
                                status);
                showManagerFailure();
            }
        }

        public void onServiceDisconnected(ComponentName className) {
            if (hostBindingController != null) {
                hostBindingController.disconnect();
            }
            synchronized (managerBindingLock) {
                managerBinder = null;
                freezeUpdates = true;
            }
            runCloseAction(hostPollingLifecycle.onConnectionLost());
        }
    };

    private ComputerManagerService.ComputerManagerBinder
            initializeManagerBinding(
                    ComputerManagerService.ComputerManagerBinder binder,
                    HostServiceBindingController.CancellationSignal
                            cancellation) {
        if (!binder.waitForReady() || cancellation.isCanceled()) {
            return null;
        }

        // Generate the client identity before discovery callbacks need it.
        if (PlatformBinding.getCryptoProvider(this).getClientCertificate() == null) {
            throw new IllegalStateException("Client identity unavailable");
        }
        return cancellation.isCanceled() ? null : binder;
    }

    private void showManagerFailure() {
        if (activityDestroyed || isFinishing()) return;
        managerInitializationFailed = true;
        refreshHostScreen();
    }

    private void onManagerBindingInitialized(
            HostServiceBindingController.Result<
                    ComputerManagerService.ComputerManagerBinder> result) {
        if (!result.isSuccessful()) {
            LimeLog.severe(
                    "Computer manager binding initialization failed: " +
                            result.getFailure().getClass().getSimpleName());
            showManagerFailure();
            return;
        }
        ComputerManagerService.ComputerManagerBinder binder =
                result.getValue();
        if (activityDestroyed) return;
        if (binder == null) {
            showManagerFailure();
            return;
        }
        synchronized (managerBindingLock) {
            managerBinder = binder;
        }
        startComputerUpdates();
        tryAutoReconnect();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Only reinitialize views if completeOnCreate() was called
        // before this callback. If it was not, completeOnCreate() will
        // handle initializing views with the config change accounted for.
        // This is not prone to races because both callbacks are invoked
        // in the main thread.
        if (settings != null) settings.onConfigurationChanged();
        if (completeOnCreateCalled) {
            refreshHostScreen();
        }
    }

    private void initializeViews() {
        if (hostScreenRenderer != null) {
            hostScreenRenderer.destroy();
        }
        hostScreenRenderer = new HostScreenRenderer(
                this, settings,
                new HostScreenRenderer.Listener() {
                    @Override
                    public void onRefreshRequested() {
                        if (managerInitializationFailed) {
                            // Rebind with a new lifecycle owner, including after bindService() failed.
                            if (inForeground && !isFinishing()) recreate();
                            return;
                        }
                        ComputerManagerService.ComputerManagerBinder binder = managerBinder;
                        if (binder != null && inForeground) binder.refreshHosts();
                    }

                    @Override
                    public void onAddComputerRequested() {
                        if (!ensureLocalNetworkAccess(
                                true, this::onAddComputerRequested)) {
                            return;
                        }
                        startActivity(new Intent(
                                PcView.this,
                                AddComputerManually.class));
                    }

                    @Override
                    public void onStreamRequested(
                            HostRuntimeSnapshot host) {
                        doRecentSession(host);
                    }

                    @Override
                    public void onAppsRequested(
                            HostRuntimeSnapshot host) {
                        if (host.getConnectionState().getReachability() !=
                                HostConnectionState.Reachability.ONLINE) {
                            openPcContextMenu(host);
                        }
                        else if (host.getConnectionState()
                                .getPairingStatus() !=
                                HostConnectionState.PairingStatus.PAIRED) {
                            doPair(host);
                        }
                        else {
                            doAppList(host, false, false);
                        }
                    }

                    @Override
                    public void onHostMenuRequested(
                            HostRuntimeSnapshot host) {
                        openPcContextMenu(host);
                    }
                });
        setContentView(hostScreenRenderer.createRootView());
        // Allow floating expanded PiP overlays while browsing PCs
        setShouldDockBigOverlays(false);
        applyPresentationSettings(false);
        updateNoPcFoundVisibility();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new SettingsCoordinator(this, savedInstanceState == null
                ? null : savedInstanceState.getBundle(SETTINGS_STATE), true);
        getWindow().setNavigationBarContrastEnforced(false);

        localNetworkPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                this::onLocalNetworkPermissionResult);

        decoderCrashNotificationController =
                new AndroidDecoderCrashNotificationController(
                        this,
                        new AndroidDecoderCrashStore(this));
        actionMenuPresenter = new ActionMenuPresenter(this);
        hiddenAppRepository =
                new SharedPreferencesHiddenAppRepository(this);

        hostPairingController = HostPairingController.create(
                this::runOnUiThread);
        hostOperationController = HostUiOperationController.create(
                this::runOnUiThread);
        hostBindingController = HostServiceBindingController.create(
                this::runOnUiThread);
        streamLauncher = new AndroidStreamLauncher(this);
        streamLauncher.setRefreshHosts(() -> {
            ComputerManagerService.ComputerManagerBinder binder = managerBinder;
            if (binder != null && inForeground) binder.refreshHosts();
        });
        autoReconnectController =
                new AndroidStreamAutoReconnectController(
                        ((MoonlightApplication) getApplication())
                                .getPendingStreamReconnectStore(),
                        streamLauncher);

        // Assume we're in the foreground when created to avoid a race
        // between binding to CMS and onResume()
        inForeground = true;
        hostPollingLifecycle.activate();

        GlDeviceSnapshotStore glSnapshotStore =
                new SharedPreferencesGlDeviceSnapshotStore(this);
        GlDeviceSnapshot glSnapshot = glSnapshotStore.read();
        if (!glSnapshot.isCurrentFor(Build.FINGERPRINT)) {
            glRendererProbe = new AndroidGlRendererProbe(
                    this,
                    glSnapshotStore,
                    Build.FINGERPRINT,
                    this::onGlRendererProbeComplete);
            setContentView(glRendererProbe.getView());
        }
        else {
            LimeLog.info(
                    "Cached GL Renderer: " +
                            glSnapshot.getRenderer());
            completeOnCreate();
        }
    }

    private void onGlRendererProbeComplete(
            GlDeviceSnapshot snapshot) {
        if (glRendererProbe != null) {
            glRendererProbe.destroy();
            glRendererProbe = null;
        }
        if (snapshot.isAvailable()) {
            LimeLog.info(
                    "Fetched GL Renderer: " +
                            snapshot.getRenderer());
        }
        else {
            LimeLog.warning(
                    "GL renderer probe unavailable; using conservative decoder policy");
        }
        completeOnCreate();
    }

    private void completeOnCreate() {
        if (completeOnCreateCalled || activityDestroyed) {
            return;
        }
        completeOnCreateCalled = true;

        shortcutHelper = new ShortcutHelper(this);

        // Bind to the computer manager service
        managerServiceBound = bindService(
                new Intent(PcView.this, ComputerManagerService.class),
                serviceConnection,
                Service.BIND_AUTO_CREATE);
        managerInitializationFailed = !managerServiceBound;

        pcGridAdapter = new PcGridAdapter(this);

        initializeViews();

    }

    private void startComputerUpdates() {
        if (!ensureLocalNetworkAccess(
                false,
                this::startComputerUpdates)) {
            return;
        }

        ComputerManagerService.ComputerManagerBinder binder;
        synchronized (managerBindingLock) {
            if (managerBinder == null || !inForeground) {
                return;
            }
            binder = managerBinder;
        }
        HostPollingClientLifecycle.StartToken startToken =
                hostPollingLifecycle.beginStart();
        if (startToken == null) {
            return;
        }
        synchronized (managerBindingLock) {
            if (managerBinder != binder || !inForeground) {
                hostPollingLifecycle.failStart(startToken);
                return;
            }
            freezeUpdates = false;
            managerHasKnownHosts = binder.getHostCount() > 0;
            hostListReady = true;
        }
        updateNoPcFoundVisibilityOnUiThread();

        ComputerManagerService.HostPollingSubscription newSubscription;
        try {
            newSubscription = binder.startPolling(
                    new ComputerManagerListener() {
                    @Override
                    public void notifyComputerUpdated(
                            HostRuntimeSnapshot snapshot) {
                        if (hostPollingLifecycle.owns(startToken) &&
                                !freezeUpdates) {
                            final HostRuntimeSnapshot published = snapshot;
                            PcView.this.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (hostPollingLifecycle.owns(
                                            startToken)) {
                                        HostRuntimeSnapshot latest = binder.getHost(
                                                published.getRecord().getIdentity().getId());
                                        if (latest != null) updateComputer(latest);
                                    }
                                }
                            });

                            // Add a launcher shortcut for this PC (off the main thread to prevent ANRs)
                            if (snapshot.getConnectionState()
                                    .getPairingStatus() ==
                                    HostConnectionState.PairingStatus.PAIRED) {
                                shortcutHelper.createAppViewShortcutForOnlineHost(
                                        snapshot.getRecord()
                                                .getIdentity());
                            }

                            PcView.this.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (hostPollingLifecycle.owns(
                                            startToken)) {
                                        tryAutoReconnect();
                                    }
                                }
                            });
                        }
                    }
                    });
        }
        catch (RuntimeException | Error error) {
            hostPollingLifecycle.failStart(startToken);
            freezeUpdates = true;
            throw error;
        }

        hostPollingLifecycle.completeStart(
                startToken,
                newSubscription::close);
    }

    private void stopComputerUpdates(boolean wait) {
        ComputerManagerService.ComputerManagerBinder binder;
        synchronized (managerBindingLock) {
            freezeUpdates = true;
            binder = managerBinder;
        }

        runCloseAction(hostPollingLifecycle.deactivate());
        if (wait && binder != null) {
            binder.waitForPollingStopped();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        Bundle state = new Bundle();
        settings.save(state);
        outState.putBundle(SETTINGS_STATE, state);
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroy() {
        activityDestroyed = true;
        pendingLocalNetworkPermissionAction = null;
        if (localNetworkPermissionLauncher != null) {
            localNetworkPermissionLauncher.unregister();
            localNetworkPermissionLauncher = null;
        }
        if (glRendererProbe != null) {
            glRendererProbe.destroy();
            glRendererProbe = null;
        }
        if (streamLauncher != null) {
            streamLauncher.onOwnerDestroyed();
        }
        runCloseAction(hostPollingLifecycle.destroy());
        if (hostPairingController != null) {
            hostPairingController.destroy();
            hostPairingController = null;
        }
        if (hostOperationController != null) {
            hostOperationController.destroy();
            hostOperationController = null;
        }
        if (hostBindingController != null) {
            hostBindingController.destroy();
            hostBindingController = null;
        }
        dismissHostOperationProgress();
        if (hostScreenRenderer != null) {
            hostScreenRenderer.destroy();
            hostScreenRenderer = null;
        }
        if (actionMenuPresenter != null) {
            actionMenuPresenter.destroy();
            actionMenuPresenter = null;
        }
        if (managerServiceBound) {
            unbindService(serviceConnection);
            managerServiceBound = false;
        }
        synchronized (managerBindingLock) {
            managerBinder = null;
        }
        if (settings != null) settings.destroy();
        super.onDestroy();
    }

    /** Returns true when access is available, or resumes the caller after approval. */
    private boolean ensureLocalNetworkAccess(
            boolean userInitiated,
            Runnable afterPermissionGranted) {
        if (AndroidLocalNetworkAccess.isGranted(this)) {
            return true;
        }
        if (activityDestroyed || localNetworkPermissionLauncher == null ||
                localNetworkPermissionRequestInFlight) {
            return false;
        }
        if (!userInitiated &&
                (automaticLocalNetworkPermissionRequested ||
                        shouldShowRequestPermissionRationale(
                                AndroidLocalNetworkAccess.PERMISSION))) {
            return false;
        }

        automaticLocalNetworkPermissionRequested = true;
        localNetworkPermissionRequestInFlight = true;
        pendingLocalNetworkPermissionAction = afterPermissionGranted;
        localNetworkPermissionLauncher.launch(
                AndroidLocalNetworkAccess.PERMISSION);
        return false;
    }

    private void onLocalNetworkPermissionResult(boolean granted) {
        localNetworkPermissionRequestInFlight = false;
        Runnable pendingAction = pendingLocalNetworkPermissionAction;
        pendingLocalNetworkPermissionAction = null;
        if (granted) {
            if (pendingAction != null && !activityDestroyed) {
                pendingAction.run();
            }
            return;
        }
        UiToast.makeText(
                this,
                R.string.local_network_permission_denied,
                UiToast.LENGTH_LONG).show();
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (completeOnCreateCalled && applyPresentationSettings(true)) {
            return;
        }

        settings.onResume();
        if (streamLauncher != null) {
            streamLauncher.onOwnerResumed();
            refreshHostScreen();
        }

        // Display a decoder crash notification if we've returned after a crash
        decoderCrashNotificationController.showIfNeeded();

        inForeground = true;
        hostPollingLifecycle.activate();
        startComputerUpdates();
        tryAutoReconnect();
    }

    /**
     * Refreshes presentation-only settings when returning from the settings
     * Activity. Structural resource changes recreate this Activity; background
     * and label changes are applied directly to the existing view hierarchy.
     */
    private boolean applyPresentationSettings(
            boolean recreateForStructuralChange) {
        if (hostScreenRenderer == null) {
            return false;
        }
        AppPresentationSettings updated =
                AndroidAppPresentationSettingsLoader.load(this);
        if (updated.equals(presentationSettings)) {
            return false;
        }
        if (recreateForStructuralChange &&
                presentationSettings != null &&
                hasStructuralPresentationChange(
                        presentationSettings,
                        updated)) {
            recreate();
            return true;
        }
        presentationSettings = updated;
        hostScreenRenderer.updateTitle(getString(R.string.app_label));
        return false;
    }

    private static boolean hasStructuralPresentationChange(
            AppPresentationSettings previous,
            AppPresentationSettings current) {
        return !previous.getThemeMode().equals(
                        current.getThemeMode()) ||
                !previous.getLanguage().equals(
                        current.getLanguage());
    }

    @Override
    protected void onPause() {
        settings.onPause();
        super.onPause();

        if (streamLauncher != null) {
            streamLauncher.onOwnerPaused();
        }
        inForeground = false;
        if (hostOperationController != null) {
            hostOperationController.cancelCurrent();
        }
        dismissHostOperationProgress();
        stopComputerUpdates(false);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (streamLauncher != null) streamLauncher.onOwnerStopped();
        Dialog.closeDialogs();
    }

    private void tryAutoReconnect() {
        if (!inForeground ||
                managerBinder == null ||
                autoReconnectController == null) {
            return;
        }

        autoReconnectController.maybeResume(managerBinder, null);
    }

    private void launchStream(NvApp app, HostRuntimeSnapshot targetHost) {
        launchStream(app, targetHost, false);
    }

    private void launchStream(
            NvApp app,
            HostRuntimeSnapshot targetHost,
            boolean justQuit) {
        ComputerManagerService.ComputerManagerBinder binder =
                managerBinder;
        if (binder == null || streamLauncher == null) {
            UiToast.makeText(
                    this,
                    R.string.error_manager_not_running,
                    UiToast.LENGTH_LONG).show();
            return;
        }

        // The quit response just confirmed this endpoint. Otherwise menu actions
        // may refer to a host snapshot from before a default network change.
        if (!justQuit) {
            targetHost = binder.getHost(targetHost.getRecord().getIdentity().getId());
        }
        AndroidStreamLauncher.Result result = streamLauncher.launch(
                targetHost,
                app,
                binder.getUniqueId());
        AndroidStreamLaunchFeedback.showIfNeeded(this, result);
    }

    private void doPair(HostRuntimeSnapshot snapshot) {
        HostConnectionState connectionState =
                snapshot.getConnectionState();
        if (connectionState.getReachability() ==
                HostConnectionState.Reachability.OFFLINE ||
                connectionState.getActiveEndpoint() == null) {
            UiToast.makeText(PcView.this, getResources().getString(R.string.pair_pc_offline), UiToast.LENGTH_SHORT).show();
            return;
        }
        if (managerBinder == null) {
            UiToast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), UiToast.LENGTH_LONG).show();
            return;
        }

        final ComputerManagerService.ComputerManagerBinder binder =
                managerBinder;
        HostPairingController.RequestStatus requestStatus =
                hostPairingController.request(
                        cancellation -> performPairing(
                                snapshot,
                                binder,
                                cancellation),
                        result -> handlePairingResult(
                                snapshot,
                                result));
        if (requestStatus ==
                HostPairingController.RequestStatus.ACCEPTED) {
            UiToast.makeText(
                    this,
                    R.string.pairing,
                    UiToast.LENGTH_SHORT).show();
        }
        else if (requestStatus == HostPairingController.RequestStatus
                .ALREADY_RUNNING) {
            UiToast.makeText(
                    this,
                    R.string.pair_already_in_progress,
                    UiToast.LENGTH_LONG).show();
        }
        else if (requestStatus ==
                HostPairingController.RequestStatus.UNAVAILABLE) {
            UiToast.makeText(
                    this,
                    R.string.pair_fail,
                    UiToast.LENGTH_LONG).show();
        }
    }

    private HostPairingUseCase.Outcome performPairing(
            HostRuntimeSnapshot snapshot,
            ComputerManagerService.ComputerManagerBinder binder,
            HostPairingUseCase.CancellationSignal cancellation)
            throws Exception {
        // This executes only after the controller has admitted the request,
        // so a duplicate click cannot stop polling for the active operation.
        stopComputerUpdates(true);

        HostId hostId = snapshot.getRecord().getIdentity().getId();
        try (ComputerManagerService.HostCredentialWriteSession
                     credentialSession =
                     binder.openHostCredentialWriteSession(hostId)) {
            if (credentialSession == null) {
                throw new IOException(
                        "Host repository is unavailable for pairing");
            }

            NvHTTP http = AndroidNvHttpClientFactory.create(
                    this,
                    snapshot,
                    binder.getUniqueId());
            http.setClientName(
                    DeviceUtils.getManufacturer() + "-" +
                            DeviceUtils.getModel());
            return hostPairingUseCase.execute(
                    hostId,
                    snapshot.getConnectionState()
                            .getRunningAppId() != 0,
                    new NvHttpPairingBackend(http),
                    pin -> Dialog.displayDialog(
                            this,
                            getString(R.string.pair_pairing_title),
                            getString(R.string.pair_pairing_msg) + " " +
                                    pin + "\n\n" +
                                    getString(R.string.pair_pairing_help),
                            false),
                    (persistedHostId, certificate) -> {
                        if (!hostId.equals(persistedHostId) ||
                                !credentialSession.updatePinnedCertificate(
                                        certificate)) {
                            throw new IOException(
                                    "Unable to persist paired host certificate");
                        }
                    },
                    binder::invalidateHostState,
                    cancellation);
        }
    }

    private static void runCloseAction(Runnable closeAction) {
        if (closeAction != null) {
            closeAction.run();
        }
    }

    private void handlePairingResult(
            HostRuntimeSnapshot snapshot,
            HostPairingController.Result result) {
        Dialog.closeDialogs();
        if (result.isSuccessful()) {
            // Preserve the legacy pairing-entry contract for both a newly
            // completed pair and a host that reports it was already paired.
            // AppView must perform its post-pair refresh because PcView's
            // observed pair state may still be stale in either case.
            doAppList(snapshot, true, false);
            return;
        }

        CharSequence message = getPairingFailureMessage(result);
        if (message != null) {
            UiToast.makeText(
                    this,
                    message,
                    UiToast.LENGTH_LONG).show();
        }
        startComputerUpdates();
    }

    private CharSequence getPairingFailureMessage(
            HostPairingController.Result result) {
        Exception failure = result.getFailure();
        if (failure instanceof UnknownHostException) {
            return getString(R.string.error_unknown_host);
        }
        if (failure instanceof FileNotFoundException) {
            return getString(R.string.error_404);
        }
        if (failure != null) {
            LimeLog.warning(
                    "Host pairing failed: " +
                            failure.getClass().getSimpleName());
            return getString(R.string.pair_fail);
        }

        switch (result.getOutcome()) {
            case PIN_WRONG:
                return getString(R.string.pair_incorrect_pin);
            case HOST_IN_GAME:
                return getString(R.string.pair_pc_ingame);
            case ALREADY_IN_PROGRESS:
                return getString(R.string.pair_already_in_progress);
            case FAILED:
                return getString(R.string.pair_fail);
            case CANCELED:
                return null;
            default:
                throw new AssertionError(
                        "Unexpected pairing outcome: " +
                                result.getOutcome());
        }
    }

    private void doWakeOnLan(HostRuntimeSnapshot snapshot) {
        if (snapshot.getConnectionState().getReachability() ==
                HostConnectionState.Reachability.ONLINE) {
            UiToast.makeText(PcView.this, getResources().getString(R.string.wol_pc_online), UiToast.LENGTH_SHORT).show();
            return;
        }

        if (snapshot.getRecord().getMacAddress() == null) {
            UiToast.makeText(PcView.this, getResources().getString(R.string.wol_no_mac), UiToast.LENGTH_SHORT).show();
            return;
        }

        HostUiOperationController controller =
                hostOperationController;
        if (controller == null) {
            UiToast.makeText(
                    this,
                    R.string.host_operation_unavailable,
                    UiToast.LENGTH_LONG).show();
            return;
        }

        WakeOnLanTarget target = WakeOnLanTarget.from(
                snapshot.getRecord());
        HostUiOperationController.RequestStatus status =
                controller.request(
                        () -> {
                            WakeOnLanSender.sendWolPacket(target);
                            return null;
                        },
                        result -> UiToast.makeText(
                                this,
                                result.isSuccessful()
                                        ? R.string.wol_waking_msg
                                        : R.string.wol_fail,
                                UiToast.LENGTH_LONG).show());
        showHostOperationRejection(status);
    }

    private void quitHostApp(
            HostRuntimeSnapshot snapshot,
            NvApp app,
            boolean restartAfterQuit) {
        ComputerManagerService.ComputerManagerBinder binder =
                managerBinder;
        HostUiOperationController controller =
                hostOperationController;
        if (binder == null || controller == null) {
            UiToast.makeText(
                    this,
                    R.string.error_manager_not_running,
                    UiToast.LENGTH_LONG).show();
            return;
        }

        final HostQuitUseCase.Backend backend;
        try {
            backend = new NvHttpHostQuitBackend(
                    AndroidNvHttpClientFactory.create(
                            this,
                            snapshot,
                            binder.getUniqueId()));
        }
        catch (IOException failure) {
            showQuitFailure(app.getAppName(), failure);
            return;
        }

        HostUiOperationController.RequestStatus status =
                controller.request(
                        () -> hostQuitUseCase.execute(backend),
                        result -> onQuitCompleted(
                                snapshot,
                                app,
                                restartAfterQuit,
                                result));
        if (status == HostUiOperationController.RequestStatus.ACCEPTED) {
            UiToast.makeText(
                    this,
                    getText(R.string.applist_quit_app) + " " +
                            app.getAppName() + "...",
                    UiToast.LENGTH_SHORT).show();
        }
        else {
            showHostOperationRejection(status);
        }
    }

    private void onQuitCompleted(
            HostRuntimeSnapshot snapshot,
            NvApp app,
            boolean restartAfterQuit,
            HostUiOperationController.Result<HostQuitUseCase.Outcome>
                    result) {
        if (!result.isSuccessful()) {
            showQuitFailure(app.getAppName(), result.getFailure());
            return;
        }

        HostQuitUseCase.Outcome outcome = result.getValue();
        UiToast.makeText(
                this,
                HostQuitMessageResolver.resolve(
                        this,
                        app.getAppName(),
                        outcome),
                UiToast.LENGTH_LONG).show();
        if (outcome != HostQuitUseCase.Outcome.QUIT) {
            return;
        }

        ComputerManagerService.ComputerManagerBinder binder =
                managerBinder;
        if (binder == null) {
            return;
        }
        binder.invalidateHostState(
                snapshot.getRecord().getIdentity().getId());
        if (restartAfterQuit) {
            launchStream(app, snapshot, true);
        }
    }

    private void showQuitFailure(
            String appName,
            Exception failure) {
        UiToast.makeText(
                this,
                HostQuitMessageResolver.resolveFailure(
                        this,
                        appName,
                        failure),
                UiToast.LENGTH_LONG).show();
    }

    private void runNetworkTest() {
        HostUiOperationController controller =
                hostOperationController;
        if (controller == null) {
            UiToast.makeText(
                    this,
                    R.string.host_operation_unavailable,
                    UiToast.LENGTH_LONG).show();
            return;
        }

        HostUiOperationController.RequestStatus status =
                controller.request(
                        () -> MoonBridge.testClientConnectivity(
                                ClientConnectivityEndpoint.HOST,
                                ClientConnectivityEndpoint.HTTPS_PORT,
                                MoonBridge.ML_PORT_FLAG_ALL),
                        this::onNetworkTestCompleted);
        if (status == HostUiOperationController.RequestStatus.ACCEPTED) {
            hostOperationProgress = SpinnerDialog.displayDialog(
                    this,
                    getString(R.string.nettest_title_waiting),
                    getString(R.string.nettest_text_waiting),
                    false);
        }
        else {
            showHostOperationRejection(status);
        }
    }

    private void showHostOperationRejection(
            HostUiOperationController.RequestStatus status) {
        if (status == HostUiOperationController.RequestStatus.ACCEPTED) {
            return;
        }
        if (status ==
                HostUiOperationController.RequestStatus.ALREADY_RUNNING) {
            UiToast.makeText(
                    this,
                    R.string.host_operation_in_progress,
                    UiToast.LENGTH_SHORT).show();
            return;
        }
        UiToast.makeText(
                this,
                R.string.host_operation_unavailable,
                UiToast.LENGTH_LONG).show();
    }

    private void onNetworkTestCompleted(
            HostUiOperationController.Result<Integer> result) {
        dismissHostOperationProgress();
        String summary;
        if (!result.isSuccessful()) {
            summary = getString(R.string.nettest_text_failure);
            String detail = result.getFailure().getMessage();
            if (detail != null && !detail.trim().isEmpty()) {
                summary += "\n" + detail;
            }
        }
        else {
            int portFlags = result.getValue();
            if (portFlags == MoonBridge.ML_TEST_RESULT_INCONCLUSIVE) {
                summary = getString(
                        R.string.nettest_text_inconclusive);
            }
            else if (portFlags == 0) {
                summary = getString(R.string.nettest_text_success);
            }
            else {
                summary = getString(R.string.nettest_text_failure) +
                        MoonBridge.stringifyPortFlags(
                                portFlags,
                                "\n");
            }
        }
        Dialog.displayDialog(
                this,
                getString(R.string.nettest_title_done),
                summary,
                false);
    }

    private void dismissHostOperationProgress() {
        SpinnerDialog progress = hostOperationProgress;
        hostOperationProgress = null;
        if (progress != null) {
            progress.dismiss();
        }
    }

    private void doAppList(
            HostRuntimeSnapshot snapshot,
            boolean newlyPaired,
            boolean showHiddenGames) {
        if (snapshot.getConnectionState().getReachability() ==
                HostConnectionState.Reachability.OFFLINE) {
            UiToast.makeText(PcView.this, getResources().getString(R.string.error_pc_offline), UiToast.LENGTH_SHORT).show();
            return;
        }
        if (managerBinder == null) {
            UiToast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), UiToast.LENGTH_LONG).show();
            return;
        }

        Intent i = new Intent(this, AppView.class);
        i.putExtra(
                AppView.NAME_EXTRA,
                snapshot.getRecord().getIdentity().getAdvertisedName());
        i.putExtra(
                AppView.UUID_EXTRA,
                snapshot.getRecord().getIdentity().getId().getValue());
        i.putExtra(AppView.NEW_PAIR_EXTRA, newlyPaired);
        i.putExtra(AppView.SHOW_HIDDEN_APPS_EXTRA, showHiddenGames);
        startActivity(i);
    }

    private void doRecentSession(HostRuntimeSnapshot snapshot) {
        ComputerManagerService.ComputerManagerBinder binder = managerBinder;
        if (binder != null) {
            HostId id = snapshot.getRecord().getIdentity().getId();
            snapshot = binder.getHost(id);
            if (snapshot == null) return;
            if (snapshot.getConnectionState().getReachability() != HostConnectionState.Reachability.ONLINE) {
                binder.invalidateHostState(id);
                return;
            }
        }
        HostConnectionState connectionState =
                snapshot.getConnectionState();
        if (connectionState.getReachability() !=
                HostConnectionState.Reachability.ONLINE) {
            UiToast.makeText(PcView.this, getResources().getString(R.string.error_pc_offline), UiToast.LENGTH_SHORT).show();
            return;
        }
        if (connectionState.getPairingStatus() !=
                HostConnectionState.PairingStatus.PAIRED) {
            doPair(snapshot);
            return;
        }
        if (managerBinder == null) {
            UiToast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), UiToast.LENGTH_LONG).show();
            return;
        }

        NvApp targetApp = resolveHostApp(snapshot);
        if (targetApp != null) {
            launchStream(targetApp, snapshot);
        }
        else {
            doAppList(snapshot, false, false);
        }
    }

    private NvApp resolveHostApp(HostRuntimeSnapshot snapshot) {
        String hostId = snapshot.getRecord().getIdentity().getId().getValue();
        RecentStreamSession target = RecentStreamSession.resolveForLaunch(
                snapshot.getConnectionState().getRunningAppId(),
                streamLauncher == null ? null : streamLauncher.findRecentSession(hostId));
        return target == null ? null : new NvApp(
                target.getAppName(), target.getAppId(), target.supportsHdr());
    }

    private void openPcContextMenu(HostRuntimeSnapshot snapshot) {
        HostId targetId = snapshot.getRecord().getIdentity().getId();
        for (int index = 0; index < pcGridAdapter.getCount(); index++) {
            ComputerObject computer =
                    (ComputerObject) pcGridAdapter.getItem(index);
            if (targetId.equals(computer.getSnapshot().getRecord()
                    .getIdentity().getId())) {
                pendingHostMenuComputer = computer;
                showHostOptionsDialog();
                return;
            }
        }
    }

    private void showHostOptionsDialog() {
        final ComputerObject computer = pendingHostMenuComputer;
        if (computer == null || actionMenuPresenter == null) {
            return;
        }

        stopComputerUpdates(false);
        HostRuntimeSnapshot snapshot = computer.getSnapshot();
        ArrayList<ActionMenuPresenter.Action> presentedActions =
                new ArrayList<>();
        for (MenuAction action : buildHostMenuActions(computer)) {
            presentedActions.add(new ActionMenuPresenter.Action(
                    getText(action.labelResId),
                    action.iconResId,
                    action.runnable));
        }
        HostConnectionState state = snapshot.getConnectionState();
        String details = getString(hostStatusResource(state.getReachability())).trim();
        HostEndpoint endpoint = state.getActiveEndpoint();
        if (state.getReachability() == HostConnectionState.Reachability.ONLINE && endpoint != null) {
            String address = endpoint.getAddress();
            if (endpoint.getPort() != NvHTTP.DEFAULT_HTTP_PORT) {
                if (address.contains(":")) address = "[" + address + "]";
                address += ":" + endpoint.getPort();
            }
            details += " · " + address;
        }
        actionMenuPresenter.show(
                snapshot.getRecord().getIdentity().getDisplayName(),
                details,
                presentedActions,
                () -> {
                    pendingHostMenuComputer = null;
                    startComputerUpdates();
                });
    }

    private ArrayList<MenuAction> buildHostMenuActions(final ComputerObject computer) {
        ArrayList<MenuAction> actions = new ArrayList<>();
        final HostRuntimeSnapshot snapshot = computer.getSnapshot();
        final HostConnectionState connectionState =
                snapshot.getConnectionState();
        if (connectionState.getReachability() !=
                HostConnectionState.Reachability.ONLINE) {
            actions.add(new MenuAction(R.string.pcview_menu_send_wol, R.drawable.ic_m3_power, new Runnable() {
                @Override
                public void run() {
                    doWakeOnLan(snapshot);
                }
            }));
            actions.add(new MenuAction(R.string.pcview_menu_eol, R.drawable.ic_m3_info, new Runnable() {
                @Override
                public void run() {
                    HelpLauncher.launchGameStreamEolFaq(PcView.this);
                }
            }));
        }
        else if (connectionState.getPairingStatus() !=
                HostConnectionState.PairingStatus.PAIRED) {
            actions.add(new MenuAction(R.string.pcview_menu_pair_pc, R.drawable.ic_m3_key, new Runnable() {
                @Override
                public void run() {
                    doPair(snapshot);
                }
            }));
            if (snapshot.isNvidiaServer()) {
                actions.add(new MenuAction(R.string.pcview_menu_eol, R.drawable.ic_m3_info, new Runnable() {
                    @Override
                    public void run() {
                        HelpLauncher.launchGameStreamEolFaq(PcView.this);
                    }
                }));
            }
        }
        else {
            if (connectionState.getRunningAppId() != 0) {
                final NvApp runningApp = resolveHostApp(snapshot);
                actions.add(new MenuAction(R.string.applist_menu_resume, R.drawable.ic_m3_play_arrow, new Runnable() {
                    @Override
                    public void run() {
                        if (managerBinder != null) {
                            launchStream(
                                    runningApp,
                                    snapshot);
                        }
                    }
                }));
                actions.add(new MenuAction(R.string.applist_menu_restart, R.drawable.ic_m3_restart, new Runnable() {
                    @Override
                    public void run() {
                        if (managerBinder != null) {
                            quitHostApp(
                                    snapshot,
                                    runningApp,
                                    true);
                        }
                    }
                }));
                actions.add(new MenuAction(R.string.applist_menu_quit, R.drawable.ic_m3_logout, new Runnable() {
                    @Override
                    public void run() {
                        if (managerBinder != null) {
                            quitHostApp(
                                    snapshot,
                                    runningApp,
                                    false);
                        }
                    }
                }));
            }

            if (snapshot.isNvidiaServer()) {
                actions.add(new MenuAction(R.string.pcview_menu_eol, R.drawable.ic_m3_info, new Runnable() {
                    @Override
                    public void run() {
                        HelpLauncher.launchGameStreamEolFaq(PcView.this);
                    }
                }));
            }

            actions.add(new MenuAction(R.string.pcview_menu_app_list, R.drawable.ic_m3_apps, new Runnable() {
                @Override
                public void run() {
                    doAppList(snapshot, false, true);
                }
            }));
        }

        actions.add(new MenuAction(R.string.pcview_menu_test_network, R.drawable.ic_m3_speed, new Runnable() {
            @Override
            public void run() {
                runNetworkTest();
            }
        }));
        actions.add(new MenuAction(R.string.pcview_menu_delete_pc, R.drawable.ic_m3_delete, new Runnable() {
            @Override
            public void run() {
                if (ActivityManager.isUserAMonkey()) {
                    LimeLog.info("Ignoring delete PC request from monkey");
                    return;
                }
                UiHelper.displayDeletePcConfirmationDialog(
                        PcView.this,
                        snapshot.getRecord().getIdentity()
                                .getAdvertisedName(),
                        new Runnable() {
                            @Override
                            public void run() {
                                if (managerBinder == null) {
                                    UiToast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), UiToast.LENGTH_LONG).show();
                                    return;
                                }
                                removeComputer(
                                        computer.getSnapshot());
                            }
                        },
                        null);
            }
        }));
        actions.add(new MenuAction(R.string.pcview_menu_details, R.drawable.ic_m3_info, new Runnable() {
            @Override
            public void run() {
                Dialog.displayDialog(
                        PcView.this,
                        getResources().getString(R.string.title_details),
                        HostDetailsTextFormatter.format(snapshot),
                        false);
            }
        }));
        return actions;
    }

    private static final class MenuAction {
        public final int labelResId;
        public final int iconResId;
        public final Runnable runnable;

        MenuAction(int labelResId, int iconResId, Runnable runnable) {
            this.labelResId = labelResId;
            this.iconResId = iconResId;
            this.runnable = runnable;
        }
    }

    private static int hostStatusResource(
            HostConnectionState.Reachability reachability) {
        switch (reachability) {
            case ONLINE:
                return R.string.pcview_menu_header_online;
            case OFFLINE:
                return R.string.pcview_menu_header_offline;
            case UNKNOWN:
                return R.string.pcview_menu_header_unknown;
            default:
                throw new AssertionError(
                        "Unhandled host reachability: " + reachability);
        }
    }

    private void removeComputer(HostRuntimeSnapshot snapshot) {
        HostId hostId = snapshot.getRecord().getIdentity().getId();
        managerBinder.removeHost(hostId);

        new DiskAssetLoader(this).deleteAssetsForComputer(
                hostId.getValue());

        hiddenAppRepository.delete(hostId);

        for (int i = 0; i < pcGridAdapter.getCount(); i++) {
            ComputerObject computer = (ComputerObject) pcGridAdapter.getItem(i);

            if (hostId.equals(computer.getSnapshot().getRecord()
                    .getIdentity().getId())) {
                // Disable or delete shortcuts referencing this PC
                shortcutHelper.disableComputerShortcut(
                        snapshot.getRecord().getIdentity(),
                        getResources().getString(R.string.scut_deleted_pc));

                pcGridAdapter.removeComputer(computer);
                pcGridAdapter.notifyDataSetChanged();
                refreshHostScreen();

                if (pcGridAdapter.getCount() == 0) {
                    managerHasKnownHosts = false;
                    updateNoPcFoundVisibility();
                }

                break;
            }
        }
    }

    private void updateComputer(HostRuntimeSnapshot snapshot) {
        ComputerObject existingEntry = null;
        HostId hostId = snapshot.getRecord().getIdentity().getId();
        managerHasKnownHosts = true;
        hostListReady = true;

        for (int i = 0; i < pcGridAdapter.getCount(); i++) {
            ComputerObject computer = (ComputerObject) pcGridAdapter.getItem(i);

            // Check if this is the same computer
            if (hostId.equals(computer.getSnapshot().getRecord()
                    .getIdentity().getId())) {
                existingEntry = computer;
                break;
            }
        }

        if (existingEntry != null) {
            // Replace the information in the existing entry
            existingEntry.update(snapshot);
        }
        else {
            // Add a new entry
            pcGridAdapter.addComputer(new ComputerObject(snapshot));
        }

        // Notify the view that the data has changed
        pcGridAdapter.notifyDataSetChanged();
        updateNoPcFoundVisibility();
    }

    private void updateNoPcFoundVisibilityOnUiThread() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                updateNoPcFoundVisibility();
            }
        });
    }

    private void updateNoPcFoundVisibility() {
        refreshHostScreen();
    }

    private void refreshHostScreen() {
        if (hostScreenRenderer == null || pcGridAdapter == null) {
            return;
        }
        ArrayList<HostRuntimeSnapshot> hosts = new ArrayList<>();
        Map<String, RecentStreamSession> sessions = new HashMap<>();
        for (int index = 0; index < pcGridAdapter.getCount(); index++) {
            ComputerObject computer =
                    (ComputerObject) pcGridAdapter.getItem(index);
            HostRuntimeSnapshot snapshot = computer.getSnapshot();
            hosts.add(snapshot);
            String hostId = snapshot.getRecord().getIdentity().getId().getValue();
            RecentStreamSession session = streamLauncher == null ? null : streamLauncher.findRecentSession(hostId);
            if (session != null) {
                sessions.put(hostId, session);
            }
        }
        // The manager reports its persisted host count before it publishes
        // the initial snapshots. Until those snapshots arrive, leave the
        // host area empty rather than presenting an incorrect status.
        boolean showEmptyState = hostListReady &&
                !managerHasKnownHosts && hosts.isEmpty();
        hostScreenRenderer.updateHosts(
                hosts,
                showEmptyState,
                sessions,
                streamLauncher == null ? null : streamLauncher.lastHostId(),
                managerInitializationFailed);
    }

    public static final class ComputerObject {
        private HostRuntimeSnapshot snapshot;

        public ComputerObject(HostRuntimeSnapshot snapshot) {
            update(snapshot);
        }

        public HostRuntimeSnapshot getSnapshot() {
            return snapshot;
        }

        private void update(HostRuntimeSnapshot snapshot) {
            this.snapshot = java.util.Objects.requireNonNull(
                    snapshot,
                    "snapshot");
        }

        @Override
        public String toString() {
            return snapshot.getRecord().getIdentity().getDisplayName();
        }
    }

}
