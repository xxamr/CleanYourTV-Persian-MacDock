package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.text.TextUtils;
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
                    + "&current=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_max"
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
        if (data == null) { addMessage(NAMES[selected] + "\n" + (failed ? "هوا در دسترس نیست" : "در حال دریافت")); return; }
        try {
            JSONObject json = new JSONObject(data);
            JSONObject current = json.getJSONObject("current"), daily = json.getJSONObject("daily");
            long age = System.currentTimeMillis() - prefs.getLong("observed_" + selected, 0);
            String state = age > STALE || age < -5 * 60 * 1000L ? "اطلاعات قدیمی" : failed ? "خطا در دریافت" : "";
            int currentCode = current.getInt("weather_code");
            boolean isDay = current.optInt("is_day", 1) != 0;
            addCurrent(NAMES[selected], currentCode, current.getDouble("temperature_2m"), isDay, state);
            JSONArray dates = daily.getJSONArray("time"), codes = daily.getJSONArray("weather_code"), temps = daily.getJSONArray("temperature_2m_max");
            DateTimeFormatter day = DateTimeFormatter.ofPattern("EEEE", new Locale("fa", "IR"));
            for (int i = 5; i >= 1; i--) {
                String name = LocalDate.parse(dates.getString(i)).format(day);
                addDay(name, codes.getInt(i), temps.getDouble(i));
                if (i > 1) addDayDivider();
            }
        } catch (Exception ignored) { card.removeAllViews(); addMessage(NAMES[selected] + "\nهوا در دسترس نیست"); }
    }
    private void addCurrent(String name, int code, double temperature, boolean isDay, String state) {
        LinearLayout column = column(2);
        column.addView(label(name, 14));
        LinearLayout row = horizontal();
        int iconSize = state.isEmpty() ? 44 : 32;
        row.addView(new WeatherIconView(context, code, isDay), new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)));
        TextView value = label(degrees(temperature), 21);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        row.addView(value);
        column.addView(row);
        if (!state.isEmpty()) column.addView(label(state, 10));
        column.setContentDescription(name + "، " + description(code, isDay) + "، " + degrees(temperature) + "، " + state);
    }
    private void addDay(String name, int code, double temperature) {
        LinearLayout column = column(1);
        column.addView(label(name, 11));
        LinearLayout row = horizontal();
        row.addView(new WeatherIconView(context, code, true), new LinearLayout.LayoutParams(dp(29), dp(29)));
        TextView value = label(degrees(temperature), 13);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        row.addView(value);
        column.addView(row);
        column.setContentDescription(name + "، " + description(code, true) + "، " + degrees(temperature));
    }
    private void addDayDivider() {
        View divider = new View(context);
        divider.setBackgroundColor(0x66C9DEFF);
        divider.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(1), dp(30));
        params.setMargins(dp(1), 0, dp(1), 0);
        card.addView(divider, params);
    }
    private LinearLayout column(int weight) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        card.addView(column, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight));
        return column;
    }
    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER);
        return row;
    }
    private TextView label(String value, float size) {
        TextView text = new TextView(context);
        text.setText(value); text.setTextColor(Color.WHITE); text.setTextSize(size);
        text.setTypeface(context.getResources().getFont(R.font.vazirmatn_regular));
        text.setGravity(Gravity.CENTER); text.setSingleLine(true); text.setEllipsize(TextUtils.TruncateAt.END);
        text.setIncludeFontPadding(false);
        return text;
    }
    private void addMessage(String message) {
        TextView text = label(message.replace("\n", " · "), 14);
        text.setSingleLine(false); text.setMaxLines(2);
        card.addView(text, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }
    private int dp(float value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
    private static String degrees(double n) { return String.format(new Locale("fa", "IR"), "%.0f°", n); }
    private static String description(int code, boolean day) {
        if (code == 0) return day ? "آفتابی" : "صاف";
        if (code >= 1 && code <= 2) return "نیمه‌ابری";
        if (code == 3) return "ابری";
        if (code == 45 || code == 48) return "مه‌آلود";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "برفی";
        if (code >= 95 && code <= 99) return "رعد و برق";
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "بارانی";
        return "وضعیت نامشخص";
    }
}
