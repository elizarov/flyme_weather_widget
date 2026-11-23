package me.elizarov.weather;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;

import java.time.LocalDate;
import java.time.ZoneId;

/** Real selection/calculation paths with isolated preferences and no vehicle writes or HTTP. */
final class SunTimeLocationChecks {
    static String run(Instrumentation test) {
        Context base = test.getTargetContext();
        Context context = isolated(base, false);
        Context noGps = isolated(base, true);
        SharedPreferences settings = WeatherConfig.settings(context);
        SharedPreferences stations = context.getSharedPreferences("weather_stations", Context.MODE_PRIVATE);
        try {
            settings.edit().clear().putBoolean("automatic", false).commit();
            Location location = LocationPolicy.recentLocation(base);
            SolarTimesChecks.require(location != null, "fresh GPS available for automatic/manual comparison");
            LocationPolicy.Coordinates city = StationCoordinates.cached(context, WeatherConfig.DEFAULT_STATION);
            SolarTimes expectedCity = SolarTimes.calculate(LocalDate.now(), ZoneId.systemDefault(), city.latitude, city.longitude);
            SunTimeSync.update(context, () -> true);
            check(context, expectedCity.packed(), "configured");

            settings.edit().putBoolean("automatic", true).commit();
            SolarTimesChecks.require(SunTimeSync.summary(context).contains("ожидание"), "old manual result hidden after toggle");
            SunTimeSync.update(context, () -> true);
            SolarTimes expectedGps = SolarTimes.calculate(LocalDate.now(), ZoneId.systemDefault(),
                    location.getLatitude(), location.getLongitude());
            check(context, expectedGps.packed(), "location");

            // Same automatic setting, but Android provides no GPS service/data.
            SunTimeSync.update(noGps, () -> true);
            check(noGps, expectedCity.packed(), "configured");

            settings.edit().putBoolean("automatic", false).putString("city_path", "fixture/moscow").commit();
            stations.edit().clear().putString("resolved_path", "fixture/moscow")
                    .putString("resolved_station", WeatherConfig.DEFAULT_STATION).commit();
            SunTimeSync.update(context, () -> true);
            check(context, expectedCity.packed(), "configured");
            settings.edit().putString("city_path", "fixture/not-resolved").commit();
            SolarTimesChecks.require(SunTimeSync.selectedPoint(context, WeatherConfig.read(context)).coordinates == null,
                    "unknown selected city does not reuse the previous city or invent a Moscow fallback");

            settings.edit().putString("city_path", "").putBoolean("automatic", false).commit();
            long checked = SunTimeSync.status(context).getLong("checked_at", 0);
            SunTimeSync.update(context, () -> {
                settings.edit().putBoolean("automatic", true).commit();
                return true;
            });
            SolarTimesChecks.require(SunTimeSync.status(context).getLong("checked_at", 0) == checked,
                    "an obsolete calculation is discarded when the mode changes while working");
            return "PASS: manual city ignores GPS, automatic uses GPS, absent GPS uses fallback city, city changes invalidate old result, obsolete work discarded; zero HTTP and zero vehicle writes";
        } finally {
            settings.edit().clear().commit();
            stations.edit().clear().commit();
            SunTimeSync.status(context).edit().clear().commit();
        }
    }

    static Context withoutGps(Context base) {
        return new ContextWrapper(base) {
            @Override public Object getSystemService(String name) {
                return Context.LOCATION_SERVICE.equals(name) ? null : super.getSystemService(name);
            }
        };
    }

    private static Context isolated(Context base, boolean noGps) {
        return new ContextWrapper(noGps ? withoutGps(base) : base) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return base.getSharedPreferences("solar_selection_test_" + name, mode);
            }
            @Override public int checkSelfPermission(String name) {
                return CarSunTime.PERMISSION.equals(name) ? PackageManager.PERMISSION_DENIED : super.checkSelfPermission(name);
            }
        };
    }

    private static void check(Context context, int expected, String mode) {
        SharedPreferences p = SunTimeSync.status(context);
        SolarTimesChecks.require(p.getInt("value", -1) == expected, "selected point determines sunrise/sunset");
        SolarTimesChecks.require(mode.equals(p.getString("place_mode", "")), "selected coordinate source is " + mode);
        SolarTimesChecks.require("permission_required".equals(p.getString("state", "")), "calculation completes without vehicle writes");
    }
}
