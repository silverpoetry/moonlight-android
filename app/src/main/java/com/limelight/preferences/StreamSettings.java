package com.limelight.preferences;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;

import com.limelight.BaseActivity;
import com.limelight.R;
import com.limelight.settings.android.AndroidAppPresentationSettingsLoader;

/** Standalone settings entry for shortcuts, compact detail pages and tests. */
public class StreamSettings extends BaseActivity {
    private SettingsCoordinator settings;

    @Override
    protected void onCreate(Bundle state) {
        if (AndroidAppPresentationSettingsLoader.shouldUseDarkTheme(
                this, AndroidAppPresentationSettingsLoader.load(this))) {
            setTheme(R.style.SettingsActivityDarkTheme);
        }
        super.onCreate(state);
        settings = new SettingsCoordinator(this, state, false);
        settings.renderer();
    }

    void handleDocumentActivityResult(int resultCode, Intent data) {
        settings.handleDocumentActivityResult(resultCode, data);
    }

    @Override protected void onResume() {
        super.onResume();
        settings.onResume();
    }

    @Override protected void onPause() {
        settings.onPause();
        super.onPause();
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (settings != null) settings.onConfigurationChanged();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        settings.save(state);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        if (settings != null) settings.destroy();
        super.onDestroy();
    }
}
