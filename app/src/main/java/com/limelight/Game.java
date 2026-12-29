package com.limelight;

import com.limelight.binding.input.AndroidInputDeviceRegistration;
import com.limelight.binding.input.AndroidKeyboardInputHost;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.input.GameInputDevice;
import com.limelight.binding.input.KeyboardInputController;
import com.limelight.binding.input.KeyboardInputSink;
import com.limelight.binding.input.PointerInputSink;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.binding.input.ImeContentCallback;
import com.limelight.binding.input.StreamInputGateway;
import com.limelight.binding.input.StreamInputGatewayRegistry;
import com.limelight.binding.input.StreamInputController;
import com.limelight.binding.input.StreamInputLifecycleController;
import com.limelight.binding.input.StreamInputSuppressionHost;
import com.limelight.binding.input.protocol.NvConnectionPointerInputSink;
import com.limelight.binding.input.protocol.NvConnectionKeyboardInputSink;
import com.limelight.binding.input.capture.AndroidStreamInputCaptureController;
import com.limelight.binding.input.driver.UsbDriverService;
import com.limelight.binding.input.driver.UsbDriverServiceEndpoint;
import com.limelight.binding.input.driver.UsbDriverSessionController;
import com.limelight.binding.input.evdev.EvdevListener;
import com.limelight.binding.input.pointer.ExternalPointerInputController;
import com.limelight.binding.input.touch.DirectContactInputController;
import com.limelight.binding.input.touch.TouchInputController;
import com.limelight.binding.input.touch.TouchInputMode;
import com.limelight.binding.input.virtual_controller.keyboard.AndroidVirtualControlsFactory;
import com.limelight.binding.input.virtual_controller.keyboard.StreamVirtualControlsController;
import com.limelight.binding.input.virtual_controller.keyboard.VirtualControlEditMode;
import com.limelight.binding.video.DecoderCrashTracker;
import com.limelight.computers.http.android.AndroidNvHttpClientFactory;
import com.limelight.computers.session.DeferredHostQuitController;
import com.limelight.computers.session.HostQuitUseCase;
import com.limelight.computers.session.NvHttpHostQuitBackend;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.StreamSessionController;
import com.limelight.computers.http.HostHttpTarget;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.platform.AndroidDisplayCompat;
import com.limelight.settings.SettingsRepository;
import com.limelight.settings.input.InputSettingsUpdate;
import com.limelight.settings.controller.ControllerSettingsUpdate;
import com.limelight.settings.virtualcontrols.VirtualControlSettingsUpdate;
import com.limelight.settings.SettingsKeyCatalog;
import com.limelight.settings.SettingsRepositorySnapshot;
import com.limelight.settings.audio.StreamAudioSettingsState;
import com.limelight.settings.controller.ControllerSettingsState;
import com.limelight.settings.input.InputSettings;
import com.limelight.settings.input.InputSettingsState;
import com.limelight.settings.runtime.StreamSettingsSession;
import com.limelight.settings.stream.StreamDecoderSettings;
import com.limelight.settings.stream.StreamDisplaySettings;
import com.limelight.settings.stream.StreamVideoSettings;
import com.limelight.settings.stream.StreamVideoSettingsState;
import com.limelight.settings.stream.StreamVideoSettingsUpdate;
import com.limelight.settings.transfer.TransferSettings;
import com.limelight.settings.ui.GameMenuCardLayoutRepository;
import com.limelight.settings.ui.SettingsGameMenuCardLayoutRepository;
import com.limelight.shortcuts.GameMenuShortcutRepository;
import com.limelight.shortcuts.android.SharedPreferencesGameMenuShortcutRepository;
import com.limelight.settings.ui.StreamUiSettings;
import com.limelight.settings.ui.StreamUiSettingsState;
import com.limelight.settings.ui.StreamUiSettingsUpdate;
import com.limelight.settings.virtualcontrols.VirtualControlSettings;
import com.limelight.settings.virtualcontrols.VirtualControlSettingsState;
import com.limelight.virtualcontrols.layout.VirtualControlLayoutRepository;
import com.limelight.virtualcontrols.layout.android.AndroidVirtualControlLayoutRepository;
import com.limelight.virtualcontrols.action.VirtualControlAction;
import com.limelight.ui.gamemenu.GameMenuHost;
import com.limelight.ui.gamemenu.AndroidGameMenuController;
import com.limelight.ui.gamemenu.AndroidDeviceBatteryProvider;
import com.limelight.ui.gamemenu.GameMenuHostProvider;
import com.limelight.ui.gamemenu.GameMenuState;
import com.limelight.ui.gamemenu.StreamGameMenuHost;
import com.limelight.ui.clipboard.RemoteClipboardFileTransferController;
import com.limelight.ui.performance.PerformanceOverlayRuntimeState;
import com.limelight.ui.performance.PerformanceOverlayConfiguration;
import com.limelight.ui.performance.StreamPerformanceOverlayController;
import com.limelight.ui.stream.AndroidStreamConnectionMessages;
import com.limelight.ui.stream.AndroidPreparedStreamRenderHost;
import com.limelight.ui.stream.AndroidStreamConnectingIndicator;
import com.limelight.ui.stream.AndroidStreamConnectionWarningPresenter;
import com.limelight.ui.stream.AndroidStreamDisplayController;
import com.limelight.ui.stream.AndroidExternalDisplayController;
import com.limelight.ui.stream.AndroidStreamFailureDiagnosticsFactory;
import com.limelight.ui.stream.AndroidStreamHdrModeController;
import com.limelight.ui.stream.AndroidStreamLaunchReporterFactory;
import com.limelight.ui.stream.AndroidStreamMicrophoneControllerFactory;
import com.limelight.ui.stream.AndroidStreamNativeCursorController;
import com.limelight.ui.stream.AndroidStreamOverlayVisibilityHost;
import com.limelight.ui.stream.AndroidStreamPictureInPictureController;
import com.limelight.ui.stream.AndroidStreamSessionUiEffectsHost;
import com.limelight.ui.stream.AndroidStreamSessionPresentationHost;
import com.limelight.ui.stream.AndroidStreamSystemUiController;
import com.limelight.ui.stream.StreamControllerFeedbackHost;
import com.limelight.ui.stream.StreamDisplayRefreshPolicy;
import com.limelight.ui.stream.StreamHdrRequestPolicy;
import com.limelight.ui.stream.StreamLaunchReporter;
import com.limelight.ui.stream.StreamMediaResourceOwner;
import com.limelight.ui.stream.StreamMicrophoneController;
import com.limelight.ui.stream.StreamOverlayVisibilityController;
import com.limelight.ui.stream.StreamRenderSurfaceController;
import com.limelight.ui.stream.StreamSessionCallbackRouter;
import com.limelight.ui.stream.StreamSessionConfigurationPlanner;
import com.limelight.ui.stream.StreamSessionPresentationController;
import com.limelight.ui.stream.StreamSessionUiEffects;
import com.limelight.ui.stream.StreamWifiLockController;
import com.limelight.ui.GameGestures;
import com.limelight.ui.StreamWindowPolicy;
import com.limelight.ui.StreamUiActions;
import com.limelight.ui.StreamView;
import com.limelight.ui.floatingview.StreamFloatingControlController;
import com.limelight.ui.hosts.HostQuitMessageResolver;
import com.limelight.stream.launch.PendingStreamReconnect;
import com.limelight.stream.launch.PendingStreamReconnectStore;
import com.limelight.stream.launch.PendingClipboardFilePull;
import com.limelight.stream.launch.PendingClipboardFilePullStore;
import com.limelight.stream.launch.StreamLaunchRequest;
import com.limelight.stream.launch.android.AndroidPendingStreamReconnectMapper;
import com.limelight.stream.launch.android.AndroidPreparedStreamSession;
import com.limelight.stream.launch.android.AndroidStreamLaunchContract;
import com.limelight.stream.launch.android.AndroidStreamSessionCoordinator;
import com.limelight.stream.launch.android.StreamHealthMonitor;
import com.limelight.stream.launch.android.StreamRecoveryActivity;
import com.limelight.stream.launch.android.PlayerRecovery;
import com.limelight.utils.BackNavigationRegistration;
import com.limelight.utils.Dialog;
import com.limelight.utils.StreamOrientationController;
import com.limelight.utils.StreamOrientationRequest.ManualOrientation;
import com.limelight.utils.StreamOrientationRequest;
import com.limelight.utils.UiHelper;
import android.annotation.SuppressLint;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.app.AlertDialog;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnGenericMotionListener;
import android.view.View.OnTouchListener;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import com.limelight.utils.UiToast;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.List;

public abstract class Game extends BaseActivity implements OnGenericMotionListener,
        OnTouchListener, EvdevListener,
        GameGestures, StreamInputGateway, PlayerRecovery.Host,
        StreamUiActions, GameMenuHostProvider,
        StreamGameMenuHost.Actions,
        UsbDriverService.UsbDriverStateListener, View.OnKeyListener {
    private static final long KEY_CHORD_UP_DELAY_MS = 25;

    private StreamInputController streamInputController;
    private StreamInputLifecycleController inputLifecycleController;
    private InputSettingsState inputSettingsState;

    private static final int SOFT_KEYBOARD_SHOW_RETRY_MS = 50;

    private ControllerHandler controllerHandler;
    private ControllerSettingsState controllerSettingsState;
    private StreamAudioSettingsState streamAudioSettingsState;
    private StreamUiSettingsState streamUiSettingsState;
    private VirtualControlSettingsState virtualControlSettingsState;
    private VirtualControlLayoutRepository virtualControlLayoutRepository;
    private KeyboardInputController keyboardInputController;
    private StreamVirtualControlsController virtualControlsController;

    private StreamDisplaySettings streamDisplaySettings;
    private StreamDecoderSettings streamDecoderSettings;
    private StreamDecoderSettings.FramePacing
            effectiveFramePacing;
    private StreamVideoSettings streamVideoSettings;
    private StreamVideoSettingsState streamVideoSettingsState;
    private TransferSettings transferSettings;
    private SettingsRepository settingsRepository;
    private StreamSettingsSession streamSettingsSession;
    private SettingsRepositorySnapshot settingsAtPause;
    private GameMenuCardLayoutRepository
            gameMenuCardLayoutRepository;
    private GameMenuShortcutRepository
            gameMenuShortcutRepository;
    private AndroidGameMenuController gameMenuController;
    private AndroidDeviceBatteryProvider deviceBatteryProvider;
    private GameMenuHost gameMenuHost;
    private DecoderCrashTracker decoderCrashTracker;

    private NvConnection conn;
    private StreamSessionController sessionController;
    private StreamSessionCallbackRouter sessionCallbackRouter;
    private StreamSessionPresentationController
            sessionPresentationController;
    private StreamLaunchReporter launchReporter;
    private StreamSessionUiEffects sessionUiEffects;
    private AndroidStreamSystemUiController systemUiController;
    private StreamMicrophoneController microphoneController;
    private AndroidStreamConnectingIndicator connectingIndicator;
    private RemoteClipboardFileTransferController
            clipboardFileTransferController;
    private final ActivityResultLauncher<Intent>
            clipboardDirectoryLauncher = registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> handleClipboardDirectoryResult(
                            result.getResultCode(),
                            result.getData()));
    private AndroidStreamPictureInPictureController
            pictureInPictureController;
    private String pcName;
    private String appName;
    private String streamHost;
    private long streamStartElapsedMs;
    private PlayerRecovery recovery;
    private boolean streamForeground;
    private boolean recoverOnResume;
    private NvApp app;
    private volatile boolean sessionDependenciesReady;
    private boolean initialVirtualControlsPending;

    private AndroidStreamInputCaptureController
            inputCaptureController;
    private StreamView streamView;
    private final Runnable toggleKeyboardWhenFocused =
            this::toggleKeyboard;
    private final Runnable showSoftKeyboardRetry = () -> {
        if (!canPresentSessionUi() ||
                streamView == null ||
                !streamView.isImeActive()) {
            return;
        }
        InputMethodManager inputManager =
                (InputMethodManager) getSystemService(
                        Context.INPUT_METHOD_SERVICE);
        streamView.requestFocus();
        inputManager.showSoftInput(
                streamView,
                0);
    };
    private AndroidStreamNativeCursorController nativeCursorController;
    private AndroidPreparedStreamSession preparedSession;
    private AndroidStreamSessionCoordinator streamSessionCoordinator;

    private TextView notificationOverlayView;
    private View videoBlankingOverlay;
    private boolean videoHidden;
    private StreamOverlayVisibilityController
            overlayVisibilityController;
    private StreamPerformanceOverlayController
            performanceOverlayController;
    private StreamFloatingControlController
            floatingControlController;

    private StreamMediaResourceOwner mediaResourceOwner;
    private AndroidStreamHdrModeController hdrModeController;
    private StreamRenderSurfaceController
            renderSurfaceController;
    private AndroidExternalDisplayController
            externalDisplayController;

    private StreamWifiLockController wifiLockController;

    private UsbDriverSessionController usbDriverSessionController;
    private final ServiceConnection usbDriverServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            UsbDriverService.UsbDriverBinder binder =
                    (UsbDriverService.UsbDriverBinder) iBinder;
            UsbDriverSessionController sessionController =
                    usbDriverSessionController;
            if (sessionController != null) {
                sessionController.onConnected(
                        new UsbDriverServiceEndpoint(
                                binder,
                                controllerSettingsState,
                                controllerHandler,
                                Game.this));
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            UsbDriverSessionController sessionController =
                    usbDriverSessionController;
            if (sessionController != null) {
                sessionController.onDisconnected();
            }
        }
    };

    private FrameLayout streamContentRoot;
    private FrameLayout virtualControlsRoot;
    private int virtualControlViewportWidth;
    private int virtualControlViewportHeight;
    private final View.OnLayoutChangeListener
            virtualControlLayoutListener =
            (view, left, top, right, bottom,
             oldLeft, oldTop, oldRight, oldBottom) -> {
                int width = right - left;
                int height = bottom - top;
                if (width <= 0 || height <= 0 ||
                        (width == virtualControlViewportWidth &&
                                height == virtualControlViewportHeight)) {
                    return;
                }
                boolean orientationChanged =
                        virtualControlViewportWidth > 0 &&
                                virtualControlViewportHeight > 0 &&
                                (virtualControlViewportWidth >
                                        virtualControlViewportHeight) !=
                                        (width > height);
                virtualControlViewportWidth = width;
                virtualControlViewportHeight = height;
                if (orientationChanged &&
                        virtualControlsController != null) {
                    virtualControlsController.refreshCreatedLayouts();
                }
                showInitialVirtualControlsIfReady();
            };

    private HostHttpTarget streamHttpTarget;
    private HostQuitUseCase.Backend pendingHostQuitBackend;
    private boolean hostQuitRequested;
    private ConnectivityManager connManager;

    private BackNavigationRegistration backNavigationRegistration;
    private StreamInputGatewayRegistry.Registration inputGatewayRegistration;
    private boolean showSoftKeyboardWhenFocused;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // We don't want a title bar
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        systemUiController = new AndroidStreamSystemUiController(
                this,
                this::isSessionConnected);
        addOnMultiWindowModeChangedListener(
                info -> handleMultiWindowModeChanged(
                        info.isInMultiWindowMode()));

        // Change volume button behavior
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        streamSessionCoordinator =
                ((MoonlightApplication) getApplication())
                        .getStreamSessionCoordinator();
        preparedSession = streamSessionCoordinator.claim(
                getIntent().getStringExtra(
                        AndroidStreamLaunchContract
                                .EXTRA_SESSION_TOKEN),
                () -> {
                    if (!isFinishing() && !isDestroyed()) {
                        UiToast.makeText(this, R.string.conn_preparation_timeout, UiToast.LENGTH_SHORT).show();
                        finish();
                    }
                });
        if (preparedSession == null) {
            LimeLog.severe(
                    "Stream Activity started without a prepared session");
            finish();
            return;
        }

        // The prepared session already contains the definitive stream
        // orientation. Apply it before inflating any stream-owned view so
        // the first surface, cursor, and virtual-control layout are all
        // created against the correct window geometry. Runtime rotation
        // policy is applied after the session is presented.
        streamVideoSettings = preparedSession.getVideoSettings();
        StreamOrientationController.applyInitialGameOrientation(
                this,
                streamVideoSettings.isPortrait());

        // Inflate the content only after the launch orientation is known.
        setContentView(R.layout.activity_game);

        connManager=(ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);

        recovery = new PlayerRecovery(this, this, streamSessionCoordinator, preparedSession.getRequest(),
                getIntent().getIntExtra(AndroidStreamLaunchContract.EXTRA_RECOVERY_ATTEMPTS, 0));
        backNavigationRegistration =
                BackNavigationRegistration.register(this, this::handleStreamBackPressed);
        bindSession(false);
    }

    /** Rebuild only objects that hold a particular transport, decoder or input sink. */
    @SuppressLint("ClickableViewAccessibility")
    private void bindSession(boolean replacement) {
        connectingIndicator =
                new AndroidStreamConnectingIndicator(this);

        settingsRepository = preparedSession.getSettingsRepository();
        gameMenuCardLayoutRepository =
                new SettingsGameMenuCardLayoutRepository(
                        settingsRepository);
        gameMenuShortcutRepository =
                new SharedPreferencesGameMenuShortcutRepository(
                        this);
        gameMenuController = new AndroidGameMenuController(this);
        deviceBatteryProvider = new AndroidDeviceBatteryProvider(this);
        streamVideoSettingsState =
                preparedSession.getVideoSettingsState();
        streamAudioSettingsState =
                preparedSession.getAudioSettingsState();
        streamUiSettingsState = preparedSession.getUiSettingsState();
        streamDisplaySettings = preparedSession.getDisplaySettings();
        streamDecoderSettings = preparedSession.getDecoderSettings();
        effectiveFramePacing =
                preparedSession.getEffectiveFramePacing();
        transferSettings = preparedSession.getTransferSettings();
        inputSettingsState = preparedSession.getInputSettingsState();
        controllerSettingsState =
                preparedSession.getControllerSettingsState();
        virtualControlSettingsState =
                preparedSession.getVirtualControlSettingsState();
        virtualControlLayoutRepository =
                new AndroidVirtualControlLayoutRepository(this);
        streamSettingsSession = createStreamSettingsSession();
        gameMenuHost = new StreamGameMenuHost(
                streamSettingsSession,
                gameMenuCardLayoutRepository,
                gameMenuShortcutRepository,
                gameMenuController,
                this);
        decoderCrashTracker = preparedSession.getDecoderCrashTracker();

        boolean useEntireDisplay =
                StreamWindowPolicy.shouldUseEntireDisplay(
                        streamDisplaySettings.isStretchVideo(),
                        streamDisplaySettings
                                .isDisplayCutoutEnabled(),
                        streamDisplaySettings.isNativeResolution(),
                        AndroidStreamDisplayController
                                .matchesPhysicalDisplayMode(
                                        this,
                                        streamDisplaySettings
                                                .getStreamWidth(),
                                        streamDisplaySettings
                                                .getStreamHeight()));
        streamContentRoot = findViewById(R.id.streamContentRoot);
        virtualControlsRoot = findViewById(R.id.virtualControlsRoot);
        UiHelper.configureStreamWindowInsets(
                this,
                useEntireDisplay,
                streamContentRoot);
        // Listen for non-touch events on the game surface
        streamView = findViewById(R.id.surfaceView);
        videoBlankingOverlay = findViewById(
                R.id.videoBlankingOverlay);
        streamView.setOnGenericMotionListener(this);
        streamView.setOnKeyListener(this);
        streamView.setInputGateway(this);

        FrameLayout.LayoutParams params =
                (FrameLayout.LayoutParams) streamView.getLayoutParams();
        params.gravity = resolvePhysicalStreamGravity(
                streamDisplaySettings.getGravity(),
                params.gravity);

        // Listen for touch events on the background touch view to enable trackpad mode
        // to work on areas outside of the StreamView itself. We use a separate View
        // for this rather than just handling it at the Activity level, because that
        // allows proper touch splitting, which the OSC relies upon.
        View backgroundTouchView = findViewById(R.id.backgroundTouchView);
        backgroundTouchView.setOnTouchListener(this);
        videoBlankingOverlay.setOnTouchListener(this);

        virtualControlsRoot.addOnLayoutChangeListener(
                virtualControlLayoutListener);
        nativeCursorController =
                new AndroidStreamNativeCursorController(
                        this,
                        streamView,
                        streamContentRoot,
                        inputSettingsState.get()
                                .isAbsoluteMouseMode(),
                        streamDecoderSettings.getWidth(),
                        streamDecoderSettings.getHeight());

        // Request unbuffered input event dispatching for all input classes we handle here.
        // Without this, input events are buffered to be delivered in lock-step with VBlank,
        // artificially increasing input latency while streaming.
        streamView.requestUnbufferedDispatch(
                InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
        );
        backgroundTouchView.requestUnbufferedDispatch(
                InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
        );
        videoBlankingOverlay.requestUnbufferedDispatch(
                InputDevice.SOURCE_CLASS_POINTER |
                InputDevice.SOURCE_CLASS_POSITION);

        notificationOverlayView = findViewById(R.id.notificationOverlay);

        performanceOverlayController =
                new StreamPerformanceOverlayController(
                        this,
                        streamUiSettingsState,
                        this::createPerformanceOverlayConfiguration,
                        this::createPerformanceOverlayRuntimeState,
                        () -> showGameMenu(null));

        inputCaptureController =
                AndroidStreamInputCaptureController.create(
                        this,
                        this);

        streamView.setOnCapturedPointerListener(
                this::handleMotionEvent);

        // Warn the user if they're on a metered connection
        ConnectivityManager connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connMgr.isActiveNetworkMetered()) {
            displayTransientMessage(getResources().getString(R.string.conn_metered));
        }

        wifiLockController =
                preparedSession.getWifiLockController();

        StreamLaunchRequest launchRequest =
                preparedSession.getRequest();
        appName = launchRequest.getAppName();
        pcName = launchRequest.getHostName();

        String host = launchRequest.getHostAddress();
        streamHost = host;
        int port = launchRequest.getHostPort();
        int httpsPort = launchRequest.getHttpsPort();
        String uniqueId = launchRequest.getClientId();
        app = new NvApp(
                appName,
                launchRequest.getAppId(),
                launchRequest.supportsHdr());

        X509Certificate serverCert = null;
        try {
            byte[] derCertData =
                    launchRequest.getServerCertificate();
            if (derCertData != null) {
                serverCert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(derCertData));
            }
        } catch (CertificateException e) {
            LimeLog.warning(
                    "Unable to parse the pinned host certificate",
                    e);
        }

        pictureInPictureController =
                new AndroidStreamPictureInPictureController(
                        this,
                        streamView,
                        streamDecoderSettings.getWidth(),
                        streamDecoderSettings.getHeight(),
                        streamUiSettingsState
                                .get()
                                .isPictureInPictureEnabled(),
                        appName,
                        pcName);

        showHdrRequestWarning(preparedSession.getHdrWarning());
        mediaResourceOwner =
                preparedSession.getMediaResourceOwner();
        hdrModeController = new AndroidStreamHdrModeController(
                this,
                mediaResourceOwner,
                this::isHdrHighBrightnessEnabled);

        AndroidStreamDisplayController displayController =
                new AndroidStreamDisplayController(
                        this,
                        streamView,
                        streamDecoderSettings,
                        streamDisplaySettings,
                        streamVideoSettings);
        AndroidStreamDisplayController.Preparation
                displayPreparation =
                displayController.prepare(
                        streamDecoderSettings.getFramePacing());
        float displayRefreshRate = displayPreparation
                .getEffectiveDisplayRefreshRate();
        LimeLog.info("Display refresh rate: "+displayRefreshRate);
        mediaResourceOwner.setAppVsyncOffsetNanos(
                AndroidDisplayCompat.getActivityDisplay(this)
                        .getAppVsyncOffsetNanos());
        showStreamConfigurationWarnings(
                preparedSession.getWarnings());
        if (effectiveFramePacing !=
                streamDecoderSettings.getFramePacing()) {
            LimeLog.info(
                    "Using balanced frame pacing for incompatible display refresh rate");
        }

        streamHttpTarget = new HostHttpTarget(
                host,
                port,
                httpsPort,
                uniqueId,
                serverCert);
        conn = preparedSession.getConnection();
        PointerInputSink pointerInputSink =
                new NvConnectionPointerInputSink(conn);
        KeyboardInputSink keyboardInputSink =
                new NvConnectionKeyboardInputSink(conn);
        DirectContactInputController directContactInputController =
                new DirectContactInputController(
                        streamView,
                        pointerInputSink);
        ExternalPointerInputController externalPointerInputController =
                new ExternalPointerInputController(
                        streamView,
                        pointerInputSink,
                        inputCaptureController.getProvider(),
                        directContactInputController,
                        inputSettingsState);
        clipboardFileTransferController =
                new RemoteClipboardFileTransferController(
                        this,
                        conn,
                        settingsRepository,
                        intent -> {
                            // Launching the system document picker temporarily
                            // stops Game. Remove any stale reconnect handoff so
                            // the launcher cannot reopen Game over DocumentsUI.
                            cancelPendingStreamBackExit();
                            getPendingStreamReconnectStore().clear();
                            clipboardDirectoryLauncher.launch(intent);
                        });
        Handler mainHandler = new Handler(Looper.getMainLooper());
        microphoneController =
                AndroidStreamMicrophoneControllerFactory.create(
                        this,
                        conn,
                        () -> {
                            streamSettingsSession.applyUi(StreamUiSettingsUpdate.microphoneEnabled(
                                    isMicUplinkActive()));
                            gameMenuController.refreshMicrophoneState();
                        },
                        mainHandler::post);
        StreamSessionPresentationController.Diagnostics
                failureDiagnostics =
                AndroidStreamFailureDiagnosticsFactory.create(
                        mainHandler);
        launchReporter = AndroidStreamLaunchReporterFactory.create(
                this,
                pcName,
                getIntent().getStringExtra(
                        AndroidStreamLaunchContract.EXTRA_HOST_ID),
                app,
                appName != null);
        sessionUiEffects = new StreamSessionUiEffects(
                new AndroidStreamSessionUiEffectsHost(
                        this,
                        inputCaptureController,
                        this::isGameModeIntegrationDisabled),
                mainHandler);
        TouchInputController touchInputController =
                new TouchInputController(
                        this,
                        streamView,
                        pointerInputSink,
                        directContactInputController,
                        inputSettingsState,
                        new TouchInputController.Host() {
                            @Override
                            public void showSoftKeyboard() {
                                showKeyboard();
                            }

                            @Override
                            public void onViewportChanged() {
                                nativeCursorController.refreshOverlayGeometry();
                            }
                        });
        // Keep the locally rendered host cursor on the same coordinate path
        // as every absolute position packet. The controller itself decides
        // whether the overlay is currently enabled.
        conn.setMousePositionListener(
                nativeCursorController::updatePositionFromReference);
        controllerHandler = new ControllerHandler(
                this,
                conn,
                this,
                controllerSettingsState);
        keyboardInputController = new KeyboardInputController(
                new KeyboardTranslator(),
                controllerHandler,
                keyboardInputSink,
                pointerInputSink,
                inputSettingsState,
                new AndroidKeyboardInputHost(
                        this,
                        inputCaptureController,
                        this::cancelPendingStreamBackExit,
                        toggleGrab,
                        this::switchMouseLocalCursor));
        streamInputController = new StreamInputController(
                controllerHandler,
                externalPointerInputController,
                touchInputController,
                inputSettingsState,
                new StreamInputSuppressionHost(
                        this::isTouchscreenInputSuppressed));
        InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        AndroidInputDeviceRegistration keyboardRegistration =
                AndroidInputDeviceRegistration.register(
                        inputManager,
                        keyboardInputController);
        inputLifecycleController =
                new StreamInputLifecycleController(
                        streamInputController,
                        controllerHandler,
                        keyboardRegistration);

        virtualControlsController =
                new StreamVirtualControlsController(
                        new AndroidVirtualControlsFactory(
                                controllerHandler,
                                virtualControlsRoot,
                                this,
                                inputSettingsState,
                                virtualControlSettingsState,
                                virtualControlLayoutRepository,
                                this,
                                this));

        overlayVisibilityController =
                new StreamOverlayVisibilityController(
                        new AndroidStreamOverlayVisibilityHost(
                                this,
                                virtualControlsController,
                                performanceOverlayController,
                                notificationOverlayView,
                                controllerHandler,
                                this::isGameModeIntegrationDisabled));

        AndroidStreamConnectionWarningPresenter warningPresenter =
                new AndroidStreamConnectionWarningPresenter(
                        this,
                        notificationOverlayView,
                        overlayVisibilityController);
        sessionPresentationController =
                new StreamSessionPresentationController(
                        new AndroidStreamSessionPresentationHost(
                                this,
                                streamView,
                                controllerHandler,
                                streamUiSettingsState,
                                streamDecoderSettings,
                                connectingIndicator,
                                warningPresenter,
                                hdrModeController,
                                nativeCursorController,
                                () -> {
                                    if (!isFinishing()) recovery.markTransportLost();
                                    stopConnection();
                                },
                                this::onSessionConnected,
                                this::recoverInterruptedStream),
                        failureDiagnostics,
                        AndroidStreamConnectionMessages.create(this),
                        MoonBridge::getPortFlagsFromTerminationErrorCode,
                        MoonBridge.ML_TEST_RESULT_INCONCLUSIVE);
        sessionCallbackRouter = new StreamSessionCallbackRouter(
                sessionPresentationController,
                new StreamControllerFeedbackHost(
                        controllerHandler,
                        controllerSettingsState,
                        performanceOverlayController),
                mainHandler);
        sessionController = preparedSession.getSessionController();

        if (controllerSettingsState
                .get()
                .isUsbDriverEnabled()) {
            usbDriverSessionController =
                    new UsbDriverSessionController(
                            new UsbDriverSessionController
                                    .ServiceBinding() {
                                @Override
                                public boolean bind() {
                                    return bindService(
                                            new Intent(
                                                    Game.this,
                                                    UsbDriverService.class),
                                            usbDriverServiceConnection,
                                            Service.BIND_AUTO_CREATE);
                                }

                                @Override
                                public void unbind() {
                                    unbindService(
                                            usbDriverServiceConnection);
                                }
                            });
            usbDriverSessionController.bind();
        }

        floatingControlController =
                createFloatingControlController();

        // The transport and decoder are already running on the staging
        // Surface. The real Surface performs a one-time ownership handoff.
        renderSurfaceController =
                new StreamRenderSurfaceController(
                        streamView.getHolder(),
                        streamDecoderSettings.getWidth(),
                        streamDecoderSettings.getHeight(),
                        streamDecoderSettings.getFps(),
                        displayPreparation
                                .getSelectedDisplayRefreshRate(),
                        StreamDisplayRefreshPolicy
                                .mayReduceRefreshRate(
                                        effectiveFramePacing,
                                        streamDecoderSettings
                                                .isRefreshRateReductionEnabled()),
                        displayPreparation
                                .isSystemManagedRefreshRate(),
                        new AndroidPreparedStreamRenderHost(
                                preparedSession,
                                sessionCallbackRouter,
                                performanceOverlayController,
                                sessionUiEffects,
                                () -> sessionDependenciesReady,
                                this::stopConnection));
        renderSurfaceController.bind();
        if (replacement) renderSurfaceController.adoptExistingSurface();

        //外接显示器模式
        if (streamDisplaySettings.isExternalDisplayEnabled()) {
            externalDisplayController =
                    new AndroidExternalDisplayController(
                            this,
                            streamView,
                            streamContentRoot);
            externalDisplayController
                    .showOnFirstSecondaryDisplay();
        }

        //强制体感
        setMotionForceGyro();

        //光标是否显示
        if (!inputCaptureController.isLocalCursorVisible() &&
                inputSettingsState
                        .get()
                        .isLocalSystemCursorEnabled()) {
            switchMouseLocalCursor();
        }
        sessionDependenciesReady = true;
        renderSurfaceController.startIfReady();
        if (replacement && streamForeground) inputLifecycleController.resume();
    }

    @Override
    protected boolean shouldEnableEdgeToEdge() {
        return false;
    }

    private StreamSettingsSession createStreamSettingsSession() {
        return new StreamSettingsSession(
                settingsRepository,
                inputSettingsState,
                controllerSettingsState,
                streamAudioSettingsState,
                streamVideoSettingsState,
                streamUiSettingsState,
                virtualControlSettingsState,
                new StreamSettingsSession.Effects() {
                    @Override
                    public void onInputSettingsChanged(
                            InputSettings previous,
                            InputSettings current) {
                        if (previous.isAbsoluteMouseMode() != current.isAbsoluteMouseMode()) {
                            if (conn != null) {
                                conn.setAbsoluteMousePositionMode(current.isAbsoluteMouseMode());
                            }
                            if (nativeCursorController != null) {
                                nativeCursorController.setEnabled(current.isAbsoluteMouseMode() ||
                                        floatingControlController != null &&
                                        floatingControlController.isMouseControlsVisible());
                            }
                        }
                        if (inputCaptureController != null &&
                                inputCaptureController.isLocalCursorVisible() != current.isLocalSystemCursorEnabled()) {
                            inputCaptureController.toggleLocalCursorVisibility();
                        }
                        if (streamInputController != null) {
                            streamInputController
                                    .onInputSettingsChanged(
                                            previous,
                                            current);
                        }
                    }

                    @Override
                    public void onBatteryReportingChanged() {
                        if (controllerHandler != null) {
                            controllerHandler
                                    .refreshBatteryReportingState();
                        }
                    }

                    @Override
                    public void onForceGyroEnabled() {
                        setMotionForceGyro();
                    }

                    @Override
                    public void onAdaptiveTriggerSettingsChanged() {
                        controllerHandler.refreshAdaptiveTriggerState();
                    }

                    @Override
                    public void onUiSettingsChanged(
                            StreamUiSettings previous,
                            StreamUiSettings current) {
                        applyStreamUiSettingsEffects(previous, current);
                    }

                    @Override
                    public void onVirtualControlSettingsReloaded() {
                        if (virtualControlsController != null) {
                            virtualControlsController
                                    .refreshCreatedLayouts();
                        }
                    }
                });
    }

    //显示隐藏虚拟特殊按键
    @Override
    public void toggleVirtualKeys(){
        if (virtualControlsController != null) {
            virtualControlsController.toggleVirtualKeys();
            streamSettingsSession.applyVirtualControls(
                    VirtualControlSettingsUpdate.showVirtualKeysOnStart(
                            virtualControlsController.isVirtualKeysVisible()));
        }
    }

    @Override
    public void toggleFullKeyboard(){
        if (virtualControlsController != null) {
            virtualControlsController.toggleFullKeyboard();
            streamSettingsSession.applyUi(StreamUiSettingsUpdate.fullKeyboardVisible(
                    virtualControlsController.isFullKeyboardVisible()));
        }
    }

    //显示隐藏虚拟手柄控制器
    @Override
    public void toggleVirtualGamepad(){
        if (virtualControlsController != null) {
            virtualControlsController.toggleVirtualGamepad();
            streamSettingsSession.applyController(ControllerSettingsUpdate.onscreenControllerEnabled(
                    virtualControlsController.isVirtualGamepadVisible()));
        }
    }

    @Override
    public void performStreamUiAction(VirtualControlAction action) {
        switch (action) {
            case TOGGLE_SOFT_KEYBOARD:
                if (!hasWindowFocus()) {
                    streamView.postDelayed(
                            toggleKeyboardWhenFocused,
                            10);
                }
                else {
                    toggleKeyboard();
                }
                break;
            case TOGGLE_VIRTUAL_KEYS:
                toggleVirtualKeys();
                break;
            case TOGGLE_FULL_KEYBOARD:
                toggleFullKeyboard();
                break;
            case TOGGLE_VIRTUAL_GAMEPAD:
                toggleVirtualGamepad();
                break;
            case TOGGLE_FLOATING_BUTTON:
                if (floatingControlController != null) {
                    streamSettingsSession.applyUi(StreamUiSettingsUpdate.floatingControlEnabled(
                            !floatingControlController.isVisible()));
                }
                break;
            case TOGGLE_PERFORMANCE_OVERLAY:
                showHUD();
                break;
            case OPEN_STREAM_MENU:
                showGameMenu(null);
                break;
        }
    }

    private void setPreferredOrientationForCurrentDisplay() {
        StreamVideoSettings videoSettings =
                streamVideoSettingsState.get();
        VirtualControlSettings virtualControlSettings =
                virtualControlSettingsState.get();
        StreamOrientationController.applyGameOrientation(
                this,
                new StreamOrientationRequest(
                        isVirtualControllerVisibleForOrientation(),
                        streamDisplaySettings.isNativeResolution(),
                        streamDisplaySettings.getStreamWidth(),
                        streamDisplaySettings.getStreamHeight(),
                        videoSettings.isPortrait(),
                        virtualControlSettings
                                .isAutomaticScreenOrientationEnabled(),
                        manualOrientation));
    }

    private boolean isVirtualControllerVisibleForOrientation() {
        if (virtualControlsController != null &&
                virtualControlsController.isVirtualGamepadCreated()) {
            return virtualControlsController.isVirtualGamepadVisible();
        }
        return controllerSettingsState
                .get()
                .isOnscreenControllerEnabled();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // The connection phase intentionally keeps the launcher's
        // orientation so its backdrop and progress UI remain upright.
        if (isSessionConnected()) {
            setPreferredOrientationForCurrentDisplay();
        }

        showInitialVirtualControlsIfReady();

        if (overlayVisibilityController != null) {
            overlayVisibilityController
                    .onPictureInPictureModeChanged(
                            isInPictureInPictureMode());
        }
    }

    @Override
    public boolean onPictureInPictureRequested() {
        // The stream controller sets auto-enter on the platform PiP parameters.
        return true;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        // We can't guarantee the state of modifiers keys which may have
        // lifted while focus was not on us. Clear the modifier state.
        if (keyboardInputController != null) {
            keyboardInputController.resetModifierState();
        }

        // With Android native pointer capture, capture is lost when focus is lost,
        // so it must be requested again when focus is regained.
        if (inputCaptureController != null) {
            inputCaptureController.onWindowFocusChanged(hasFocus);
        }
        if (conn != null) {
            conn.onWindowFocusChanged(hasFocus);
        }
        if (systemUiController != null) {
            systemUiController.onWindowFocusChanged(hasFocus);
        }
        if (hasFocus && showSoftKeyboardWhenFocused) {
            showSoftKeyboardWhenFocused = false;
            showKeyboard();
        }
    }

    private void cancelPendingUiCallbacks() {
        View decorView = getWindow().getDecorView();
        Handler handler = decorView.getHandler();
        if (handler != null) {
            handler.removeCallbacks(toggleGrab);
        }
        if (streamView != null) {
            streamView.removeCallbacks(toggleKeyboardWhenFocused);
            streamView.removeCallbacks(showSoftKeyboardRetry);
        }
    }

    private void handleMultiWindowModeChanged(
            boolean isInMultiWindowMode) {
        if (isSessionConnected()) {
            setPreferredOrientationForCurrentDisplay();
        }

        // In multi-window, we don't want to use the full-screen layout
        // flag. It will cause us to collide with the system UI.
        // This function will also be called for PiP so we can cover
        // that case here too.
        if (isInMultiWindowMode) {
            mediaResourceOwner.notifyVideoBackground();
        }
        else {
            mediaResourceOwner.notifyVideoForeground();
        }

        systemUiController.onMultiWindowModeChanged(
                isInMultiWindowMode);
        UiHelper.refreshStreamWindowInsets(this);
    }

    @Override
    protected void onDestroy() {
        if (recovery != null) recovery.destroy();
        unregisterInputGateway();
        releaseSessionBindings();
        if (systemUiController != null) systemUiController.destroy();
        if (backNavigationRegistration != null) backNavigationRegistration.unregister();
        streamSessionCoordinator = null;
        super.onDestroy();
    }

    private void releaseSessionBindings() {
        sessionDependenciesReady = false;
        if (virtualControlsRoot != null) {
            virtualControlsRoot.removeOnLayoutChangeListener(
                    virtualControlLayoutListener);
        }
        cancelPendingUiCallbacks();
        if (preparedSession != null &&
                sessionCallbackRouter != null &&
                performanceOverlayController != null) {
            preparedSession.detach(
                    sessionCallbackRouter,
                    performanceOverlayController);
        }
        if (sessionController != null) {
            sessionController.destroy();
            sessionController = null;
        }
        if (sessionCallbackRouter != null) {
            sessionCallbackRouter.destroy();
            sessionCallbackRouter = null;
        }
        if (sessionPresentationController != null) {
            sessionPresentationController.destroy();
            sessionPresentationController = null;
        }
        if (connectingIndicator != null) {
            connectingIndicator.destroy();
            connectingIndicator = null;
        }
        if (nativeCursorController != null) {
            nativeCursorController.destroy();
            nativeCursorController = null;
        }
        if (pictureInPictureController != null) {
            pictureInPictureController.destroy();
            pictureInPictureController = null;
        }
        if (overlayVisibilityController != null) {
            overlayVisibilityController.destroy();
            overlayVisibilityController = null;
        }
        if (renderSurfaceController != null) {
            renderSurfaceController.destroy();
            renderSurfaceController = null;
        }
        if (launchReporter != null) {
            launchReporter.destroy();
            launchReporter = null;
        }
        if (microphoneController != null) {
            microphoneController.destroy();
            microphoneController = null;
        }
        gameMenuHost = null;
        if (gameMenuController != null) {
            gameMenuController.destroy();
            gameMenuController = null;
        }
        if (inputLifecycleController != null) {
            inputLifecycleController.detachRouting();
            streamInputController = null;
        }
        if (sessionUiEffects != null) {
            sessionUiEffects.destroy();
            sessionUiEffects = null;
        }
        if (mediaResourceOwner != null) {
            mediaResourceOwner.destroy();
            mediaResourceOwner = null;
        }
        if (clipboardFileTransferController != null) {
            clipboardFileTransferController.destroy();
            clipboardFileTransferController = null;
        }
        if (performanceOverlayController != null) {
            performanceOverlayController.destroy();
            performanceOverlayController = null;
        }
        if (floatingControlController != null) {
            floatingControlController.destroy();
            floatingControlController = null;
        }
        if (virtualControlsController != null) {
            virtualControlsController.destroy();
            virtualControlsController = null;
        }
        if (hdrModeController != null) {
            hdrModeController.clearWindowState();
            hdrModeController = null;
        }

        if (externalDisplayController != null) {
            externalDisplayController.destroy();
            externalDisplayController = null;
        }

        if (usbDriverSessionController != null) {
            usbDriverSessionController.destroy();
            usbDriverSessionController = null;
        }

        if (inputLifecycleController != null) {
            inputLifecycleController.destroy();
            inputLifecycleController = null;
            controllerHandler = null;
            keyboardInputController = null;
        }

        if (wifiLockController != null) {
            wifiLockController.destroy();
            wifiLockController = null;
        }

        if (inputCaptureController != null) {
            inputCaptureController.destroy();
            inputCaptureController = null;
        }
        if (preparedSession != null &&
                streamSessionCoordinator != null) {
            streamSessionCoordinator.release(preparedSession);
            preparedSession = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        streamForeground = true;
        if (recovery != null) recovery.resume();
        if (recoverOnResume && !isInPictureInPictureMode()) {
            recoverOnResume = false;
            if (startNetworkRecovery()) return;
            UiToast.makeText(this, R.string.recovery_rejected, UiToast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (streamSettingsSession != null && settingsAtPause != null) {
            SettingsRepositorySnapshot currentSettings =
                    SettingsRepositorySnapshot.capture(
                            settingsRepository,
                            SettingsKeyCatalog.all());
            if (!settingsAtPause.equals(currentSettings)) {
                streamSettingsSession.refreshRuntimeSettings();
            }
            settingsAtPause = null;
        }

        if (inputLifecycleController != null) {
            inputLifecycleController.resume();
        }

    }

    @Override
    protected void onPause() {
        streamForeground = false;
        if (recovery != null) recovery.suspendPlayer();
        if (floatingControlController != null) {
            floatingControlController.cancelActiveInput();
        }
        if (settingsRepository != null) {
            settingsAtPause = SettingsRepositorySnapshot.capture(
                    settingsRepository,
                    SettingsKeyCatalog.all());
        }
        if (inputLifecycleController != null) {
            inputLifecycleController.pause(isFinishing());
        }

        if (isFinishing()) {
            // Ungrab input to prevent further input device notifications
            if (inputCaptureController != null) {
                inputCaptureController.setInputGrabbed(false);
            }
        }

        super.onPause();
    }

    @Override
    protected void onStop() {
        recoverOnResume = false;
        showSoftKeyboardWhenFocused = false;
        unregisterInputGateway();
        super.onStop();

        if (connectingIndicator != null) {
            connectingIndicator.dismiss();
        }
        Dialog.closeDialogs(this);

        if (virtualControlsController != null) {
            virtualControlsController.hideAll();
        }

        if (gameMenuController != null) {
            gameMenuController.dismiss();
        }

        if (clipboardFileTransferController != null &&
                clipboardFileTransferController.isSelectingDirectory()) {
            return;
        }

        if (recovery != null && recovery.isRecovering()) {
            finish();
            return;
        }

        if (conn != null) {
            int videoFormat =
                    mediaResourceOwner.getActiveVideoFormat();

            if (sessionPresentationController != null) {
                sessionPresentationController
                        .suppressFailurePresentation();
            }
            stopConnection();
            if (hostQuitRequested) {
                HostQuitUseCase.Backend backend =
                        pendingHostQuitBackend;
                pendingHostQuitBackend = null;
                hostQuitRequested = false;
                if (backend != null) {
                    scheduleDeferredHostQuit(
                            backend,
                            appName);
                }
            }
            if (streamExitReason != StreamExitReason.NETWORK_RECOVERY && streamUiSettingsState
                    .get()
                    .isLatencyToastEnabled()) {
                int averageEndToEndLat =
                        mediaResourceOwner
                                .getAverageEndToEndLatency();
                int averageDecoderLat =
                        mediaResourceOwner.getAverageDecoderLatency();
                String message = null;
                if (averageEndToEndLat > 0) {
                    message = getResources().getString(R.string.conn_client_latency)+" "+averageEndToEndLat+" ms";
                    if (averageDecoderLat > 0) {
                        message += " ("+getResources().getString(R.string.conn_client_latency_hw)+" "+averageDecoderLat+" ms)";
                    }
                }
                else if (averageDecoderLat > 0) {
                    message = getResources().getString(R.string.conn_hardware_latency)+" "+averageDecoderLat+" ms";
                }

                // Add the video codec to the post-stream toast
                if (message != null) {
                    message += " [";

                    if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H264) != 0) {
                        message += "H.264";
                    }
                    else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H265) != 0) {
                        message += "HEVC";
                    }
                    else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_AV1) != 0) {
                        message += "AV1";
                    }
                    else {
                        message += "UNKNOWN";
                    }

                    if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_10BIT) != 0) {
                        message += " HDR";
                    }

                    message += "]";
                }

                if (message != null) {
                    UiToast.makeText(this, message, UiToast.LENGTH_LONG).show();
                }
            }

            decoderCrashTracker.completeCleanly();
        }
        if (isChangingConfigurations() || streamExitReason == StreamExitReason.NETWORK_RECOVERY) {
            return;
        }
        if (shouldHandoffForAutoReconnect()) {
            PendingStreamReconnect reconnect =
                    AndroidPendingStreamReconnectMapper.fromIntent(
                            getIntent());
            if (reconnect != null) {
                finishForAutoReconnect(reconnect);
            }
            else {
                LimeLog.warning(
                        "Unable to preserve stream for auto-reconnect: " +
                                "launch identity is missing");
                finish();
            }
            return;
        }
        finish();
    }

    private boolean shouldHandoffForAutoReconnect() {
        return !isFinishing() &&
                streamVideoSettingsState != null &&
                streamVideoSettingsState
                        .get()
                        .getScreenOnPolicy() !=
                        StreamVideoSettings.ScreenOnPolicy.DISABLED;
    }

    private void finishForAutoReconnect(
            PendingStreamReconnect reconnect) {
        getPendingStreamReconnectStore().save(reconnect);
        streamExitReason = StreamExitReason.AUTO_RECONNECT;
        super.finish();
    }

    @Override
    public void finish() {
        if (streamExitReason == StreamExitReason.AUTO_RECONNECT ||
                streamExitReason == StreamExitReason.NETWORK_RECOVERY) {
            super.finish();
            return;
        }
        if (recovery != null) recovery.destroy();
        streamExitReason = StreamExitReason.USER;
        getPendingStreamReconnectStore().clear();
        getPendingClipboardFilePullStore().clear();
        super.finish();
        if (streamVideoSettingsState != null &&
                streamVideoSettingsState
                        .get()
                        .getScreenOnPolicy() ==
                        StreamVideoSettings
                                .ScreenOnPolicy
                                .CURRENT_SESSION) {
            streamSettingsSession.applyVideo(
                    StreamVideoSettingsUpdate.screenOnPolicy(
                            StreamVideoSettings
                                    .ScreenOnPolicy
                                    .DISABLED));
        }
    }

    private enum StreamExitReason {
        NONE,
        USER,
        NETWORK_RECOVERY,
        AUTO_RECONNECT
    }

    private StreamExitReason streamExitReason = StreamExitReason.NONE;

    private PendingStreamReconnectStore
            getPendingStreamReconnectStore() {
        return ((MoonlightApplication) getApplication())
                .getPendingStreamReconnectStore();
    }

    private PendingClipboardFilePullStore
            getPendingClipboardFilePullStore() {
        return ((MoonlightApplication) getApplication())
                .getPendingClipboardFilePullStore();
    }

    @Override
    protected void onStart() {
        super.onStart();
        unregisterInputGateway();
        inputGatewayRegistration =
                StreamInputGatewayRegistry.getInstance().register(this);
    }

    private final Runnable toggleGrab = new Runnable() {
        @Override
        public void run() {
            if (inputCaptureController != null) {
                inputCaptureController.toggleInputGrabbed();
            }
        }
    };

    private boolean consumeRecoveryKey(KeyEvent event) {
        if (recovery == null || !recovery.blocksInput() || event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_UP ||
                event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK &&
                event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) finish();
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return consumeRecoveryKey(event) || keyboardInputController.handleKeyDown(event) ||
                super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return consumeRecoveryKey(event) || keyboardInputController.handleKeyUp(event) ||
                super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean onKeyMultiple(int keyCode, int repeatCount, KeyEvent event) {
        return consumeRecoveryKey(event) || keyboardInputController.handleKeyMultiple(event) ||
                super.onKeyMultiple(keyCode, repeatCount, event);
    }

    @Override
    public void sendImeText(String text) {
        if (!isInputReady() ||
                !inputCaptureController.isInputGrabbed() ||
                text == null || text.isEmpty()) {
            return;
        }

        keyboardInputController.sendText(text);
    }

    @Override
    public void sendImeBackspace(int count) {
        sendImeKey((short) KeyboardTranslator.VK_BACK_SPACE, count);
    }

    @Override
    public void sendImeForwardDelete(int count) {
        sendImeKey((short) 0x2e, count);
    }

    @Override
    public boolean sendImeContent(
            android.net.Uri contentUri,
            ImeContentCallback callback) {
        if (!isInputReady() ||
                !inputCaptureController.isInputGrabbed() ||
                conn == null || contentUri == null) {
            return false;
        }

        boolean accepted = conn.sendClipboardImageForImePaste(
                contentUri,
                success -> {
                    if (success) {
                        sendImePasteShortcut();
                    }
                    callback.onComplete(success);
                });
        return accepted;
    }

    private void sendImePasteShortcut() {
        sendKeyEvent(new KeyEvent(
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_CTRL_LEFT));
        sendKeyEvent(new KeyEvent(
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_V));
        sendKeyEvent(new KeyEvent(
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_V));
        sendKeyEvent(new KeyEvent(
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_CTRL_LEFT));
    }

    private void sendImeKey(short keyCode, int count) {
        if (!isInputReady() ||
                !inputCaptureController.isInputGrabbed() ||
                count <= 0) {
            return;
        }

        keyboardInputController.sendRepeatedKey(keyCode, count);
    }

    @Override
    public void toggleKeyboard() {
        LimeLog.info("Toggling keyboard overlay");
        if (streamView.isImeActive()) {
            hideKeyboard();
        }
        else {
            showKeyboard();
        }
    }

    public void showKeyboard() {
        cancelPendingStreamBackExit();
        LimeLog.info("Showing keyboard overlay");
        final InputMethodManager inputManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        streamView.requestFocus();
        streamView.setImeActive(true);
        inputManager.restartInput(streamView);
        if (!inputManager.showSoftInput(
                streamView,
                0)) {
            streamView.removeCallbacks(showSoftKeyboardRetry);
            streamView.postDelayed(
                    showSoftKeyboardRetry,
                    SOFT_KEYBOARD_SHOW_RETRY_MS);
        }
    }

    private void hideKeyboard() {
        InputMethodManager inputManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        streamView.setImeActive(false);
        inputManager.hideSoftInputFromWindow(streamView.getWindowToken(), 0);
        inputManager.restartInput(streamView);
    }

    private void unregisterInputGateway() {
        if (inputGatewayRegistration != null) {
            inputGatewayRegistration.unregister();
            inputGatewayRegistration = null;
        }
    }

    /**
     * Resolves the user's explicitly selected physical screen edge. LEFT and RIGHT are
     * intentional here: changing the UI language must not move the decoded video to the
     * opposite side of the display.
     */
    @SuppressLint("RtlHardcoded")
    private static int resolvePhysicalStreamGravity(
            StreamDisplaySettings.Gravity gravityModel,
            int defaultGravity) {
        switch (gravityModel) {
            case TOP_CENTER:
                return Gravity.CENTER_HORIZONTAL | Gravity.TOP;
            case TOP_LEFT:
                return Gravity.LEFT | Gravity.TOP;
            case TOP_RIGHT:
                return Gravity.RIGHT | Gravity.TOP;
            case BOTTOM_CENTER:
                return Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
            case BOTTOM_LEFT:
                return Gravity.LEFT | Gravity.BOTTOM;
            case BOTTOM_RIGHT:
                return Gravity.RIGHT | Gravity.BOTTOM;
            case DEFAULT:
            default:
                return defaultGravity;
        }
    }

    // Returns true if the event was consumed
    // NB: View is only present if called from a view callback
    private boolean handleMotionEvent(View view, MotionEvent event) {
        if (recovery != null && recovery.blocksInput()) return true;
        // Pass through mouse/touch/joystick input if we're not grabbing
        if (inputCaptureController == null ||
                !inputCaptureController.isInputGrabbed() ||
                streamInputController == null) {
            return false;
        }

        if (event.getActionMasked() != MotionEvent.ACTION_HOVER_MOVE) {
            cancelPendingStreamBackExit();
        }
        return streamInputController.handleMotionEvent(view, event);
    }

    private boolean isTouchscreenInputSuppressed() {
        return virtualControlsController != null &&
                virtualControlsController.isEditingLayout();
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return handleMotionEvent(null, event) || super.onGenericMotionEvent(event);

    }

    @Override
    public boolean onGenericMotion(View view, MotionEvent event) {
        return handleMotionEvent(view, event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            cancelPendingStreamBackExit();

            // Tell the OS not to buffer input events for us
            //
            // NB: This is still needed even when we call the newer requestUnbufferedDispatch()!
            view.requestUnbufferedDispatch(event);
        }

        return handleMotionEvent(view, event);
    }

    private void stopConnection() {
        if (floatingControlController != null) {
            floatingControlController.cancelActiveInput();
        }
        if (streamInputController != null) {
            streamInputController.cancelActiveInput();
        }
        if (conn != null && sessionController != null && sessionController.getState().needsStop()) {
            conn.setInputSuspended(true);
        }
        if (sessionController != null && sessionController.stop()) {
            hdrModeController.clearWindowState();
            if (pictureInPictureController != null) {
                pictureInPictureController
                        .setSessionConnected(false);
            }
            mediaResourceOwner.releaseStartResources();

            controllerHandler.stop();
            sessionUiEffects.onEnded();
        }
    }

    private boolean canPresentSessionUi() {
        return !isFinishing() && !isDestroyed();
    }

    private boolean recoverInterruptedStream(int errorCode) {
        if (!StreamHealthMonitor.isTransportFailure(errorCode) ||
                streamStartElapsedMs == 0 || !canPresentSessionUi() ||
                streamExitReason != StreamExitReason.NONE || hostQuitRequested ||
                clipboardFileTransferController.isSelectingDirectory()) return false;
        // A system network picker can pause the player without stopping it.
        // Do not open a window over another app. A real stop cancels this intent.
        if (!streamForeground || isInPictureInPictureMode()) {
            recoverOnResume = true;
            return true;
        }
        return startNetworkRecovery();
    }

    private boolean startNetworkRecovery() {
        if (!canPresentSessionUi() || streamExitReason != StreamExitReason.NONE) return false;
        StreamLaunchRequest source = preparedSession.getRequest();
        if (source.getHostId() == null || source.getServerCertificate() == null) return false;
        // An external display owns a second window. Retain the full handoff
        // there, and as a debug control for comparing both recovery paths.
        if (externalDisplayController == null &&
                !(BuildConfig.DEBUG && getIntent().getBooleanExtra("testFullHandoff", false)) &&
                recovery.interrupt()) return true;
        int attempts = getIntent().getIntExtra(AndroidStreamLaunchContract.EXTRA_RECOVERY_ATTEMPTS, 0);
        try {
            startActivity(StreamRecoveryActivity.intentFor(this, source, attempts));
        } catch (RuntimeException error) {
            LimeLog.warning("Cannot open stream recovery", error);
            return false;
        }
        getPendingStreamReconnectStore().clear();
        streamExitReason = StreamExitReason.NETWORK_RECOVERY;
        super.finish();
        return true;
    }

    @Override
    public void onTransportStall() {
        if (isSessionConnected() && !hostQuitRequested && streamExitReason == StreamExitReason.NONE) {
            sessionPresentationController.onConnectionTerminated(MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC);
        }
    }

    @Override
    public void retireStream() {
        getPendingStreamReconnectStore().clear();
        cancelPendingStreamBackExit();
        gameMenuController.dismiss();
        virtualControlsController.hideAll();
        sessionPresentationController.suppressFailurePresentation();
        preparedSession.detach(sessionCallbackRouter, performanceOverlayController);
        sessionCallbackRouter.destroy();
        stopConnection();
        streamSessionCoordinator.release(preparedSession);
    }

    @Override
    public void attachReplacement(AndroidPreparedStreamSession replacement) {
        // Keep the Activity, its SurfaceView, viewport transforms and orientation.
        // Listeners captured by the retired connection cannot target this one.
        releaseSessionBindings();
        preparedSession = replacement;
        streamVideoSettings = replacement.getVideoSettings();
        bindSession(true);
    }

    @Override
    public void abandonRecovery() {
        if (canPresentSessionUi()) {
            UiToast.makeText(this, R.string.recovery_rejected, UiToast.LENGTH_SHORT).show();
            finish();
        }
    }

    @Override
    public void freezeInput(boolean frozen) {
        if (frozen) {
            cancelPendingStreamBackExit();
            if (streamInputController != null) streamInputController.cancelActiveInput();
            if (floatingControlController != null) floatingControlController.cancelActiveInput();
            if (keyboardInputController != null) keyboardInputController.resetModifierState();
        }
        if (conn != null) conn.setInputSuspended(frozen);
    }

    @androidx.annotation.VisibleForTesting
    public long lastPresentedFrameNanos() {
        return mediaResourceOwner == null ? 0 : mediaResourceOwner.getLastPresentedNanos();
    }

    public boolean isRecoveringStream() {
        return recovery != null && recovery.isRecovering();
    }

    private void onSessionConnected() {
        streamStartElapsedMs = SystemClock.elapsedRealtime();
        recovery.connected(preparedSession);
        applyPersistentStreamControls();
        if (streamUiSettingsState.get().isMicrophoneEnabled() && !isMicUplinkActive()) {
            microphoneController.toggle();
        }
        nativeCursorController.onStreamPresented();
        systemUiController.attachInitialLayout();
        floatingControlController.applyEnabled(
                streamUiSettingsState.get()
                        .isFloatingControlEnabled());
        // Enter the stream's requested orientation only after the decoder is
        // connected. This keeps connection progress anchored to the launcher
        // instead of rotating a portrait snapshot inside a landscape window.
        setPreferredOrientationForCurrentDisplay();
        if (pictureInPictureController != null) {
            pictureInPictureController.setSessionConnected(true);
        }

        sessionUiEffects.onConnected();
        initialVirtualControlsPending = true;
        showInitialVirtualControlsIfReady();
        if (launchReporter != null) {
            launchReporter.reportOnce();
        }

        resumePendingClipboardFilePull();

        systemUiController.scheduleImmersiveMode(1_000L);
    }

    private void resumePendingClipboardFilePull() {
        if (clipboardFileTransferController == null || app == null) {
            return;
        }
        String hostId = getIntent().getStringExtra(
                AndroidStreamLaunchContract.EXTRA_HOST_ID);
        PendingClipboardFilePull pending =
                getPendingClipboardFilePullStore().getFor(
                        hostId,
                        app.getAppId());
        if (pending == null) {
            return;
        }

        final Uri destination;
        try {
            destination = Uri.parse(pending.getDestinationUri());
        }
        catch (RuntimeException invalidUri) {
            getPendingClipboardFilePullStore().clearIfCurrent(pending);
            return;
        }

        boolean accepted = clipboardFileTransferController
                .resumeAfterReconnect(
                        destination,
                        () -> getPendingClipboardFilePullStore()
                                .clearIfCurrent(pending));
        if (!accepted && getPendingClipboardFilePullStore()
                .clearIfCurrent(pending)) {
            UiToast.makeText(
                    this,
                    R.string.clipboard_sync_not_connected,
                    UiToast.LENGTH_LONG).show();
        }
    }

    private void showInitialVirtualControlsIfReady() {
        if (!initialVirtualControlsPending ||
                !isSessionConnected() ||
                virtualControlsController == null ||
                connectingIndicator == null ||
                connectingIndicator.isActive()) {
            return;
        }
        int viewportWidth = virtualControlsRoot.getWidth();
        int viewportHeight = virtualControlsRoot.getHeight();
        if (viewportWidth <= 0 || viewportHeight <= 0 ||
                viewportWidth == viewportHeight) {
            return;
        }
        boolean expectedPortrait =
                streamVideoSettingsState.get().isPortrait() ||
                        manualOrientation == ManualOrientation.PORTRAIT;
        boolean actualPortrait = viewportHeight > viewportWidth;
        if (expectedPortrait != actualPortrait) {
            return;
        }
        initialVirtualControlsPending = false;
        if (streamUiSettingsState.get().isFullKeyboardVisible()) {
            virtualControlsController.showFullKeyboard();
        }
        if (controllerSettingsState
                .get()
                .isOnscreenControllerEnabled()) {
            virtualControlsController.showVirtualGamepad();
        }
        if (virtualControlSettingsState
                .get()
                .shouldShowVirtualKeysOnStart()) {
            virtualControlsController.showVirtualKeys();
        }
    }

    private void displayTransientMessage(String message) {
        if (!streamUiSettingsState
                .get()
                .areConnectionWarningsDisabled()) {
            UiToast.makeText(
                    Game.this,
                    message,
                    UiToast.LENGTH_LONG).show();
        }
    }

    private void showStreamConfigurationWarnings(
            List<StreamSessionConfigurationPlanner.Warning> warnings) {
        for (StreamSessionConfigurationPlanner.Warning warning : warnings) {
            String message;
            switch (warning) {
                case HDR_DECODER_UNSUPPORTED:
                    message = getString(
                            R.string
                                    .stream_warning_hdr_decoder_unsupported);
                    break;
                case FORCED_HEVC_DECODER_UNAVAILABLE:
                    message = getString(
                            R.string
                                    .stream_warning_hevc_decoder_unavailable);
                    break;
                case FORCED_AV1_DECODER_UNAVAILABLE:
                    message = getString(
                            R.string
                                    .stream_warning_av1_decoder_unavailable);
                    break;
                default:
                    throw new IllegalStateException(
                            "Unhandled stream warning: " + warning);
            }
            UiToast.makeText(
                    this,
                    message,
                    UiToast.LENGTH_LONG).show();
        }
    }

    private void showHdrRequestWarning(
            StreamHdrRequestPolicy.Warning warning) {
        int messageResource;
        switch (warning) {
            case NONE:
                return;
            case ANDROID_VERSION_UNSUPPORTED:
                messageResource = R.string
                        .stream_warning_hdr_android_version_unsupported;
                break;
            case DISPLAY_HDR10_UNSUPPORTED:
                messageResource = R.string
                        .stream_warning_hdr_display_unsupported;
                break;
            default:
                throw new IllegalStateException(
                        "Unhandled HDR request warning: " + warning);
        }
        UiToast.makeText(
                this,
                getString(messageResource),
                UiToast.LENGTH_LONG).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        AndroidStreamMicrophoneControllerFactory
                .handlePermissionResult(
                        microphoneController,
                        requestCode,
                        grantResults);
    }

    @Override
    public void mouseMove(int deltaX, int deltaY) {
        conn.sendMouseMove((short) deltaX, (short) deltaY);
    }

    @Override
    public void sendRelativeMouseMove(int deltaX, int deltaY) {
        if (isInputReady()) {
            mouseMove(deltaX, deltaY);
        }
    }

    @Override
    public void mouseButtonEvent(int buttonId, boolean down) {
        byte buttonIndex;

        switch (buttonId)
        {
        case EvdevListener.BUTTON_LEFT:
            buttonIndex = MouseButtonPacket.BUTTON_LEFT;
            break;
        case EvdevListener.BUTTON_MIDDLE:
            buttonIndex = MouseButtonPacket.BUTTON_MIDDLE;
            break;
        case EvdevListener.BUTTON_RIGHT:
            buttonIndex = MouseButtonPacket.BUTTON_RIGHT;
            break;
        case EvdevListener.BUTTON_X1:
            buttonIndex = MouseButtonPacket.BUTTON_X1;
            break;
        case EvdevListener.BUTTON_X2:
            buttonIndex = MouseButtonPacket.BUTTON_X2;
            break;
        default:
            LimeLog.warning("Unhandled button: "+buttonId);
            return;
        }

        if (down) {
            conn.sendMouseButtonDown(buttonIndex);
        }
        else {
            conn.sendMouseButtonUp(buttonIndex);
        }
    }

    @Override
    public void sendMouseButton(int buttonId, boolean down) {
        if (isInputReady()) {
            mouseButtonEvent(buttonId, down);
        }
    }

    @Override
    public void mouseVScroll(byte amount) {
        conn.sendMouseScroll(amount);
    }

    @Override
    public void mouseHScroll(byte amount) {
        conn.sendMouseHScroll(amount);
    }

    public void mouseHighResScroll(boolean up){
        int amount =
                inputSettingsState
                        .get()
                        .getMouseWheelScrollAmount() *
                        50;
        conn.sendMouseHighResScroll(
                (short) (up ? amount : -amount));
    }

    @Override
    public void sendHighResolutionScroll(boolean up) {
        if (isInputReady()) {
            mouseHighResScroll(up);
        }
    }

    @Override
    public void keyboardEvent(boolean buttonDown, short keyCode) {
        keyboardInputController.sendAndroidKey(
                buttonDown,
                keyCode);
    }

    @Override
    public void onUsbPermissionPromptStarting() {
        connectingIndicator.setFinishOnCancelEnabled(false);
        if (pictureInPictureController != null) {
            pictureInPictureController
                    .acquireAutoEnterSuppression();
        }
    }

    @Override
    public void onUsbPermissionPromptCompleted() {
        connectingIndicator.setFinishOnCancelEnabled(true);
        if (pictureInPictureController != null) {
            pictureInPictureController
                    .releaseAutoEnterSuppression();
        }
    }

    @Override
    public boolean onKey(View view, int keyCode, KeyEvent keyEvent) {
        if (consumeRecoveryKey(keyEvent)) return true;
        if (keyEvent.getAction() == actionMultiple()) {
            return keyboardInputController
                    .handleKeyMultiple(keyEvent);
        }
        switch (keyEvent.getAction()) {
            case KeyEvent.ACTION_DOWN:
                return keyboardInputController.handleKeyDown(keyEvent);
            case KeyEvent.ACTION_UP:
                return keyboardInputController.handleKeyUp(keyEvent);
            default:
                return false;
        }
    }

    /** ACTION_MULTIPLE remains the only carrier for some composed IME text. */
    @SuppressWarnings("deprecation")
    private static int actionMultiple() {
        return KeyEvent.ACTION_MULTIPLE;
    }

    @Override
    public boolean sendKeyEvent(KeyEvent event) {
        return event != null && isInputReady() &&
                onKey(null, event.getKeyCode(), event);
    }

    private static final long BACK_EXIT_INTERVAL_MS = 2000;
    private long lastBackPressedElapsedMs;

    @Override
    public void cancelPendingStreamBackExit() {
        lastBackPressedElapsedMs = 0;
    }

    public void handleStreamBackPressed() {
        if (isRecoveringStream()) {
            finish();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        boolean exitIsArmed = lastBackPressedElapsedMs != 0 &&
                now - lastBackPressedElapsedMs <=
                        BACK_EXIT_INTERVAL_MS;
        if (exitIsArmed) {
            if (gameMenuController != null) {
                gameMenuController.dismiss();
            }
            cancelPendingStreamBackExit();
            finish();
            return;
        }

        // A menu Back after a timeout or any intervening interaction only
        // closes the menu. It must not silently arm a new exit sequence.
        if (gameMenuController != null &&
                gameMenuController.isVisible()) {
            gameMenuController.dismiss();
            cancelPendingStreamBackExit();
            return;
        }

        lastBackPressedElapsedMs = now;
        UiToast.makeText(this,
                R.string.stream_back_exit_hint,
                UiToast.LENGTH_SHORT).show();

        if (controllerSettingsState
                .get()
                .doesMouseEmulationOpenGameMenu() &&
                (gameMenuController == null ||
                        !gameMenuController.isVisible())) {
            showGameMenu(null);
        }
    }

    public void switchMouseModel(){
        String[] strings=getResources().getStringArray(R.array.mouse_mode_names);
        String[] items =Arrays.copyOf(strings,strings.length+1);
        items[items.length-1]=getString(
                R.string.mouse_mode_local_cursor);
        new AlertDialog.Builder(this).setItems(items, (dialog, which) -> {
            dialog.dismiss();
            //切换本地鼠标
            if(which == strings.length){
                switchMouseLocalCursor();
                return;
            }
            switchMouseModel(which);
        }).setTitle(R.string.mouse_mode_select_title).create().show();
    }

    //本地鼠标光标切换
    @Override
    public boolean isLocalSystemCursorVisible() {
        return inputCaptureController != null &&
                inputCaptureController.isLocalCursorVisible();
    }

    @Override
    public void switchMouseLocalCursor(){
        if (inputCaptureController != null) {
            streamSettingsSession.applyInput(InputSettingsUpdate.localSystemCursor(
                    !inputCaptureController.isLocalCursorVisible()));
        }
    }

    @Override
    public void switchMouseModel(int which){
        TouchInputMode mode = TouchInputMode.fromPreferenceValue(which);
        if (mode != null && streamInputController != null) {
            streamSettingsSession.applyInput(InputSettingsUpdate.touchMode(which));
        }
    }

    @Override
    public boolean toggleAbsoluteMouseMode() {
        boolean enabled = !streamInputController
                .getSettings()
                .isAbsoluteMouseMode();
        streamSettingsSession.applyInput(InputSettingsUpdate.absoluteMouseMode(enabled));
        return enabled;
    }

    private boolean isGameModeIntegrationDisabled() {
        return streamUiSettingsState != null &&
                streamUiSettingsState.get()
                        .isGameModeIntegrationDisabled();
    }

    private boolean isHdrHighBrightnessEnabled() {
        return streamVideoSettings != null &&
                streamVideoSettings
                        .isHdrHighBrightnessEnabled();
    }

    private void applyStreamUiSettingsEffects(
            StreamUiSettings previous,
            StreamUiSettings updated) {
        applyPersistentStreamControls();
        if (previous.isPictureInPictureEnabled() !=
                updated.isPictureInPictureEnabled() &&
                pictureInPictureController != null) {
            pictureInPictureController.setEnabled(
                    updated.isPictureInPictureEnabled());
        }
        if (previous.isFloatingControlEnabled() !=
                updated.isFloatingControlEnabled()) {
            if (floatingControlController != null &&
                    isSessionConnected()) {
                floatingControlController.applyEnabled(
                        updated.isFloatingControlEnabled());
            }
        }
        if (performanceOverlayController == null) {
            return;
        }
        performanceOverlayController.applyPreferences();
    }

    private PerformanceOverlayRuntimeState
            createPerformanceOverlayRuntimeState() {
        boolean usbControllerActive =
                controllerHandler != null &&
                        controllerHandler.hasActiveUsbController();
        String usbControllerType =
                usbControllerActive ?
                        controllerHandler
                                .getActiveUsbControllerTypeDisplayName() :
                        null;
        return new PerformanceOverlayRuntimeState(
                isMicUplinkActive(),
                streamHost,
                streamStartElapsedMs,
                SystemClock.elapsedRealtime(),
                usbControllerActive,
                usbControllerType,
                usbDriverSessionController != null &&
                        usbDriverSessionController.isConnected());
    }

    private PerformanceOverlayConfiguration
            createPerformanceOverlayConfiguration() {
        return new PerformanceOverlayConfiguration(
                streamUiSettingsState.get(),
                streamDecoderSettings,
                streamDisplaySettings,
                controllerSettingsState.get());
    }

    @Override
    public void showHUD(){
        if (performanceOverlayController != null) {
            streamSettingsSession.applyUi(StreamUiSettingsUpdate.performanceOverlayEnabled(
                    !streamUiSettingsState.get().isPerformanceOverlayEnabled()));
        }
    }

    @Override
    public void switchHUD(){
        if (performanceOverlayController != null) {
            streamSettingsSession.applyUi(StreamUiSettingsUpdate.compactPerformanceOverlay(
                    !streamUiSettingsState.get().isCompactPerformanceOverlay()));
        }
    }

    //切换虚拟手柄模式
    @Override
    public void setVirtualGamepadEditMode(VirtualControlEditMode mode){
        if (virtualControlsController == null ||
                !virtualControlsController.setVirtualGamepadMode(mode)) {
            UiToast.makeText(
                    this,
                    R.string.game_menu_virtual_gamepad_mode_help,
                    UiToast.LENGTH_SHORT).show();
        }
    }
    //返回虚拟手柄当前的状态
    @Override
    public VirtualControlEditMode getVirtualGamepadEditMode(){
        return virtualControlsController == null
                ? VirtualControlEditMode.NONE
                : virtualControlsController.getVirtualGamepadMode();
    }

    //切换虚拟手柄模式
    @Override
    public void setVirtualKeysEditMode(VirtualControlEditMode mode){
        if (virtualControlsController == null ||
                !virtualControlsController.setVirtualKeysMode(mode)) {
            UiToast.makeText(
                    this,
                    R.string.game_menu_virtual_key_mode_help,
                    UiToast.LENGTH_SHORT).show();
        }
    }
    //返回虚拟手柄当前的状态
    @Override
    public VirtualControlEditMode getVirtualKeysEditMode(){
        return virtualControlsController == null
                ? VirtualControlEditMode.NONE
                : virtualControlsController.getVirtualKeysMode();
    }

    private ManualOrientation manualOrientation = ManualOrientation.NONE;

    //横竖屏切换
    @Override
    public void switchLandscapePortraitScreen(){
        if (manualOrientation == ManualOrientation.PORTRAIT) {
            manualOrientation = ManualOrientation.LANDSCAPE;
        }
        else if (manualOrientation == ManualOrientation.LANDSCAPE) {
            manualOrientation = ManualOrientation.PORTRAIT;
        }
        else {
            manualOrientation = getResources().getConfiguration().orientation ==
                    Configuration.ORIENTATION_LANDSCAPE
                    ? ManualOrientation.PORTRAIT
                    : ManualOrientation.LANDSCAPE;
        }
        setPreferredOrientationForCurrentDisplay();
    }

    @Override
    public void screenMoveZoom() {
        streamSettingsSession.applyUi(StreamUiSettingsUpdate.viewportZoomEnabled(
                !streamInputController.isViewportZoomEnabled()));
    }

    @Override
    public boolean getScreenMoveZoom() {
        return streamInputController.isViewportZoomEnabled();
    }

    @Override
    public boolean isVideoHidden() {
        return videoHidden;
    }

    @Override
    public void toggleVideoVisibility() {
        streamSettingsSession.applyUi(StreamUiSettingsUpdate.videoHidden(!videoHidden));
    }

    private void applyPersistentStreamControls() {
        StreamUiSettings settings = streamUiSettingsState.get();
        if (streamInputController != null &&
                streamInputController.isViewportZoomEnabled() != settings.isViewportZoomEnabled()) {
            streamInputController.setViewportZoomEnabled(settings.isViewportZoomEnabled());
        }
        videoHidden = settings.isVideoHidden();
        if (videoBlankingOverlay != null) {
            videoBlankingOverlay.setVisibility(
                    videoHidden ? View.VISIBLE : View.GONE);
        }
    }

    public void disconnect() {
        finish();
    }

    @Override
    public void showGameMenu(GameInputDevice device) {
        if (gameMenuController != null) {
            gameMenuController.show(device);
        }
    }

    @Override
    public GameMenuHost getGameMenuHost() {
        return gameMenuHost;
    }

    @Override
    public boolean isVirtualControllerVisible() {
        return virtualControlsController != null &&
                virtualControlsController.isVirtualGamepadVisible();
    }

    @Override
    public boolean isVirtualKeysVisible() {
        return virtualControlsController != null &&
                virtualControlsController.isVirtualKeysVisible();
    }

    @Override
    public int getDeviceBatteryPercent() {
        return deviceBatteryProvider == null ?
                GameMenuState.UNKNOWN_BATTERY_PERCENT :
                deviceBatteryProvider.getBatteryPercent();
    }

    @Override
    public void requestStreamDisconnect() {
        finish();
    }

    @Override
    public void requestStreamQuit() {
        if (hostQuitRequested) {
            UiToast.makeText(
                    this,
                    R.string.host_operation_in_progress,
                    UiToast.LENGTH_SHORT).show();
            return;
        }
        if (streamHttpTarget == null) {
            UiToast.makeText(
                    this,
                    R.string.host_operation_unavailable,
                    UiToast.LENGTH_LONG).show();
            disconnect();
            return;
        }
        try {
            pendingHostQuitBackend =
                    new NvHttpHostQuitBackend(
                            AndroidNvHttpClientFactory.create(
                                    getApplicationContext(),
                                    streamHttpTarget));
            hostQuitRequested = true;
            UiToast.makeText(
                    this,
                    getText(R.string.applist_quit_app) + " " +
                            appName + "...",
                    UiToast.LENGTH_SHORT).show();
        }
        catch (IOException failure) {
            pendingHostQuitBackend = null;
            hostQuitRequested = false;
            UiToast.makeText(
                    this,
                    HostQuitMessageResolver.resolveFailure(
                            this,
                            appName,
                            failure),
                    UiToast.LENGTH_LONG).show();
        }
        disconnect();
    }

    private void scheduleDeferredHostQuit(
            HostQuitUseCase.Backend backend,
            String appName) {
        Context applicationContext = getApplicationContext();
        DeferredHostQuitController controller =
                DeferredHostQuitController.create();
        DeferredHostQuitController.RequestStatus status =
                controller.request(
                        backend,
                        200L,
                        result -> {
                            CharSequence message = result.isSuccessful()
                                    ? HostQuitMessageResolver.resolve(
                                            applicationContext,
                                            appName,
                                            result.getOutcome())
                                    : HostQuitMessageResolver.resolveFailure(
                                            applicationContext,
                                            appName,
                                            result.getFailure());
                            UiToast.makeText(
                                    applicationContext,
                                    message,
                                    UiToast.LENGTH_LONG).show();
                        });
        if (status != DeferredHostQuitController.RequestStatus.ACCEPTED) {
            UiToast.makeText(
                    applicationContext,
                    R.string.host_operation_unavailable,
                    UiToast.LENGTH_LONG).show();
        }
    }

    @Override
    public void requestSoftKeyboard() {
        if (hasWindowFocus()) {
            showKeyboard();
        }
        else {
            showSoftKeyboardWhenFocused = true;
        }
    }

    @Override
    public void sendKeyboardChord(short[] keyCodes) {
        if (keyboardInputController != null && isInputReady()) {
            keyboardInputController.sendChord(keyCodes);
        }
    }

    @Override
    public void sendAndroidKeyChord(int[] keyCodes) {
        if (keyCodes == null || keyCodes.length == 0 ||
                !isInputReady()) {
            return;
        }

        int[] chord = Arrays.copyOf(keyCodes, keyCodes.length);
        for (int keyCode : chord) {
            KeyEvent event =
                    new KeyEvent(KeyEvent.ACTION_DOWN, keyCode);
            event.setSource(0);
            sendKeyEvent(event);
        }
        NvConnection owner = conn;
        streamView.postDelayed(() -> {
            if (conn != owner || !isInputReady()) return;
            for (int index = chord.length - 1; index >= 0; index--) {
                KeyEvent event = new KeyEvent(
                        KeyEvent.ACTION_UP, chord[index]);
                event.setSource(0);
                sendKeyEvent(event);
            }
        }, KEY_CHORD_UP_DELAY_MS);
    }

    public boolean isSessionConnected() {
        return sessionController != null &&
                sessionController.getState().isStreaming();
    }

    @Override
    public boolean isInputReady() {
        return isSessionConnected() && !recovery.blocksInput();
    }

    @Override
    public boolean isMicUplinkActive() {
        return microphoneController != null &&
                microphoneController.isActive();
    }

    private StreamFloatingControlController
            createFloatingControlController() {
        return new StreamFloatingControlController(
                this,
                (ViewGroup) getWindow().getDecorView(),
                streamUiSettingsState,
                (x, y, nearestLeft) ->
                        streamSettingsSession.applyUi(
                                StreamUiSettingsUpdate
                                        .floatingPosition(
                                                x,
                                                y,
                                                nearestLeft)),
                action -> {
                    switch (action) {
                        case GAME_MENU:
                            showGameMenu(null);
                            break;
                        case SOFT_KEYBOARD:
                            toggleKeyboard();
                            break;
                        case FULL_KEYBOARD:
                            performStreamUiAction(
                                    VirtualControlAction
                                            .TOGGLE_FULL_KEYBOARD);
                            break;
                        case MOUSE_CONTROLS:
                            nativeCursorController.setEnabled(true);
                            floatingControlController.showMouseControls(this, streamView,
                                    (x, y, width, height) -> {
                                        if (isInputReady()) {
                                            conn.sendMousePosition((short) Math.round(x), (short) Math.round(y),
                                                    (short) width, (short) height);
                                        }
                                    }, nativeCursorController::refreshOverlayGeometry, () -> {
                                        if (nativeCursorController != null) {
                                            nativeCursorController.setEnabled(
                                                    inputSettingsState.get().isAbsoluteMouseMode());
                                        }
                                    });
                            break;
                    }
                });
    }

    @Override
    public void sendClipboardText(){
        if(conn==null){
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = clipboard.getPrimaryClip();
        if (clip != null && clip.getItemCount() > 0) {
            String text=clip.getItemAt(0).coerceToText(this).toString();
            keyboardInputController.sendText(text);
        }
    }

    @Override
    public void pullRemoteClipboardFiles() {
        if (clipboardFileTransferController != null) {
            clipboardFileTransferController.pullRemoteFiles();
        }
    }

    void handleClipboardDirectoryResult(int resultCode, Intent data) {
        if (clipboardFileTransferController == null) {
            return;
        }
        Uri directory = clipboardFileTransferController
                .handleDirectoryResult(resultCode, data);
        if (directory == null) {
            return;
        }

        PendingStreamReconnect reconnect =
                AndroidPendingStreamReconnectMapper.fromIntent(
                        getIntent());
        if (reconnect == null || reconnect.getAppId() <= 0) {
            LimeLog.warning(
                    "Unable to reconnect after directory selection: " +
                            "launch identity is missing");
            UiToast.makeText(
                    this,
                    R.string.clipboard_sync_not_connected,
                    UiToast.LENGTH_LONG).show();
            return;
        }
        getPendingClipboardFilePullStore().save(
                new PendingClipboardFilePull(
                        reconnect.getHostId(),
                        reconnect.getAppId(),
                        directory.toString()));
        finishForAutoReconnect(reconnect);
    }

    public void setMotionForceGyro(){
        if (controllerSettingsState
                .get()
                .isForceGyroEnabled()) {
            if(controllerHandler!=null){
                controllerHandler.handleSetMotionEventState((short) 0, MoonBridge.LI_MOTION_TYPE_GYRO, (short) 100);
            }
        }
    }

    @Override
    public void switchMic() {
        if (microphoneController != null) {
            microphoneController.toggle();
        }
    }

}
