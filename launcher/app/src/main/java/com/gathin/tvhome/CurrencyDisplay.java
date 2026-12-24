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
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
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
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!active) return;
            worker.execute(() -> {
                fetch("usd");
                fetch("eur");
                main.post(() -> { if (active) render(); });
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

    private void fetch(String symbol) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL("https://api.priceto.day/v1/latest/irr/" + symbol).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setInstanceFollowRedirects(false);
            if (conn.getResponseCode() != 200) return;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = conn.getInputStream()) {
                byte[] buffer = new byte[1024];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (bytes.size() + n > 8192) return;
                    bytes.write(buffer, 0, n);
                }
            }
            JSONObject data = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            long rials = data.getLong("price");
            String sourceTime = data.getString("time");
            long timestamp = Instant.parse(sourceTime).toEpochMilli();
            if (!data.optBoolean("success") || rials <= 0 || timestamp <= 0) return;
            cache.edit().putLong(symbol + "_rials", rials).putLong(symbol + "_time", timestamp).apply();
        } catch (Exception ignored) {
            // Preserve the timestamped cached value on network or parse failure.
        } finally { if (conn != null) conn.disconnect(); }
    }

    private void render() {
        view.setText(row("usd", "دلار") + "\n" + row("eur", "یورو") + "\nمنبع: TGJU از طریق PriceDB");
    }

    private String row(String key, String label) {
        long rials = cache.getLong(key + "_rials", 0);
        long time = cache.getLong(key + "_time", 0);
        if (rials <= 0 || time <= 0) return label + ": ناموجود";
        NumberFormat number = NumberFormat.getIntegerInstance(new Locale("fa", "IR"));
        SimpleDateFormat date = new SimpleDateFormat("MM/dd HH:mm", Locale.US);
        date.setTimeZone(TimeZone.getTimeZone("Asia/Tehran"));
        long age = System.currentTimeMillis() - time;
        String old = age > 2 * 60 * 60 * 1000L || age < -5 * 60 * 1000L ? "، قدیمی" : "";
        return label + ": " + number.format(rials / 10) + " تومان · " + date.format(new Date(time)) + old;
    }
}
