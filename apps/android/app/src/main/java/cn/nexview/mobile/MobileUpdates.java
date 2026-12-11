package cn.nexview.mobile;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Button;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;

import javax.net.ssl.HttpsURLConnection;

/** A manual check downloads a verified APK before offering the system installer. */
final class MobileUpdates implements AutoCloseable {
    private static final String GITHUB = "https://github.com";
    private static final long MAX_PACKAGE = 512L * 1024 * 1024;
    private static final long MAX_PATCH_BASE = 64L * 1024 * 1024;
    private static final int MANIFEST_LIMIT = 128 * 1024;
    private static final String RELEASE_PATH = "/" + BuildConfig.UPDATE_REPOSITORY + "/releases/";

    static final String INSTALL_RESULT = "cn.nexview.mobile.UPDATE_INSTALL_RESULT";

    private record Asset(String name, long size, String hash) { }
    private record Delta(String baseVersion, long baseSize, String baseHash, Asset asset) { }
    private record Release(String version, int code, Asset asset, Delta delta) { }

    private final MainActivity activity;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private AlertDialog dialog;
    private AtomicBoolean active;
    private File downloaded;
    private Release downloadedRelease;
    private boolean closed;

    MobileUpdates(MainActivity activity) {
        this.activity = activity;
    }

    void check() {
        if (dialog != null && dialog.isShowing()) return;
        if (BuildConfig.UPDATE_REPOSITORY.isEmpty() || BuildConfig.UPDATE_PUBLIC_KEY.isEmpty()) {
            new AlertDialog.Builder(activity).setTitle(L10n.tr("检查更新"))
                    .setMessage(L10n.tr("当前版本未配置更新源"))
                    .setPositiveButton(L10n.tr("知道了"), null).show();
            return;
        }
        var request = new AtomicBoolean();
        active = request;
        var window = new AlertDialog.Builder(activity).setTitle(L10n.tr("检查更新"))
                .setMessage(L10n.tr("正在检查更新…"))
                .setNegativeButton(L10n.tr("取消"), null)
                .setPositiveButton(L10n.tr("安装更新"), null).create();
        dialog = window;
        window.setOnDismissListener(ignored -> {
            request.set(true);
            if (dialog == window) dialog = null;
        });
        window.show();
        Button install = window.getButton(AlertDialog.BUTTON_POSITIVE);
        install.setVisibility(android.view.View.GONE);
        if (downloaded != null && downloaded.isFile()) {
            presentReady(window, install, downloadedRelease);
            return;
        }
        worker.execute(() -> {
            File apk = null;
            try {
                Release release = checkManifest();
                if (release.code() <= BuildConfig.VERSION_CODE) {
                    post(window, request, () -> window.setMessage(L10n.tr("当前已是最新版本")));
                    return;
                }
                apk = download(release, request, progress -> post(window, request, () ->
                        window.setMessage(L10n.tr("正在下载更新…") + " " + progress + "%")));
                File result = apk;
                activity.runOnUiThread(() -> {
                    if (closed || request.get() || !window.isShowing()) {
                        result.delete();
                        return;
                    }
                    downloaded = result;
                    downloadedRelease = release;
                    presentReady(window, install, release);
                });
                apk = null;
            } catch (Exception error) {
                post(window, request, () -> window.setMessage(L10n.tr("更新未完成，可重试或手动安装。")));
            } finally {
                if (apk != null) apk.delete();
            }
        });
    }

    private void post(AlertDialog window, AtomicBoolean request, Runnable action) {
        if (!request.get()) activity.runOnUiThread(() -> {
            if (!closed && !request.get() && window.isShowing()) action.run();
        });
    }

    private void presentReady(AlertDialog window, Button button, Release release) {
        window.setMessage("NexView " + release.version() + "\n" + L10n.tr("已下载，可以安装"));
        button.setVisibility(android.view.View.VISIBLE);
        button.setOnClickListener(ignored -> {
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                Intent permission = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", activity.getPackageName(), null));
                try {
                    activity.startActivity(permission);
                } catch (android.content.ActivityNotFoundException error) {
                    window.setMessage(L10n.tr("更新未完成，请手动下载安装。"));
                }
                return;
            }
            File packageFile = downloaded;
            button.setEnabled(false);
            window.setMessage(L10n.tr("正在准备更新…"));
            AtomicBoolean request = active;
            worker.execute(() -> {
                try {
                    install(packageFile, release, request);
                    post(window, request, window::dismiss);
                } catch (Exception error) {
                    post(window, request, () -> {
                        button.setEnabled(true);
                        window.setMessage(L10n.tr("更新未完成，可重试或手动安装。"));
                    });
                }
            });
        });
    }

    private static Release checkManifest() throws Exception {
        ByteArrayOutputStream contents = new ByteArrayOutputStream();
        try (InputStream in = open(GITHUB + RELEASE_PATH + "latest/download/nexview-update.json")) {
            stream(in, contents, MANIFEST_LIMIT, new AtomicBoolean(), ignored -> { });
        }
        JSONObject envelope = new JSONObject(contents.toString("UTF-8")).getJSONObject("downloads")
                .getJSONObject("android-arm64").getJSONObject("update");
        String payload = envelope.getString("payload");
        if (!NativeSession.nVerifyUpdateSignature(payload.getBytes(StandardCharsets.UTF_8),
                envelope.getString("signature"), BuildConfig.UPDATE_PUBLIC_KEY)) {
            throw new IOException("Invalid update signature");
        }
        JSONObject data = new JSONObject(payload);
        String version = data.getString("version");
        int code = data.getInt("version_code");
        Asset full = asset(data);
        if (data.getInt("schema") != 1 || !"android-arm64".equals(data.getString("platform"))
                || !version.matches("[0-9]+\\.[0-9]+\\.[0-9]+") || code < 1
                || !full.name().equals("nexview-android-arm64-v" + version + ".apk")
                || !releaseUrl(version, full.name()).equals(data.getString("url"))) {
            throw new IOException("Invalid update package");
        }
        Delta delta = null;
        if (data.has("delta")) {
            JSONObject value = data.getJSONObject("delta");
            String baseVersion = value.getString("base_version");
            long baseSize = value.getLong("base_size");
            String baseHash = value.getString("base_sha256");
            Asset patch = asset(value);
            if (!baseVersion.matches("[0-9]+\\.[0-9]+\\.[0-9]+")
                    || !baseHash.matches("[0-9a-f]{64}") || baseSize < 1 || baseSize > MAX_PATCH_BASE
                    || !patch.name().equals(full.name() + ".from-" + baseVersion + ".zst")
                    || patch.size() >= full.size() || full.size() > MAX_PATCH_BASE) {
                throw new IOException("Invalid update patch");
            }
            delta = new Delta(baseVersion, baseSize, baseHash, patch);
        }
        return new Release(version, code, full, delta);
    }

    private static Asset asset(JSONObject data) throws Exception {
        String name = data.getString("filename");
        long size = data.getLong("size");
        String hash = data.getString("sha256");
        if (name.length() > 180 || size < 1 || size > MAX_PACKAGE || !hash.matches("[0-9a-f]{64}")) {
            throw new IOException("Invalid update metadata");
        }
        return new Asset(name, size, hash);
    }

    private File download(Release release, AtomicBoolean request, IntConsumer progress) throws Exception {
        File apk = File.createTempFile("nexview-update-", ".apk", activity.getCacheDir());
        boolean verified = false;
        try {
            Delta delta = release.delta();
            if (delta != null && delta.baseVersion().equals(BuildConfig.VERSION_NAME)) {
                File patch = File.createTempFile("nexview-update-", ".zst", activity.getCacheDir());
                try {
                    File base = new File(activity.getApplicationInfo().sourceDir);
                    verify(base, delta.baseSize(), delta.baseHash(), request);
                    fetchAsset(release.version(), delta.asset(), patch, request, progress);
                    if (!NativeSession.nApplyUpdatePatch(base.getPath(), patch.getPath(), apk.getPath(),
                            release.asset().size(), request)) {
                        throw new IOException("Update patch could not be applied");
                    }
                    verify(apk, release.asset().size(), release.asset().hash(), request);
                    verified = true;
                    return apk;
                } catch (Exception error) {
                    if (request.get()) throw error;
                } finally {
                    patch.delete();
                }
            }
            fetchAsset(release.version(), release.asset(), apk, request, progress);
            verified = true;
            return apk;
        } finally {
            if (!verified) apk.delete();
        }
    }

    private static void fetchAsset(String version, Asset asset, File destination,
                                   AtomicBoolean request, IntConsumer progress) throws Exception {
        try (InputStream in = open(releaseUrl(version, asset.name()));
             OutputStream out = new FileOutputStream(destination)) {
            stream(in, out, asset.size(), request, progress);
        }
        verify(destination, asset.size(), asset.hash(), request);
    }

    private static String releaseUrl(String version, String name) {
        return GITHUB + RELEASE_PATH + "download/v" + version + "/" + name;
    }

    private static InputStream open(String url) throws IOException {
        URI uri = URI.create(url);
        for (int hop = 0; hop < 5; ++hop) {
            String host = uri.getHost();
            boolean allowed = ("github.com".equals(host) && uri.getRawPath().startsWith(RELEASE_PATH))
                    || "release-assets.githubusercontent.com".equals(host)
                    || "objects.githubusercontent.com".equals(host);
            if (!allowed || !"https".equals(uri.getScheme()) || uri.getUserInfo() != null
                    || uri.getPort() != -1 || uri.getFragment() != null) {
                throw new IOException("Unexpected update endpoint");
            }
            HttpsURLConnection connection = (HttpsURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("Accept-Encoding", "identity");
            boolean streaming = false;
            try {
                int status = connection.getResponseCode();
                if (status == 200) {
                    InputStream input = connection.getInputStream();
                    streaming = true;
                    return new java.io.FilterInputStream(input) {
                        @Override public void close() throws IOException {
                            try { super.close(); } finally { connection.disconnect(); }
                        }
                    };
                }
                String redirect = connection.getHeaderField("Location");
                if (status < 300 || status >= 400 || redirect == null) {
                    throw new IOException("GitHub update download failed");
                }
                uri = uri.resolve(redirect);
            } finally {
                if (!streaming) connection.disconnect();
            }
        }
        throw new IOException("Too many update redirects");
    }

    private static void stream(InputStream in, OutputStream out, long limit,
                               AtomicBoolean request, IntConsumer progress) throws IOException {
        byte[] data = new byte[65536];
        long length = 0;
        int last = -1;
        for (int count; (count = in.read(data)) != -1; ) {
            if (request.get() || count > limit - length) throw new IOException("Update download interrupted");
            out.write(data, 0, count);
            length += count;
            int percent = (int) (length * 100 / limit);
            if (percent != last) {
                last = percent;
                progress.accept(percent);
            }
        }
    }

    private static void verify(File file, long size, String hash, AtomicBoolean request) throws Exception {
        if (file.length() != size) throw new IOException("Update size mismatch");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] data = new byte[65536];
            for (int length; (length = in.read(data)) != -1; ) {
                if (request.get()) throw new IOException("Update cancelled");
                digest.update(data, 0, length);
            }
        }
        StringBuilder actual = new StringBuilder(64);
        for (byte value : digest.digest()) {
            actual.append(Character.forDigit((value >>> 4) & 15, 16))
                  .append(Character.forDigit(value & 15, 16));
        }
        if (!hash.contentEquals(actual)) throw new IOException("Update hash mismatch");
    }

    private void install(File apk, Release release, AtomicBoolean request) throws Exception {
        verify(apk, release.asset().size(), release.asset().hash(), request);
        Context context = activity.getApplicationContext();
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        var params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        params.setSize(release.asset().size());
        int sessionId = installer.createSession(params);
        boolean committed = false;
        try (var session = installer.openSession(sessionId)) {
            try (var input = new FileInputStream(apk);
                 var output = session.openWrite("base.apk", 0, release.asset().size())) {
                stream(input, output, release.asset().size(), request, ignored -> { });
                session.fsync(output);
            }
            if (request.get()) throw new IOException("Update cancelled");
            Intent intent = new Intent(context, UpdateInstallReceiver.class).setAction(INSTALL_RESULT);
            PendingIntent result = PendingIntent.getBroadcast(context, sessionId, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(result.getIntentSender());
            committed = true;
        } finally {
            if (!committed) installer.abandonSession(sessionId);
        }
    }

    @Override public void close() {
        closed = true;
        if (active != null) active.set(true);
        if (dialog != null) dialog.dismiss();
        worker.shutdown();
        if (downloaded != null) downloaded.delete();
    }
}
