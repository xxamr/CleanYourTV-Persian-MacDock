package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Remote-selected cities; forecasts are cached per city with source observation time. */
final class WeatherDisplay {
    static final String PREF = "sadnama_weather_v1";
    static final String[] NAMES = {"تهران", "مشهد", "اصفهان", "شیراز", "تبریز", "کرج", "اهواز", "قم", "رشت", "یزد", "کرمان", "بندرعباس"};
    private static final String[] COORDS = {"35.6892,51.3890", "36.2605,59.6168", "32.6546,51.6680", "29.5918,52.5837", "38.0962,46.2738", "35.8327,50.9916", "31.3183,48.6706", "34.6401,50.8764", "37.2808,49.5832", "31.8974,54.3569", "30.2839,57.0834", "27.1832,56.2666"};
    private static final long REFRESH = 30 * 60 * 1000L;
    private static final long STALE = 2 * 60 * 60 * 1000L;
    private final Context context;
    private final LinearLayout card;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private boolean active;
    private boolean failed;
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!active || !prefs.getBoolean("enabled", true)) return;
            final int city = city();
            executor.execute(() -> {
                boolean success = fetch(city);
                main.post(() -> { if (active && city == city()) { failed = !success; render(); } });
            });
            main.postDelayed(this, REFRESH);
        }
    };
    WeatherDisplay(Context context, LinearLayout card) {
        this.context = context;
        this.card = card;
        this.prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }
    static int selectedCity(SharedPreferences prefs) {
        return Math.max(0, Math.min(NAMES.length - 1, prefs.getInt("city", 0)));
    }
    private int city() { return selectedCity(prefs); }
    void resume() { active = true; failed = false; main.removeCallbacks(refresh); render(); main.post(refresh); }
    void pause() { active = false; main.removeCallbacks(refresh); }
    void close() { pause(); executor.shutdownNow(); }
    private boolean fetch(int city) {
        HttpURLConnection connection = null;
        try {
            String[] ll = COORDS[city].split(",");
            String url = "https://api.open-meteo.com/v1/forecast?latitude=" + ll[0] + "&longitude=" + ll[1]
                    + "&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max"
                    + "&timezone=Asia%2FTehran&forecast_days=6";
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(8000); connection.setReadTimeout(8000);
            connection.setInstanceFollowRedirects(false);
            if (connection.getResponseCode() != 200) return false;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[2048]; int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() + n > 32768) return false;
                    out.write(buffer, 0, n);
                }
            }
            String json = new String(out.toByteArray(), StandardCharsets.UTF_8);
            JSONObject data = new JSONObject(json);
            JSONObject current = data.getJSONObject("current");
            JSONObject daily = data.getJSONObject("daily");
            if (!Double.isFinite(current.getDouble("temperature_2m")) || current.getInt("weather_code") < 0
                    || daily.getJSONArray("time").length() < 6 || daily.getJSONArray("weather_code").length() < 6
                    || daily.getJSONArray("temperature_2m_max").length() < 6) return false;
            long observed = LocalDateTime.parse(current.getString("time"))
                    .atZone(ZoneId.of("Asia/Tehran")).toInstant().toEpochMilli();
            if (observed <= 0) return false;
            prefs.edit().putString("data_" + city, json).putLong("observed_" + city, observed).apply();
            return true;
        } catch (Exception ignored) { return false; }
        finally { if (connection != null) connection.disconnect(); }
    }
    private void render() {
        boolean enabled = prefs.getBoolean("enabled", true);
        card.setVisibility(enabled ? View.VISIBLE : View.INVISIBLE);
        if (!enabled) return;
        card.removeAllViews();
        int selected = city();
        String data = prefs.getString("data_" + selected, null);
        if (data == null) { add(NAMES[selected] + "\n" + (failed ? "هوا در دسترس نیست" : "در حال دریافت"), 2, 17); return; }
        try {
            JSONObject json = new JSONObject(data);
            JSONObject current = json.getJSONObject("current"), daily = json.getJSONObject("daily");
            long age = System.currentTimeMillis() - prefs.getLong("observed_" + selected, 0);
            String state = age > STALE || age < -5 * 60 * 1000L ? "\nاطلاعات قدیمی" : failed ? "\nخطا در دریافت" : "";
            add(NAMES[selected] + "\n" + icon(current.getInt("weather_code")) + "  "
                    + degrees(current.getDouble("temperature_2m")) + state, 2, 14);
            JSONArray dates = daily.getJSONArray("time"), codes = daily.getJSONArray("weather_code"), temps = daily.getJSONArray("temperature_2m_max");
            DateTimeFormatter day = DateTimeFormatter.ofPattern("EEEE", new Locale("fa", "IR"));
            for (int i = 1; i <= 5; i++) {
                String name = LocalDate.parse(dates.getString(i)).format(day);
                add(name + "\n" + icon(codes.getInt(i)) + "\n" + degrees(temps.getDouble(i)), 1, 12);
            }
        } catch (Exception ignored) { card.removeAllViews(); add(NAMES[selected] + "\nهوا در دسترس نیست", 2, 17); }
    }
    private void add(String value, int weight, int size) {
        TextView text = new TextView(context);
        text.setText(value); text.setTextColor(Color.WHITE); text.setTextSize(size);
        text.setTypeface(context.getResources().getFont(R.font.vazirmatn_regular));
        text.setGravity(Gravity.CENTER); text.setMaxLines(4);
        card.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight));
    }
    private static String degrees(double n) { return String.format(new Locale("fa", "IR"), "%.0f°", n); }
    private static String icon(int code) {
        if (code == 0) return "☀";
        if (code <= 3) return "⛅";
        if (code == 45 || code == 48) return "☁";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "❄";
        if (code >= 95 && code <= 99) return "⛈";
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "🌧";
        return "؟";
    }
}
