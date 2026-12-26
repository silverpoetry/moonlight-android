package com.limelight.utils;

import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.Objects;

/** Android-version compatibility for short local UI vibration pulses. */
public final class AndroidVibratorCompat {
    private AndroidVibratorCompat() {
    }

    public static void vibrateOneShot(Vibrator vibrator, long durationMs) {
        Objects.requireNonNull(vibrator, "vibrator");
        vibrator.vibrate(VibrationEffect.createOneShot(
                durationMs,
                VibrationEffect.DEFAULT_AMPLITUDE));
    }
}
