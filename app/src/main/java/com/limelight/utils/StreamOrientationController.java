package com.limelight.utils;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;

/**
 * Applies compact-screen orientation preferences while keeping adaptive windows free.
 */
public final class StreamOrientationController {
    private static final int ADAPTIVE_SMALLEST_WIDTH_DP = 600;

    private StreamOrientationController() {
    }

    /**
     * Applies the prepared session's initial orientation before stream views
     * are inflated. This makes the first layout use the final stream-window
     * geometry instead of relying on a later sensor/configuration event.
     */
    public static void applyInitialGameOrientation(
            Activity activity,
            boolean portraitRequested) {
        apply(
                activity,
                StreamOrientationPolicy.resolveInitialMode(
                        portraitRequested));
    }

    /** Preserve the player's aspect on phones while leaving resizable windows free. */
    public static void applyRecoveryOrientation(Activity activity, boolean portrait) {
        if (!isAdaptiveWindow(activity, activity.getResources().getConfiguration())) {
            applyInitialGameOrientation(activity, portrait);
        }
    }

    public static void applyGameOrientation(
            Activity activity,
            StreamOrientationRequest request) {
        Configuration configuration =
                activity.getResources().getConfiguration();
        StreamOrientationPolicy.Mode mode =
                StreamOrientationPolicy.resolveGameMode(
                        isAdaptiveWindow(activity, configuration),
                        configuration.screenWidthDp,
                        configuration.screenHeightDp,
                        request.isOnScreenControllerVisible(),
                        request.isNativeResolution(),
                        request.getStreamWidth(),
                        request.getStreamHeight(),
                        request.isPortraitRequested(),
                        request.isAutomaticOrientationEnabled(),
                        request.getManualOrientation());
        apply(activity, mode);
    }

    private static boolean isAdaptiveWindow(
            Activity activity, Configuration configuration) {
        if (configuration.smallestScreenWidthDp >=
                ADAPTIVE_SMALLEST_WIDTH_DP) {
            return true;
        }
        if (activity.isInMultiWindowMode()) {
            return true;
        }
        return activity.isInPictureInPictureMode();
    }

    /**
     * Fixed requests are limited to compact, full-screen windows. Large, freeform,
     * split-screen, and picture-in-picture windows are explicitly released to the
     * user's orientation preference.
     */
    @SuppressLint("SourceLockedOrientationActivity")
    private static void apply(
            Activity activity, StreamOrientationPolicy.Mode mode) {
        switch (mode) {
            case FOLLOW_USER:
                activity.setRequestedOrientation(
                        ActivityInfo.SCREEN_ORIENTATION_USER);
                break;
            case FOLLOW_USER_ALL_ROTATIONS:
                activity.setRequestedOrientation(
                        ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
                break;
            case USER_LANDSCAPE:
                activity.setRequestedOrientation(
                        ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
                break;
            case USER_PORTRAIT:
                activity.setRequestedOrientation(
                        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
                break;
            case SENSOR_LANDSCAPE:
                activity.setRequestedOrientation(
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                break;
            case SENSOR_PORTRAIT:
                activity.setRequestedOrientation(
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                break;
            default:
                throw new IllegalArgumentException(
                        "Unhandled orientation mode: " + mode);
        }
    }
}
