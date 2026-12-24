package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Button;
import androidx.core.content.FileProvider;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Manual and foreground automatic checks; candidate verification precedes Android installation. */
final class LauncherUpdater {
    private static final String MANIFEST = "https://sadnama.com/os-update.json";
    private static final String APK_URL = UpdatePolicy.APK_URL;
    private static final int MAX_APK = 32 * 1024 * 1024;
    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final long CHECK_INTERVAL = 3 * 60 * 60 * 1000L;
    private static final long RETRY_INTERVAL = 15 * 60 * 1000L;
    private boolean busy;
    private boolean closed;
    private boolean automaticMode;
    private boolean foreground;
    private long nextCheckAt;
    private long dismissedVersion = -1;
    private long pendingVersion = -1;
    private String pendingHash;
    private String pendingName;
    private File pendingInstall;
    private AlertDialog automaticDialog;
    private final Runnable automaticCheck = () -> {
        if (!foreground || closed) return;
        if (busy) { main.postDelayed(automaticCheckRunnable(), 30_000L); return; }
        checkInternal(true);
    };
    // A method avoids a self-reference from the field initializer above.
    private Runnable automaticCheckRunnable() { return automaticCheck; }

    LauncherUpdater(Activity activity) { this.activity = activity; }
    void close() {
        closed = true;
        main.removeCallbacks(automaticCheck);
        if (automaticDialog != null) { automaticDialog.dismiss(); automaticDialog = null; }
        worker.shutdownNow();
    }
    void check() { checkInternal(false); }
    void resumeAutomatic() {
        automaticMode = true;
        foreground = true;
        presentPending();
        scheduleAutomatic();
    }
    void pauseAutomatic() {
        foreground = false;
        main.removeCallbacks(automaticCheck);
        if (automaticDialog != null) { automaticDialog.dismiss(); automaticDialog = null; }
    }
    void onWindowFocus() { presentPending(); }
    long dismissedVersion() { return dismissedVersion; }
    void restoreDismissedVersion(long version) { dismissedVersion = version; }
    private void scheduleAutomatic() {
        main.removeCallbacks(automaticCheck);
        if (!foreground || closed) return;
        long delay = AutomaticUpdatePolicy.delayUntilCheck(SystemClock.elapsedRealtime(), nextCheckAt);
        main.postDelayed(automaticCheck, delay);
    }
    private void checkInternal(boolean automatic) {
        if (busy) return;
        busy = true;
        if (!automatic) message("در حال بررسی به‌روزرسانی…");
        worker.execute(() -> {
            try {
                JSONObject info = new JSONObject(new String(readUrl(MANIFEST, 16384), StandardCharsets.UTF_8));
                long remoteVersion = info.getLong("versionCode");
                String url = info.getString("url"), hash = info.getString("sha256");
                String rawName = info.optString("versionName", "");
                String name = rawName.matches("[A-Za-z0-9._-]{1,32}") ? rawName : "";
                if (!UpdatePolicy.validMetadata(url, hash, remoteVersion))
                    throw new Exception("اطلاعات به‌روزرسانی نامعتبر است.");
                long installed = version(activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0));
                post(() -> {
                    busy = false;
                    if (automatic) {
                        nextCheckAt = SystemClock.elapsedRealtime() + CHECK_INTERVAL;
                        if (AutomaticUpdatePolicy.shouldNotify(remoteVersion, installed, dismissedVersion)) {
                            pendingVersion = remoteVersion;
                            pendingHash = hash;
                            pendingName = name;
                            presentPending();
                        } else {
                            pendingVersion = -1;
                        }
                        scheduleAutomatic();
                    } else if (remoteVersion <= installed) {
                        message("آخرین نسخه نصب است.");
                    } else {
                        showAvailable(remoteVersion, hash, name, false);
                    }
                });
            } catch (Exception e) {
                post(() -> {
                    busy = false;
                    if (automatic) {
                        nextCheckAt = SystemClock.elapsedRealtime() + RETRY_INTERVAL;
                        scheduleAutomatic();
                    } else {
                        message("بررسی به‌روزرسانی ممکن نشد. اتصال اینترنت را بررسی کنید.");
                    }
                });
            }
        });
    }
    private void presentPending() {
        if (!automaticMode || !foreground || closed || activity.isFinishing() || !activity.hasWindowFocus()) return;
        if (automaticDialog != null && automaticDialog.isShowing()) return;
        if (pendingInstall != null) {
            File file = pendingInstall;
            pendingInstall = null;
            promptInstall(file);
            return;
        }
        if (pendingVersion > 0 && pendingVersion != dismissedVersion) {
            showAvailable(pendingVersion, pendingHash, pendingName, true);
        }
    }
    private void showAvailable(long remoteVersion, String hash, String name, boolean automatic) {
        if (closed || activity.isFinishing()) return;
        String description = name == null || name.trim().isEmpty()
                ? "نسخهٔ جدید لانچر برای نصب در دسترس است."
                : "نسخهٔ " + name + " برای نصب در دسترس است.";
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("نسخهٔ جدید آماده است")
                .setMessage(description)
                .setPositiveButton("دریافت و نصب", (d, w) -> {
                    if (automatic) { dismissedVersion = remoteVersion; pendingVersion = -1; }
                    download(remoteVersion, hash);
                })
                .setNegativeButton("بعداً", (d, w) -> {
                    if (automatic) { dismissedVersion = remoteVersion; pendingVersion = -1; }
                }).create();
        if (automatic) {
            automaticDialog = dialog;
            dialog.setOnCancelListener(d -> { dismissedVersion = remoteVersion; pendingVersion = -1; });
            dialog.setOnDismissListener(d -> { if (automaticDialog == dialog) automaticDialog = null; });
        }
        dialog.setOnShowListener(d -> {
            GradientDrawable panel = new GradientDrawable();
            panel.setColor(0xFF0B2635);
            panel.setCornerRadius(dp(16));
            panel.setStroke(dp(1), 0xFF7196A4);
            if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(panel);
            Button install = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            Button later = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            styleButton(install);
            styleButton(later);
            install.requestFocus();
        });
        dialog.show();
    }
    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
    private void styleButton(Button button) {
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(0xFF5CE8D4);
        focused.setCornerRadius(dp(9));
        focused.setStroke(dp(2), Color.WHITE);
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(0xFF173D4B);
        normal.setCornerRadius(dp(9));
        normal.setStroke(dp(1), 0xFF91AEB8);
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_focused}, focused);
        background.addState(new int[]{}, normal);
        button.setBackground(background);
        button.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFF002A31, Color.WHITE}));
        button.setAllCaps(false);
        button.setTextSize(18);
        button.setPadding(dp(16), dp(6), dp(16), dp(6));
    }
    private void download(long expectedVersion, String expectedHash) {
        if (busy) return;
        busy = true; message("در حال دانلود به‌روزرسانی…");
        worker.execute(() -> {
            File directory = new File(activity.getCacheDir(), "launcher-updates");
            File file = new File(directory, "sadnama-os-update.apk");
            try {
                if (!directory.isDirectory() && !directory.mkdirs()) throw new Exception("Storage unavailable");
                byte[] apk = readUrl(APK_URL, MAX_APK);
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(apk);
                if (!MessageDigest.isEqual(digest, hex(expectedHash))) throw new Exception("هش فایل مطابقت ندارد.");
                try (FileOutputStream output = new FileOutputStream(file)) { output.write(apk); output.getFD().sync(); }
                PackageManager pm = activity.getPackageManager();
                int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
                PackageInfo current = pm.getPackageInfo(activity.getPackageName(), flags);
                PackageInfo candidate = pm.getPackageArchiveInfo(file.getAbsolutePath(), flags);
                if (candidate == null || !UpdatePolicy.acceptCandidate(activity.getPackageName(), candidate.packageName,
                        version(current), version(candidate), expectedVersion, sameSigner(current, candidate))) throw new Exception("فایل با نسخه نصب‌شده سازگار نیست.");
                post(() -> {
                    busy = false;
                    if (automaticMode && (!foreground || !activity.hasWindowFocus())) pendingInstall = file;
                    else promptInstall(file);
                });
            } catch (Exception e) { file.delete(); fail("دانلود یا بررسی سازگاری ناموفق بود. فایل نصب نخواهد شد."); }
        });
    }
    private void promptInstall(File file) {
        if (closed || activity.isFinishing()) return;
        new AlertDialog.Builder(activity).setTitle("نصب نسخه جدید")
                .setMessage("نام بسته، نسخه و امضای فایل بررسی شد. نصب را در پنجره اندروید تأیید کنید.")
                .setPositiveButton("ادامه", (d, w) -> {
                    if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
                        new AlertDialog.Builder(activity).setTitle("اجازه نصب لازم است")
                                .setMessage("در تنظیمات اجازه نصب از این برنامه را فعال کنید؛ سپس دوباره به‌روزرسانی را بررسی کنید.")
                                .setPositiveButton("تنظیمات", (d2, w2) -> open(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + activity.getPackageName()))))
                                .setNegativeButton(android.R.string.cancel, null).show();
                        return;
                    }
                    Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", file);
                    open(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                }).setNegativeButton(android.R.string.cancel, null).show();
    }
    private void open(Intent intent) {
        try { activity.startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException e) { message("باز کردن نصب‌کننده ممکن نشد."); }
    }
    private static long version(PackageInfo info) { return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode; }
    private static Signature[] signatures(PackageInfo info) {
        if (Build.VERSION.SDK_INT >= 28) return info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        return info.signatures;
    }
    private static boolean sameSigner(PackageInfo a, PackageInfo b) {
        Signature[] x = signatures(a), y = signatures(b);
        return x != null && y != null && x.length == 1 && y.length == 1 && MessageDigest.isEqual(x[0].toByteArray(), y[0].toByteArray());
    }
    private static byte[] hex(String text) {
        byte[] out = new byte[text.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(text.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
    private static byte[] readUrl(String address, int limit) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        try {
            conn.setConnectTimeout(10000); conn.setReadTimeout(15000); conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false); conn.setRequestProperty("Cache-Control", "no-cache");
            if (conn.getResponseCode() != 200) throw new Exception("HTTP error");
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) != -1) { if (out.size() + n > limit) throw new Exception("File too large"); out.write(b, 0, n); }
                return out.toByteArray();
            }
        } finally { conn.disconnect(); }
    }
    private void post(Runnable task) { main.post(() -> { if (!closed) task.run(); }); }
    private void fail(String error) { post(() -> { busy = false; message(error); }); }
    private void message(String text) { if (!closed && !activity.isFinishing()) android.widget.Toast.makeText(activity, text, android.widget.Toast.LENGTH_LONG).show(); }
}
