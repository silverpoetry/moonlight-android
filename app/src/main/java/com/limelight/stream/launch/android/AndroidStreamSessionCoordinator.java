package com.limelight.stream.launch.android;

import android.app.Activity;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.MainThread;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.nvstream.NvConnectionListener.HostStage;
import com.limelight.nvstream.SessionState;
import com.limelight.nvstream.StreamSessionController;
import com.limelight.stream.launch.StreamLaunchRequest;

import java.lang.ref.WeakReference;
import java.util.Objects;

/**
 * Process composition root for one stream preparation and Activity handoff.
 */
public final class AndroidStreamSessionCoordinator {
    private static final long HANDOFF_TIMEOUT_MS = 10_000L;
    public enum BeginOutcome {
        STARTED,
        ALREADY_ACTIVE,
        FAILED
    }

    public interface Listener {
        void onProgress(String message);

        void onReady(
                String sessionToken,
                StreamInitialOrientation initialOrientation);

        void onFailure(AndroidPreparedStreamSession.Failure failure);

        default void onAttached() {}
    }

    public static final class BeginResult {
        private final BeginOutcome outcome;
        private final RuntimeException failure;
        private final String sessionToken;

        private BeginResult(
                BeginOutcome outcome,
                RuntimeException failure,
                String sessionToken) {
            this.outcome = outcome;
            this.failure = failure;
            this.sessionToken = sessionToken;
        }

        public BeginOutcome getOutcome() {
            return outcome;
        }

        public RuntimeException getFailure() {
            return failure;
        }

        public String getSessionToken() {
            return sessionToken;
        }
    }

    private AndroidPreparedStreamSession activeSession;
    private WeakReference<StreamSessionController> retiring = new WeakReference<>(null);
    private boolean claimed;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingHandoffTimeout;
    private Runnable pendingPreparationTimeout;
    private Runnable attachmentFailure;
    private Runnable unregisterNetworkCallback;

    @MainThread
    public boolean isBusy() {
        return activeSession != null;
    }

    // Closing a session starts asynchronous native cleanup. A resume must wait
    // for that teardown, even before sending a new /resume to the host.
    @MainThread
    boolean canResume() {
        StreamSessionController previous = retiring.get();
        return !isBusy() && (previous == null || previous.getState() != SessionState.STOPPING);
    }

    @MainThread
    void afterRetirement(java.util.function.Consumer<Boolean> action) {
        StreamSessionController previous = retiring.get();
        if (previous == null) action.accept(true);
        else previous.whenStopped(ok -> mainHandler.post(() -> action.accept(ok)));
    }

    @MainThread
    public BeginResult begin(
            Activity activity,
            StreamLaunchRequest request,
            Listener listener) {
        return begin(activity, request, listener, false, null);
    }

    @MainThread
    BeginResult resume(Activity activity, StreamLaunchRequest request, Listener listener) {
        return resume(activity, request, listener, null);
    }

    @MainThread
    BeginResult resume(Activity activity, StreamLaunchRequest request, Listener listener, Network route) {
        if (request.getHostId() == null || request.getHostId().trim().isEmpty() ||
                request.getServerCertificate() == null) {
            throw new IllegalArgumentException("Resume requires a paired host");
        }
        if (!canResume()) return new BeginResult(BeginOutcome.ALREADY_ACTIVE, null, null);
        return begin(activity, request, listener, true, route);
    }

    private BeginResult begin(Activity activity, StreamLaunchRequest request,
                              Listener listener, boolean resumeOnly, Network route) {
        Objects.requireNonNull(activity, "activity");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(listener, "listener");
        if (activeSession != null) {
            return new BeginResult(
                    BeginOutcome.ALREADY_ACTIVE,
                    null,
                    activeSession.getToken());
        }

        AndroidPreparedStreamSession session = null;
        try {
            CoordinatingListener callbacks = new CoordinatingListener(activity, listener);
            session = AndroidPreparedStreamSessionFactory.create(activity, request, callbacks, resumeOnly);
            if (route != null) session.getConnection().prepareRecovery(route);
            activeSession = session;
            claimed = false;
            callbacks.arm(session);
            session.start();
            return new BeginResult(
                    BeginOutcome.STARTED,
                    null,
                    session.getToken());
        }
        catch (RuntimeException failure) {
            if (session != null) {
                clearAndClose(session);
            }
            activeSession = null;
            claimed = false;
            return new BeginResult(
                    BeginOutcome.FAILED,
                    failure,
                    null);
        }
    }

    @MainThread
    public AndroidPreparedStreamSession claim(String token, Runnable onAttachmentFailure) {
        AndroidPreparedStreamSession session = activeSession;
        if (session == null ||
                claimed ||
                token == null ||
                !token.equals(session.getToken()) ||
                !session.isReadyForAttach()) {
            return null;
        }
        claimed = true;
        attachmentFailure = Objects.requireNonNull(onAttachmentFailure);
        // The Activity exists but does not yet own the decoder callbacks.
        // Keep the handoff timer until a visible Surface is actually attached.
        return session;
    }

    @MainThread
    public void cancel(String token) {
        AndroidPreparedStreamSession session = activeSession;
        if (session == null ||
                token == null ||
                !token.equals(session.getToken())) {
            return;
        }
        clearAndClose(session);
    }

    @MainThread
    public void release(AndroidPreparedStreamSession session) {
        if (session == null || activeSession != session) {
            return;
        }
        clearAndClose(session);
    }

    private void clearAndClose(AndroidPreparedStreamSession session) {
        cancelPreparationTimeout();
        cancelHandoffTimeout();
        activeSession = null;
        claimed = false;
        attachmentFailure = null;
        retiring = new WeakReference<>(session.getSessionController());
        try {
            session.close();
        } catch (RuntimeException error) {
            LimeLog.warning("Unable to release all prepared stream resources", error);
        }
    }

    private void cancelPreparationTimeout() {
        if (unregisterNetworkCallback != null) {
            try {
                unregisterNetworkCallback.run();
            } catch (RuntimeException error) {
                LimeLog.warning("Unable to unregister stream network observer", error);
            }
            unregisterNetworkCallback = null;
        }
        if (pendingPreparationTimeout != null) {
            mainHandler.removeCallbacks(pendingPreparationTimeout);
            pendingPreparationTimeout = null;
        }
    }

    private void scheduleHandoffTimeout(
            AndroidPreparedStreamSession session,
            Listener listener) {
        cancelHandoffTimeout();
        pendingHandoffTimeout = () -> {
            pendingHandoffTimeout = null;
            if (activeSession == session) {
                Runnable onFailure = attachmentFailure;
                clearAndClose(session);
                if (onFailure != null) {
                    onFailure.run();
                } else {
                    listener.onFailure(AndroidPreparedStreamSession.Failure.handoffTimedOut());
                }
            }
        };
        mainHandler.postDelayed(
                pendingHandoffTimeout,
                HANDOFF_TIMEOUT_MS);
    }

    private void cancelHandoffTimeout() {
        if (pendingHandoffTimeout == null) {
            return;
        }
        mainHandler.removeCallbacks(pendingHandoffTimeout);
        pendingHandoffTimeout = null;
    }

    private final class CoordinatingListener
            implements AndroidPreparedStreamSession.Listener {
        private Listener externalListener;
        private final android.content.Context context;
        private StreamPreparationDeadline deadline;
        private AndroidPreparedStreamSession owner;

        private CoordinatingListener(Activity activity, Listener externalListener) {
            context = activity.getApplicationContext();
            this.externalListener = externalListener;
        }

        private void arm(AndroidPreparedStreamSession session) {
            owner = session;
            deadline = new StreamPreparationDeadline(SystemClock.elapsedRealtime());
            pendingPreparationTimeout = this::checkDeadline;
            checkDeadline();
            watchInitialNetwork();
        }

        // A request sent on the old default route cannot safely be repeated:
        // the host may already have launched or resumed the app. Retire only
        // this preparation. Recovery must re-probe and check the running app.
        private void watchInitialNetwork() {
            ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
            if (manager == null) return;
            try {
                Network initial = manager.getActiveNetwork();
                if (initial == null) return;
                ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
                    @Override public void onLost(Network network) {
                        if (initial.equals(network)) mainHandler.post(CoordinatingListener.this::routeChanged);
                    }
                    @Override public void onAvailable(Network network) {
                        if (!initial.equals(network)) mainHandler.post(CoordinatingListener.this::routeChanged);
                    }
                };
                manager.registerDefaultNetworkCallback(callback);
                unregisterNetworkCallback = () -> manager.unregisterNetworkCallback(callback);
                // Close the registration race if the old route vanished before onLost.
                if (!initial.equals(manager.getActiveNetwork())) mainHandler.post(this::routeChanged);
            } catch (RuntimeException error) {
                // Deadlines and explicit cancellation still work on restricted devices.
                LimeLog.warning("Cannot observe the default route during stream preparation", error);
            }
        }

        private void routeChanged() {
            if (preparing()) {
                onFailure(owner, AndroidPreparedStreamSession.Failure.networkChanged());
            }
        }

        private boolean preparing() {
            return owner == activeSession && !claimed && pendingPreparationTimeout != null;
        }

        private void checkDeadline() {
            if (!preparing()) return;
            mainHandler.removeCallbacks(pendingPreparationTimeout);
            long remaining = deadline.remaining(SystemClock.elapsedRealtime());
            if (remaining > 0) {
                mainHandler.postDelayed(pendingPreparationTimeout, remaining);
            } else {
                LimeLog.warning("Stream preparation deadline reached");
                onFailure(owner, AndroidPreparedStreamSession.Failure.preparationTimedOut());
            }
        }

        @Override
        public void onHostStage(HostStage stage) {
            if (!preparing()) return;
            deadline.enter(stage, SystemClock.elapsedRealtime());
            checkDeadline();
            if (!preparing()) return;
            int label;
            switch (stage) {
                case CHECK_HOST: label = R.string.conn_check_host; break;
                case QUIT_APP: label = R.string.conn_stop_previous_app; break;
                case START_APP: label = R.string.conn_start_app; break;
                case RESUME: label = R.string.conn_resume_session; break;
                case WAIT_FOR_BRIDGE: label = R.string.conn_prepare_stream; break;
                default: throw new AssertionError(stage);
            }
            externalListener.onProgress(context.getString(label));
        }

        @Override
        public void onProgress(String message) {
            if (!preparing()) return;
            deadline.enterNative(SystemClock.elapsedRealtime());
            checkDeadline();
            if (preparing()) {
                int label;
                switch (message) {
                    case "name resolution": label = R.string.conn_check_host; break;
                    case "platform initialization": label = R.string.conn_prepare_stream; break;
                    case "control stream establishment":
                    case "control stream initialization": label = R.string.conn_connect_control; break;
                    case "video stream establishment":
                    case "video stream initialization": label = R.string.conn_connect_video; break;
                    case "audio stream establishment":
                    case "audio stream initialization": label = R.string.conn_connect_audio; break;
                    case "input stream establishment":
                    case "input stream initialization": label = R.string.conn_connect_input; break;
                    default: label = R.string.conn_negotiating_stream;
                }
                externalListener.onProgress(context.getString(label));
            }
        }

        @Override
        public void onReady(AndroidPreparedStreamSession session) {
            if (activeSession == session && preparing()) {
                if (deadline.remaining(SystemClock.elapsedRealtime()) == 0) {
                    onFailure(session, AndroidPreparedStreamSession.Failure.preparationTimedOut());
                    return;
                }
                // A termination queued after connectionStarted is already reflected
                // in the controller. Let its failure callback report the real error.
                if (!session.isReadyForAttach()) return;
                cancelPreparationTimeout();
                externalListener.onReady(
                        session.getToken(),
                        StreamInitialOrientation.from(
                                session.getVideoSettings()));
                if (activeSession == session && session.getState() == AndroidPreparedStreamSession.State.READY) {
                    scheduleHandoffTimeout(
                            session,
                            externalListener);
                }
            }
        }

        @Override
        public void onAttached(AndroidPreparedStreamSession session) {
            if (activeSession == session && claimed) {
                cancelHandoffTimeout();
                attachmentFailure = null;
                // Once the player owns all callbacks, release the launcher Activity.
                Listener launcher = externalListener;
                externalListener = null;
                launcher.onAttached();
            }
        }

        @Override
        public void onFailure(
                AndroidPreparedStreamSession session,
                AndroidPreparedStreamSession.Failure failure) {
            if (activeSession != session || externalListener == null) {
                return;
            }
            Runnable onFailure = attachmentFailure;
            clearAndClose(session);
            if (onFailure != null) {
                onFailure.run();
            } else {
                externalListener.onFailure(failure);
            }
        }
    }
}
