package cn.nexview.mobile;

import android.content.Context;
import android.content.SharedPreferences;

final class DevicePreferences {
    static SharedPreferences open(Context context, String server, String remote) {
        return context.getSharedPreferences("device-" + DeviceKey.forRemote(server, remote), Context.MODE_PRIVATE);
    }

    static void remember(SharedPreferences store, RemoteVideoSettings settings) {
        if (settings.pending || settings.failed || settings.requestId == 0
                || settings.appliedRequestId != settings.requestId) return;
        RemoteVideoSettings.Values v = settings.applied;
        store.edit().putInt("quality", v.quality).putInt("fps", v.frameRate)
                .putInt("preference", v.preference).putInt("bitrate", v.bitrateMbps).apply();
    }

    static RemoteVideoSettings.Values restore(SharedPreferences store, RemoteVideoSettings settings) {
        RemoteVideoSettings.Values v = settings.selection;
        int fps = store.getInt("fps", v.frameRate);
        RemoteVideoSettings.Values saved = new RemoteVideoSettings.Values(
                store.getInt("quality", v.quality), settings.highFrameRate ? fps : Math.min(fps, 60),
                store.getInt("preference", v.preference),
                settings.bitrateSupported ? store.getInt("bitrate", 0) : 0);
        return saved.valid() ? saved : v;
    }
}
