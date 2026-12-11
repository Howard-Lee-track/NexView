package cn.nexview.mobile;

import android.app.Application;

/** Initialize localization before any activity, background service or model. */
public final class NexViewApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        L10n.initialize(this);
    }
}
