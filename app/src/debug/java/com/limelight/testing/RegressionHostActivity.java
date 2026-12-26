package com.limelight.testing;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/** Keeps an instrumentation run visible without changing device power settings. */
public final class RegressionHostActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        TextView status = new TextView(this);
        status.setText("Moonlight 功能回归测试进行中\n测试结束后将自动返回");
        status.setTextSize(20);
        status.setGravity(Gravity.CENTER);
        setContentView(status);
    }
}
