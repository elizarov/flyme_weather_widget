package me.elizarov.weather;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.SystemClock;
import android.provider.Settings;

import me.elizarov.weather.hmc.catalog.HmcLocationCatalog;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Solar calculation is local; only a missing configured-city point needs a network lookup. */
final class SunTimeSync {
    static final int JOB = 4820;
    private static final long RECHECK_MILLIS = 15 * 60000;

    static SharedPreferences status(Context context) {
        return context.getSharedPreferences("sun_time", Context.MODE_PRIVATE);
    }

    static void configurationChanged(Context context) {
        context.getSystemService(JobScheduler.class).cancel(JOB);
        status(context).edit().clear().commit();
        schedule(context);
    }

    static void schedule(Context context) {
        WeatherConfig config = WeatherConfig.read(context);
        Point point = selectedPoint(context, config);
        SharedPreferences p = status(context);
        long elapsed = SystemClock.elapsedRealtime();
        if (key(context, config, point).equals(p.getString("checked_key", ""))
                && elapsed >= p.getLong("checked_elapsed", -RECHECK_MILLIS)
                && elapsed - p.getLong("checked_elapsed", -RECHECK_MILLIS) < RECHECK_MILLIS) return;
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        JobInfo pending = jobs.getPendingJob(JOB);
        boolean needsNetwork = point.coordinates == null;
        if (pending != null) {
            if ((pending.getRequiredNetwork() != null) == needsNetwork) return;
            // Fresh GPS can replace a city lookup that is waiting for a network.
            jobs.cancel(JOB);
        }
        JobInfo.Builder job = new JobInfo.Builder(JOB, new ComponentName(context, SunTimeUpdateService.class))
                .setMinimumLatency(0);
        if (needsNetwork) job.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
        jobs.schedule(job.build());
    }

    static final class Point {
        final LocationPolicy.Coordinates coordinates;
        final boolean deviceLocation;

        Point(LocationPolicy.Coordinates coordinates, boolean deviceLocation) {
            this.coordinates = coordinates;
            this.deviceLocation = deviceLocation;
        }
    }

    static Point selectedPoint(Context context, WeatherConfig config) {
        Location location = config.automatic ? LocationPolicy.recentLocation(context) : null;
        if (location != null) return new Point(new LocationPolicy.Coordinates(
                location.getLatitude(), location.getLongitude()), true);
        return new Point(StationCoordinates.cached(context, HmcLocationCatalog.cachedStation(context, config)), false);
    }

    private static String selectionKey(WeatherConfig config) {
        return config.automatic + "|" + config.cityPath;
    }

    private static boolean isCurrent(Context context, WeatherConfig config) {
        return selectionKey(config).equals(selectionKey(WeatherConfig.read(context)));
    }

    private static String key(Context context, WeatherConfig config, Point point) {
        String coordinates = "no_city_coordinates";
        if (point.coordinates != null) {
            LocationPolicy.Coordinates grid = LocationPolicy.rounded(
                    point.coordinates.latitude, point.coordinates.longitude);
            coordinates = String.format(Locale.ROOT, "%.5f,%.5f", grid.latitude, grid.longitude);
        }
        return LocalDate.now() + "|" + ZoneId.systemDefault().getId() + "|"
                + Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0) + "|"
                + selectionKey(config) + "|" + point.deviceLocation + "|" + coordinates;
    }

    static void update(Context context, BooleanSupplier active) {
        SharedPreferences.Editor result = status(context).edit();
        WeatherConfig config = WeatherConfig.read(context);
        Point point = selectedPoint(context, config);
        LocalDate date = LocalDate.now();
        ZoneId zone = ZoneId.systemDefault();
        result.putString("date", date.toString()).putString("timezone", zone.getId())
                .putLong("checked_at", System.currentTimeMillis()).remove("sunrise").remove("sunset").remove("value");
        String state;
        String failureState = "no_city_coordinates";
        try {
            if (!active.getAsBoolean() || !isCurrent(context, config)) return;
            if (point.coordinates == null) {
                // This branch runs in a network-constrained job. Existing city points remain usable offline.
                String station = HmcLocationCatalog.cachedStation(context, config);
                if (station.isEmpty()) station = HmcLocationCatalog.fallbackStation(context, config);
                point = new Point(StationCoordinates.get(context, station), false);
            }
            failureState = "unavailable";
            result.putString("place_mode", point.deviceLocation ? "location" : "configured")
                    .putString("selection_key", selectionKey(config));
            SolarTimes times = SolarTimes.calculate(date, zone, point.coordinates.latitude, point.coordinates.longitude);
            if (times.state != SolarTimes.State.NORMAL) {
                // The OEM interval cannot express polar day or daylight spanning midnight.
                // Never send invented hours or out-of-range sentinels to the vehicle.
                state = times.state.name().toLowerCase(Locale.ROOT);
            } else {
                result.putString("sunrise", clock(times.sunriseMinute)).putString("sunset", clock(times.sunsetMinute))
                        .putInt("value", times.packed());
                if (context.checkSelfPermission(CarSunTime.PERMISSION) != PackageManager.PERMISSION_GRANTED) {
                    state = "permission_required";
                } else if (!date.equals(LocalDate.now()) || !zone.equals(ZoneId.systemDefault())) {
                    state = "time_changed";
                } else {
                    CarSunTime.publish(context, times.packed(), () -> active.getAsBoolean()
                            && isCurrent(context, config)
                            && date.equals(LocalDate.now()) && zone.equals(ZoneId.systemDefault()));
                    result.putLong("published_at", System.currentTimeMillis());
                    state = "published";
                }
            }
            result.remove("error");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception | LinkageError error) {
            state = failureState;
            result.putString("error", error.getClass().getSimpleName());
        }
        if (active.getAsBoolean() && isCurrent(context, config)) result.putString("state", state)
                .putString("selection_key", selectionKey(config)).putString("checked_key", key(context, config, point))
                .putLong("checked_elapsed", SystemClock.elapsedRealtime()).commit();
    }

    private static String clock(int minute) {
        return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    static String summary(Context context) {
        SharedPreferences p = status(context);
        if (!selectionKey(WeatherConfig.read(context)).equals(p.getString("selection_key", "")))
            return "Автотема: ожидание расчёта";
        String times = p.contains("sunrise") && p.contains("sunset")
                ? "Автотема: восход " + p.getString("sunrise", "—") + ", закат " + p.getString("sunset", "—")
                : null;
        String notice;
        switch (p.getString("state", "")) {
            case "published":
                return times == null ? "Автотема: ожидание расчёта" : times;
            case "no_location":
            case "no_city_coordinates": notice = "Координаты выбранного города недоступны — нужна сеть"; break;
            case "permission_required": notice = "Для передачи нужен системный доступ к автомобилю"; break;
            case "polar_day": notice = "Полярный день — передача времени недоступна"; break;
            case "polar_night": notice = "Полярная ночь — передача времени недоступна"; break;
            case "unrepresentable": notice = "Интервал не поддерживается системой"; break;
            case "unavailable": notice = "Автомобильный сервис недоступен"; break;
            default: notice = "Ожидание расчёта";
        }
        return times == null ? "Автотема: " + notice : times + "\n" + notice;
    }
}
