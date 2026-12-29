package com.limelight;

import android.content.res.Configuration;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import android.view.WindowManager;

import com.limelight.settings.android.AndroidAppLocale;
import com.limelight.stream.launch.android.RecoveryTimeline;
import com.limelight.ui.compose.components.PageOverlays;

import java.io.FileDescriptor;
import java.io.PrintWriter;

public class BaseActivity extends FragmentActivity {
    private final PageOverlays pageOverlays = new PageOverlays();

    public PageOverlays getPageOverlays() {
        return pageOverlays;
    }

    @Override
    public void dump(String prefix, FileDescriptor fd, PrintWriter writer, String[] args) {
        if (args != null && args.length == 1 && "stream-recovery".equals(args[0])) {
            RecoveryTimeline.dump(writer);
            return;
        }
        super.dump(prefix, fd, writer, args);
    }

    @Override
    protected void onDestroy() {
        pageOverlays.clear();
        super.onDestroy();
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AndroidAppLocale.migrateToPlatformLocales(this);
        if (!shouldEnableEdgeToEdge()) {
            return;
        }
        EdgeToEdge.enable(this);

        WindowManager.LayoutParams layoutParams = getWindow().getAttributes();
        layoutParams.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(layoutParams);
    }

    /** Streaming owns a separate system-bar and coordinate-space policy. */
    protected boolean shouldEnableEdgeToEdge() {
        return true;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (shouldEnableEdgeToEdge()) {
            // Refresh system-bar icon contrast when a system-following theme
            // changes without Activity recreation.
            EdgeToEdge.enable(this);
        }
    }
}
