package com.limelight.testing;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.WindowManager;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.runner.Description;
import org.junit.runner.Result;
import org.junit.runner.notification.RunListener;
import java.io.File;
import java.io.PrintWriter;
import java.util.Map;
import java.util.concurrent.*;

/** Optional instrumentation listener: captures stacks when a device test stops progressing. */
public final class RegressionWatchdog extends RunListener {
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "regression-watchdog"); thread.setDaemon(true); return thread;
    });
    private ScheduledFuture<?> pending;
    private Activity foregroundHost;
    private final Application.ActivityLifecycleCallbacks keepAwake = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityResumed(Activity activity) {
            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        @Override public void onActivityCreated(Activity activity, Bundle state) { }
        @Override public void onActivityStarted(Activity activity) { }
        @Override public void onActivityPaused(Activity activity) { }
        @Override public void onActivityStopped(Activity activity) { }
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
        @Override public void onActivityDestroyed(Activity activity) { }
    };
    @Override public void testRunStarted(Description description) throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Application app = (Application) instrumentation.getTargetContext().getApplicationContext();
        app.registerActivityLifecycleCallbacks(keepAwake);
        ensureForeground();
    }
    private void ensureForeground() throws Exception {
        // AndroidJUnitRunner closes activities between test cases, including our
        // host. Recreate it before the next ActivityScenario rule is evaluated.
        if (foregroundHost != null && !foregroundHost.isFinishing() && !foregroundHost.isDestroyed()) return;
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Application app = (Application) instrumentation.getTargetContext().getApplicationContext();
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(RegressionHostActivity.class.getName(), null, false);
        try {
            // Launch our exported debug-only screen as a normal shell action.
            // OEM background-start restrictions otherwise suspend startActivitySync.
            String command = "am start -n " + app.getPackageName() + "/" + RegressionHostActivity.class.getName();
            try (ParcelFileDescriptor ignored = instrumentation.getUiAutomation().executeShellCommand(command)) {
                foregroundHost = instrumentation.waitForMonitorWithTimeout(monitor, 5000);
            }
            if (foregroundHost == null) throw new IllegalStateException("Regression host did not enter foreground");
        } finally {
            instrumentation.removeMonitor(monitor);
        }
    }
    @Override public void testStarted(Description description) throws Exception {
        ensureForeground();
        pending = executor.schedule(() -> {
            File output = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(), "regression-stacks.txt");
            try (PrintWriter writer = new PrintWriter(output, "UTF-8")) {
                writer.println(description.getDisplayName());
                for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
                    writer.println("THREAD " + entry.getKey().getName() + " " + entry.getKey().getState());
                    for (StackTraceElement frame : entry.getValue()) writer.println("  " + frame);
                }
            } catch (Exception error) { android.util.Log.e("RegressionWatchdog", "Unable to capture stalled test", error); }
        }, 15, TimeUnit.SECONDS);
    }
    @Override public void testFinished(Description description) { if (pending != null) pending.cancel(false); }
    @Override public void testRunFinished(Result result) {
        executor.shutdownNow();
        ((Application) InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext())
                .unregisterActivityLifecycleCallbacks(keepAwake);
        if (foregroundHost != null) InstrumentationRegistry.getInstrumentation().runOnMainSync(foregroundHost::finish);
    }
}
