package me.elizarov.weather;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/** Offline cache-to-Settings integration, always restores its shared value and isolated preferences. */
final class WeatherSharingChecks {
    /** Uses the real settings UI, forecast cache and automatic JobService publication. */
    static String live(Instrumentation test) throws Exception {
        Context context = test.getTargetContext();
        require("1".equals(Class.forName("android.os.SystemProperties").getMethod("get", String.class)
                .invoke(null, "ro.kernel.qemu")), "emulator-only integration");
        require(WeatherSharing.permitted(context), "app UID has publication permission");
        Instrumentation.ActivityMonitor monitor = test.addMonitor(WeatherSettingsActivity.class.getName(), null, false);
        android.app.Activity activity;
        try {
            context.sendBroadcast(new android.content.Intent(context, SettingsLaunchReceiver.class));
            activity = test.waitForMonitorWithTimeout(monitor, 10000);
            require(activity != null, "settings opened through passenger widget route");
        } finally {
            test.removeMonitor(monitor);
        }
        test.waitForIdleSync();
        test.runOnMainSync(() -> {
            android.view.View root = activity.getWindow().getDecorView();
            require(root.findViewWithTag("share_weather") == null, "automatic publication has no settings toggle");
            int[] point = new int[2];
            root.getLocationOnScreen(point);
            require(point[0] >= 2560, "settings remain above passenger widget");
        });
        long startedAt = System.currentTimeMillis();
        WeatherSharing.configurationChanged(context);
        long deadline = android.os.SystemClock.elapsedRealtime() + 45000;
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            String own = WeatherSharing.status(context).getString("last_json", null);
            android.app.job.JobInfo next = context.getSystemService(android.app.job.JobScheduler.class)
                    .getPendingJob(WeatherSharing.JOB);
            if (own != null && own.equals(read(context)) && next != null && next.getMinLatencyMillis() > 0) {
                JSONObject value = new JSONObject(own);
                require(value.length() == 8 && value.getLong("time") >= startedAt, "JobService wrote complete contract");
                test.waitForIdleSync();
                return "PASS: no publication toggle, passenger settings placement, real cached forecast → automatic JobScheduler → "
                        + "app-UID Global write/readback; next independent publication scheduled. JSON=" + own;
            }
            android.os.SystemClock.sleep(250);
        }
        throw new AssertionError("background publication did not complete: " + WeatherSharing.status(context).getString("state", ""));
    }

    static String run(Instrumentation test) throws Exception {
        Context base = test.getTargetContext();
        require("1".equals(Class.forName("android.os.SystemProperties").getMethod("get", String.class)
                .invoke(null, "ro.kernel.qemu")), "emulator-only integration");
        require(WeatherSharing.permitted(base), "WRITE_SECURE_SETTINGS granted to app UID, without shell identity");
        Context context = isolated(base);
        String original = Settings.Global.getString(base.getContentResolver(), WeatherSharing.KEY);
        Set<String> own = new HashSet<>();
        TimeZone saved = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"));
            long now = System.currentTimeMillis();
            configure(context, "openmeteo");
            seed(context, openMeteo(now, true, 71), now, "55.70000,37.50000");
            String area = "Озеро \"Тест\" — " + "Длинное имя 🌨 ".repeat(12);
            WeatherSource.OPEN_METEO.provider.cache(context).edit().putString("city", area).commit();
            WeatherPublication sample = WeatherPublication.read(context, WeatherConfig.read(context), now);
            JSONObject contract = new JSONObject(sample.json(now));
            require(contract.length() == 8, "exactly eight OEM fields");
            require(contract.get("condition") instanceof String && contract.getString("condition").equals("小雪"), "normalized Chinese condition");
            require(contract.get("temperature") instanceof Integer && contract.getInt("temperature") < 0, "negative integer temperature");
            require(contract.get("time") instanceof Long, "64-bit millisecond time");
            require(contract.get("lowTemp") instanceof String && contract.get("highTemp") instanceof String, "string extremes");
            require(contract.getString("area").equals(area), "Unicode, quotes and long city name round-trip");
            for (String field : new String[]{"sunrise", "sunset"}) {
                require(contract.getString(field).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"), "solar timestamp with seconds");
                java.time.LocalDateTime.parse(contract.getString(field), DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            }
            SolarTimes solar = SolarTimes.calculate(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate(),
                    ZoneId.systemDefault(), 55.7, 37.5);
            require(contract.getString("sunrise").equals(format(solar.sunrise)), "3D solar clocks use Android local zone, not UTC+8");

            WeatherSharing.update(context, now, () -> true);
            String first = remember(base, own);
            require(first != null && new JSONObject(first).length() == 8, "own UID publishes complete JSON");
            require(new JSONObject(first).getLong("time") >= now, "time is actual write time, not fetch time");
            WeatherSharing.update(context, now + 1000, () -> true);
            require(first.equals(read(base)), "same data never refreshes time each minute");

            String foreign = new JSONObject(first).put("condition", "晴").put("area", "OEM test writer").put("time", 1L).toString();
            own.add(foreign);
            Settings.Global.putString(base.getContentResolver(), WeatherSharing.KEY, foreign);
            WeatherSharing.update(context, now + 2000, () -> true);
            require(foreign.equals(read(base)), "unchanged forecast does not fight another writer");
            WeatherSource.OPEN_METEO.provider.cache(context).edit().remove("forecast").commit();
            WeatherSharing.update(context, now, () -> true);
            require(foreign.equals(read(base)), "missing forecast preserves a foreign value");

            seed(context, openMeteo(now, true, 71), now, "55.70000,37.50000");
            WeatherSharing.update(context, now, () -> true);
            remember(base, own);
            WeatherSource.OPEN_METEO.provider.cache(context).edit().remove("forecast").commit();
            WeatherSharing.update(context, now, () -> true);
            require(read(base) == null, "missing forecast clears only the exact own JSON");

            seed(context, oneHour(now, 71), now, "55.70000,37.50000");
            WeatherSharing.update(context, now, () -> true);
            String hourly = remember(base, own);
            require(new JSONObject(hourly).getString("lowTemp").isEmpty(), "partial day does not invent an extreme");
            WeatherSharing.update(context, (Math.floorDiv(now, HourClock.HOUR) + 1) * HourClock.HOUR, () -> true);
            require(read(base) == null, "expiry clears owned data instead of relabelling it as a new hour");

            seed(context, oneHour(now, 999), now, "55.70000,37.50000");
            missing(context, now, "unknown_condition");
            seed(context, oneHour(now, 71), now, "68.97000,33.08000");
            // Northern winter: no pair of solar events, no fake 06:00/18:00.
            long winter = Instant.parse("2026-12-04T10:00:00Z").toEpochMilli();
            seed(context, oneHour(winter, 71), winter, "68.97000,33.08000");
            missing(context, winter, "no_solar_pair");

            conditions();
            ranges(context);
            hmc(context);
            yandex(context);
            configure(context, "openmeteo");
            seed(context, oneHour(now, 71), now, "55.70000,37.50000");
            Context denied = new ContextWrapper(context) {
                @Override public int checkSelfPermission(String name) {
                    return WeatherSharing.PERMISSION.equals(name) ? PackageManager.PERMISSION_DENIED : super.checkSelfPermission(name);
                }
            };
            WeatherSharing.update(denied, now, () -> true);
            require("permission_required".equals(WeatherSharing.status(context).getString("state", "")), "missing permission is isolated from widget");
            require(read(base) == null, "missing permission makes no write");

            WeatherSharing.status(context).edit().remove("published_fingerprint").commit();
            WeatherSharing.update(context, now, () -> {
                WeatherConfig.settings(context).edit().putString("source", "hmc").commit();
                return true;
            });
            require(read(base) == null, "configuration changed during work discards old source");
            return "PASS: always-on publication ignores legacy disabled preference; eight typed fields, app-UID Settings publication/readback, Chinese mapping, Unicode, local 3D solar clocks, "
                    + "full-day/DST ranges, HMC 08/20 boundaries, Yandex now fallback, no minute timestamp refresh, expiry, "
                    + "unknown/polar rejection, foreign-writer preservation, permission/config guards; zero HTTP";
        } finally {
            TimeZone.setDefault(saved);
            String current = read(base);
            if (current == null || own.contains(current)) Settings.Global.putString(base.getContentResolver(), WeatherSharing.KEY, original);
            for (String name : new String[]{"settings", "weather_sharing", "forecast_hmc", "forecast_openmeteo", "forecast_yandex"})
                context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private static Context isolated(Context base) {
        return new ContextWrapper(base) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return base.getSharedPreferences("sharing_test_" + name, mode);
            }
        };
    }

    private static void configure(Context context, String source) {
        // A disabled preference from the earlier prototype must never suppress the built-in feature.
        WeatherConfig.settings(context).edit().clear().putString("source", source).putBoolean("share_weather", false).commit();
        WeatherSharing.status(context).edit().clear().commit();
    }

    private static void seed(Context context, String json, long now, String target) {
        WeatherConfig config = WeatherConfig.read(context);
        config.source.provider.cache(context).edit().clear().putString("forecast", json).putString("config_key", config.key)
                .putString("target", target).putString("city", "Тест").putLong("fetched_at", now - 1000).commit();
    }

    private static String openMeteo(long now, boolean full, int condition) throws Exception {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        long start = full ? date.atStartOfDay(zone).toInstant().toEpochMilli() : now;
        start = Math.floorDiv(start, HourClock.HOUR) * HourClock.HOUR;
        long end = full ? date.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli() : start + HourClock.HOUR;
        JSONArray times = new JSONArray(), temperatures = new JSONArray(), codes = new JSONArray(), days = new JSONArray();
        int i = 0;
        for (long time = start; time < end; time += HourClock.HOUR) {
            times.put(time / 1000); temperatures.put(i++ % 2 == 0 ? -8 : -3); codes.put(condition); days.put(1);
        }
        return new JSONObject().put("hourly", new JSONObject().put("time", times).put("temperature_2m", temperatures)
                .put("weather_code", codes).put("is_day", days)).toString();
    }

    private static String oneHour(long now, int condition) throws Exception { return openMeteo(now, false, condition); }

    private static void ranges(Context context) throws Exception {
        for (String zone : new String[]{"Europe/Moscow", "Europe/Berlin", "Asia/Kathmandu"}) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            for (String date : new String[]{"2026-03-29", "2026-10-25", "2026-12-04"}) {
                long now = LocalDate.parse(date).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                configure(context, "openmeteo");
                seed(context, openMeteo(now, true, 71), now, "55.70000,37.50000");
                DailyRange range = WeatherSource.OPEN_METEO.provider.dailyRange(context, WeatherConfig.read(context), now);
                require(range.low.equals("-8") && range.high.equals("-3"), "complete civil day range in " + zone + "/" + date);
            }
        }
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"));
    }

    private static void hmc(Context context) throws Exception {
        LocalDate date = LocalDate.of(2026, 12, 4);
        StringBuilder xml = new StringBuilder("<rss><channel>");
        JSONObject conditions = new JSONObject();
        for (int i = 0; i < 3; i++) {
            LocalDate day = date.plusDays(i);
            xml.append("<item><title>Тест, ").append(day.format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru"))))
                    .append("</title><description>Снег. Температура ночью ").append(-8 - i)
                    .append("°, днём ").append(-3 - i).append("°</description><source>обновлён 04.12.2026 в 00:00(UTC)</source></item>");
            conditions.put(day + "n", "Снег").put(day + "d", "Ясно");
        }
        xml.append("</channel></rss>");
        configure(context, "hmc");
        for (int hour : new int[]{7, 8, 19, 20, 23}) {
            long now = date.atTime(hour, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            seed(context, xml.toString(), now, WeatherConfig.DEFAULT_STATION);
            WeatherSource.HMC.provider.cache(context).edit().putString("conditions", conditions.toString()).commit();
            JSONObject sample = new JSONObject(WeatherPublication.read(context, WeatherConfig.read(context), now).json(now));
            require(sample.getInt("temperature") == (hour < 8 ? -8 : hour < 20 ? -3 : -9), "HMC active 08/20 period");
            require(sample.getString("condition").equals(hour >= 8 && hour < 20 ? "晴" : "雪"), "HMC normalized period condition");
            require(sample.getString("lowTemp").equals("-8") && sample.getString("highTemp").equals("-3"), "HMC daily extremes stay on one date");
        }
        long now = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        seed(context, xml.toString(), now, WeatherConfig.DEFAULT_STATION);
        conditions.put(date + "d", "Облачно, осадки");
        WeatherSource.HMC.provider.cache(context).edit().putString("conditions", conditions.toString()).commit();
        require(WeatherSource.HMC.provider.cards(context, WeatherConfig.read(context), now).first.condition
                == WeatherCondition.RAIN, "HMC generic precipitation normalizes to rain");
        JSONObject precipitation = new JSONObject(WeatherPublication.read(context, WeatherConfig.read(context), now).json(now));
        require(precipitation.getString("condition").equals("雨") && precipitation.getInt("temperature") == -3,
                "HMC generic precipitation publishes a complete rain JSON");
    }

    private static void yandex(Context context) throws Exception {
        long now = System.currentTimeMillis();
        long start = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        JSONArray hours = new JSONArray();
        long current = Math.floorDiv(now, HourClock.HOUR) * HourClock.HOUR;
        for (int i = 0; i < 24; i++) {
            long time = start + i * HourClock.HOUR;
            if (time == current) continue; // Only now observation covers this hour; daily forecast is incomplete.
            hours.put(new JSONObject().put("time", Instant.ofEpochMilli(time).atOffset(ZoneOffset.UTC).toString())
                    .put("temperature", -3).put("condition", "CLEAR").put("icon", "skc_d"));
        }
        JSONObject observation = new JSONObject().put("temperature", -5).put("condition", "LIGHT_SNOW").put("icon", "ovc_-sn");
        JSONObject json = new JSONObject().put("data", new JSONObject().put("serverTime", Instant.ofEpochMilli(now).atOffset(ZoneOffset.UTC).toString())
                .put("weatherByPoint", new JSONObject().put("now", observation).put("forecast", new JSONObject()
                        .put("days", new JSONArray().put(new JSONObject().put("hours", hours))))));
        configure(context, "yandex");
        seed(context, json.toString(), now, "55.70000,37.50000");
        JSONObject sample = new JSONObject(WeatherPublication.read(context, WeatherConfig.read(context), now).json(now));
        require(sample.getInt("temperature") == -5 && sample.getString("condition").equals("小雪"), "current Yandex now observation");
        require(sample.getString("lowTemp").isEmpty() && sample.getString("highTemp").isEmpty(), "now does not invent a missing forecast hour in daily extremes");
    }

    private static void conditions() {
        for (WeatherCondition condition : WeatherCondition.values()) {
            String mapped = WeatherPublication.condition(condition);
            require(condition == WeatherCondition.UNKNOWN
                    ? mapped == null : mapped != null && !mapped.isEmpty(), "complete normalized condition mapping");
        }
        require("雨".equals(WeatherPublication.condition(WeatherCondition.fromHmc("Облачно, осадки"))),
                "generic precipitation maps to OEM rain");
    }

    private static void missing(Context context, long now, String reason) throws Exception {
        try {
            WeatherPublication.read(context, WeatherConfig.read(context), now);
            throw new AssertionError("Expected no publication: " + reason);
        } catch (WeatherPublication.Missing expected) { require(expected.reason.equals(reason), reason); }
    }

    private static String read(Context context) { return Settings.Global.getString(context.getContentResolver(), WeatherSharing.KEY); }
    private static String remember(Context context, Set<String> own) { String value = read(context); if (value != null) own.add(value); return value; }
    private static String format(Instant instant) { return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault()).format(instant); }
    private static void require(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
}
