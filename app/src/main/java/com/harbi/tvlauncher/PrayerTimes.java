package com.harbi.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Prayer times from Aladhan (timingsByCity), cached locally for offline use. */
public final class PrayerTimes {

    public static final String[] KEYS = {"Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"};
    public static final String[] NAMES = {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"};
    // Indices of the five obligatory prayers inside KEYS (Sunrise is informational).
    public static final int[] FIVE = {0, 2, 3, 4, 5};

    public static final String[] CITY_AR = {"الرياض", "جدة", "مكة المكرمة", "المدينة المنورة", "الدمام", "الخبر", "بريدة", "أبها", "تبوك", "حائل"};
    public static final String[] CITY_EN = {"Riyadh", "Jeddah", "Makkah", "Madinah", "Dammam", "Khobar", "Buraydah", "Abha", "Tabuk", "Hail"};

    public static final String[] METHOD_AR = {"أم القرى", "رابطة العالم الإسلامي", "الهيئة المصرية", "أمريكا الشمالية", "كراتشي", "دبي", "الكويت", "قطر"};
    public static final int[] METHOD_ID = {4, 3, 5, 2, 1, 16, 9, 10};

    private static final String PREFS = "prayer_cache";

    private PrayerTimes() {}

    public interface Callback {
        void onResult(String[] times, boolean fromCache);
    }

    /** Returns cached times immediately (if any), then refreshes from network. */
    public static void load(Context ctx, int cityIdx, int methodIdx, Callback cb) {
        String[] cached = readCache(ctx, cityIdx, methodIdx);
        if (cached != null) cb.onResult(cached, true);
        new Thread(() -> {
            String[] fresh = fetch(cityIdx, methodIdx);
            if (fresh != null) {
                writeCache(ctx, cityIdx, methodIdx, fresh);
                cb.onResult(fresh, false);
            } else if (cached == null) {
                cb.onResult(null, false);
            }
        }).start();
    }

    private static String[] fetch(int cityIdx, int methodIdx) {
        HttpURLConnection conn = null;
        try {
            String url = "https://api.aladhan.com/v1/timingsByCity?city="
                    + URLEncoder.encode(CITY_EN[cityIdx], "UTF-8")
                    + "&country=SA&method=" + METHOD_ID[methodIdx];
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "AlHarbiTVLauncher/2.0");
            if (conn.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject timings = new JSONObject(sb.toString())
                    .getJSONObject("data").getJSONObject("timings");
            String[] out = new String[KEYS.length];
            for (int i = 0; i < KEYS.length; i++) {
                String v = timings.optString(KEYS[i], "");
                out[i] = v.length() >= 5 ? v.substring(0, 5) : v;
            }
            return out[0].isEmpty() ? null : out;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String cacheKey(int cityIdx, int methodIdx) {
        return cityIdx + "_" + methodIdx;
    }

    private static String[] readCache(Context ctx, int cityIdx, int methodIdx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(cacheKey(cityIdx, methodIdx), null);
        if (raw == null) return null;
        String[] parts = raw.split(",");
        return parts.length == KEYS.length ? parts : null;
    }

    private static void writeCache(Context ctx, int cityIdx, int methodIdx, String[] times) {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(cacheKey(cityIdx, methodIdx), String.join(",", times))
                .putString(cacheKey(cityIdx, methodIdx) + "_date", today)
                .apply();
    }

    /** Minutes since midnight for "HH:mm", or -1. */
    public static int toMinutes(String hhmm) {
        try {
            String[] p = hhmm.trim().split(":");
            return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
        } catch (Exception e) {
            return -1;
        }
    }

    /** Index into KEYS of the next obligatory prayer, and minutes remaining via out[0]. */
    public static int nextPrayer(String[] times, int[] minutesLeft) {
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        for (int idx : FIVE) {
            int t = toMinutes(times[idx]);
            if (t > nowMin) {
                minutesLeft[0] = t - nowMin;
                return idx;
            }
        }
        int fajr = toMinutes(times[0]);
        minutesLeft[0] = (24 * 60 - nowMin) + Math.max(fajr, 0);
        return 0;
    }

    /** Index into KEYS of the current obligatory prayer (last one whose time entered). */
    public static int currentPrayer(String[] times) {
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int current = 5; // Isha of the previous day, before Fajr.
        for (int idx : FIVE) {
            int t = toMinutes(times[idx]);
            if (t >= 0 && t <= nowMin) current = idx;
        }
        return current;
    }

    public static String format12(String hhmm) {
        int m = toMinutes(hhmm);
        if (m < 0) return hhmm;
        int h = m / 60, min = m % 60;
        String suffix = h < 12 ? "ص" : "م";
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return String.format(Locale.US, "%d:%02d %s", h12, min, suffix);
    }

    public static String formatRemaining(int minutes) {
        if (minutes <= 0) return "الآن";
        int h = minutes / 60, m = minutes % 60;
        if (h == 0) return "بعد " + m + " دقيقة";
        if (m == 0) return "بعد " + h + (h == 1 ? " ساعة" : " ساعات");
        return "بعد " + h + (h == 1 ? " ساعة" : " ساعات") + " و" + m + " دقيقة";
    }
}
