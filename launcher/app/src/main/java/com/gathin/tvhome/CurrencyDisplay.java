package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** PriceDB publishes TGJU open-market IRR; this screen converts it to toman. */
final class CurrencyDisplay {
    private static final long INTERVAL = 30 * 60 * 1000L;
    private final TextView view;
    private final SharedPreferences cache;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean active;
    private boolean fetchFailed;
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!active) return;
            worker.execute(() -> {
                boolean ok = fetch("usd");
                main.post(() -> { fetchFailed = !ok; if (active) render(); });
            });
            main.postDelayed(this, INTERVAL);
        }
    };

    CurrencyDisplay(Context context, TextView view) {
        this.view = view;
        cache = context.getApplicationContext().getSharedPreferences("sadnama_rates_v1", Context.MODE_PRIVATE);
    }

    void resume() { active = true; render(); main.removeCallbacks(refresh); main.post(refresh); }
    void pause() { active = false; main.removeCallbacks(refresh); }
    void close() { pause(); worker.shutdownNow(); }

    private boolean fetch(String symbol) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL("https://api.priceto.day/v1/latest/irr/" + symbol).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setInstanceFollowRedirects(false);
            if (conn.getResponseCode() != 200) return false;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = conn.getInputStream()) {
                byte[] buffer = new byte[1024];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (bytes.size() + n > 8192) return false;
                    bytes.write(buffer, 0, n);
                }
            }
            JSONObject data = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            long rials = data.getLong("price");
            String sourceTime = data.getString("time");
            long timestamp = Instant.parse(sourceTime).toEpochMilli();
            if (!data.optBoolean("success") || rials <= 0 || timestamp <= 0) return false;
            cache.edit().putLong(symbol + "_rials", rials).putLong(symbol + "_time", timestamp).apply();
            return true;
        } catch (Exception ignored) {
            // Preserve the timestamped cached value on network or parse failure.
            return false;
        } finally { if (conn != null) conn.disconnect(); }
    }

    private void render() {
        long rials = cache.getLong("usd_rials", 0);
        long time = cache.getLong("usd_time", 0);
        if (rials <= 0 || time <= 0) {
            String message = fetchFailed ? "اطلاعات در دسترس نیست" : "در حال دریافت";
            view.setText(message);
            view.setContentDescription("نرخ دلار: " + message);
            return;
        }
        long age = System.currentTimeMillis() - time;
        boolean stale = age > 2 * 60 * 60 * 1000L || age < -5 * 60 * 1000L;
        String price = NumberFormat.getIntegerInstance(new Locale("fa", "IR")).format(rials / 10);
        boolean warning = stale || fetchFailed;
        android.text.SpannableString text = new android.text.SpannableString(price + (warning ? " !" : ""));
        text.setSpan(new android.text.style.RelativeSizeSpan(1.7f), 0, price.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (warning) {
            text.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFCC66), price.length(), text.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        view.setText(text);
        String status = stale ? "، داده قدیمی" : fetchFailed ? "، خطا در دریافت" : "";
        view.setContentDescription("نرخ دلار: " + price + " تومان" + status);
    }
}
