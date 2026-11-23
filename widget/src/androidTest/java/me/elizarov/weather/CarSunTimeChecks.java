package me.elizarov.weather;

import android.app.Instrumentation;
import android.app.job.JobScheduler;
import android.car.Car;
import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.SystemClock;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Emulator-only integration with the original BusinessService and CarNightService. */
final class CarSunTimeChecks {
    static String run(Instrumentation test) throws Exception {
        Context context = test.getTargetContext();
        SolarTimesChecks.require("1".equals(property("ro.kernel.qemu")), "integration test is emulator-only");
        SharedPreferences settings = WeatherConfig.settings(context);
        java.util.Map<String, ?> saved = settings.getAll();
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        jobs.cancel(SunTimeSync.JOB);
        try {
            // A bundled city point keeps this test independent of HTTP and existing user settings.
            settings.edit().putBoolean("automatic", false).putString("city_path", "")
                    .putString("city_name", "Москва").commit();
            return runConfigured(context);
        } finally {
            jobs.cancel(SunTimeSync.JOB);
            SharedPreferences.Editor restore = settings.edit().clear();
            for (var entry : saved.entrySet()) {
                Object value = entry.getValue();
                if (value instanceof String) restore.putString(entry.getKey(), (String) value);
                else if (value instanceof Boolean) restore.putBoolean(entry.getKey(), (Boolean) value);
                else if (value instanceof Integer) restore.putInt(entry.getKey(), (Integer) value);
            }
            restore.commit();
            SunTimeSync.configurationChanged(context);
        }
    }

    private static String runConfigured(Context context) throws Exception {
        SolarTimesChecks.require("1".equals(property("ro.kernel.qemu")), "integration test is emulator-only");
        SolarTimesChecks.require(context.checkSelfPermission(CarSunTime.PERMISSION) == PackageManager.PERMISSION_GRANTED,
                "real priv-app vendor permission, without adopted shell identity");
        Location location = LocationPolicy.recentLocation(context);
        SolarTimesChecks.require(location != null, "recent emulator GPS location available");
        LocationPolicy.Coordinates city = SunTimeSync.selectedPoint(context, WeatherConfig.read(context)).coordinates;
        SolarTimes expected = SolarTimes.calculate(LocalDate.now(), ZoneId.systemDefault(), city.latitude, city.longitude);
        SunTimeSync.update(context, () -> true);
        SolarTimesChecks.require("published".equals(SunTimeSync.status(context).getString("state", "")),
                "widget's own UID published SUN_TIME: " + SunTimeSync.status(context).getAll());
        CompletableFuture<Car> ready = new CompletableFuture<>();
        Car car = Car.createCar(context, null, 0, (connected, available) -> {
            if (available) ready.complete(connected);
        });
        try {
            CarPropertyManager manager = (CarPropertyManager) ready.get(3, TimeUnit.SECONDS).getCarManager(Car.PROPERTY_SERVICE);
            SolarTimesChecks.require(manager.getIntProperty(CarSunTime.PROPERTY, 0) == expected.packed(), "VHAL readback matches calculation");
            WeatherConfig.settings(context).edit().putBoolean("automatic", true).commit();
            SunTimeSync.update(context, () -> true);
            SolarTimes gps = SolarTimes.calculate(LocalDate.now(), ZoneId.systemDefault(),
                    location.getLatitude(), location.getLongitude());
            SolarTimesChecks.require(manager.getIntProperty(CarSunTime.PROPERTY, 0) == gps.packed(),
                    "automatic location publishes GPS-based solar times");
            SunTimeSync.update(SunTimeLocationChecks.withoutGps(context), () -> true);
            SolarTimesChecks.require(manager.getIntProperty(CarSunTime.PROPERTY, 0) == expected.packed(),
                    "automatic location without GPS publishes fallback-city solar times");
            WeatherConfig.settings(context).edit().putBoolean("automatic", false).commit();
            SunTimeSync.update(context, () -> true);
            SolarTimesChecks.require(manager.getIntProperty(CarSunTime.PROPERTY, 0) == expected.packed(),
                    "manual selection publishes city-based solar times despite available GPS");
            int mode = manager.getIntProperty(557871630, 0);
            int minute = LocalTime.now().getHour() * 60 + LocalTime.now().getMinute();
            SolarTimesChecks.require(minute > 0 && minute < 1439, "run boundary checks away from midnight");
            try {
                manager.setProperty(Integer.class, 557871630, 0, 1);
                waitForNight(context, true);
                manager.setProperty(Integer.class, 557871630, 0, 4);
                // Exercise the production service's interval comparison without changing system time.
                CarSunTime.publish(context, pack(minute - 1, minute + 1), () -> true);
                waitForNight(context, false);
                int rise = minute > 3 ? 1 : 10;
                CarSunTime.publish(context, pack(rise, rise + 1), () -> true);
                waitForNight(context, true);
            } finally {
                CarSunTime.publish(context, expected.packed(), () -> true);
                manager.setProperty(Integer.class, 557871630, 0, mode);
            }
            JobScheduler jobs = context.getSystemService(JobScheduler.class);
            jobs.cancel(SunTimeSync.JOB);
            SunTimeSync.status(context).edit().remove("checked_key").commit();
            SunTimeSync.schedule(context);
            var pending = jobs.getPendingJob(SunTimeSync.JOB);
            SolarTimesChecks.require(pending == null || pending.getRequiredNetwork() == null,
                    "solar job has no network requirement");
            long until = SystemClock.elapsedRealtime() + 8000;
            while (SunTimeSync.status(context).getString("checked_key", "").isEmpty()) {
                SolarTimesChecks.require(SystemClock.elapsedRealtime() < until, "background solar JobService completes");
                Thread.sleep(100);
            }
            SolarTimesChecks.require("published".equals(SunTimeSync.status(context).getString("state", "")),
                    "offline background job confirms publication");
            return "PASS: automatic GPS/manual city/no-GPS fallback SUN_TIME, priv-app SUN_TIME=" + expected.packed() + ", original OEM Auto changed day -> night, actual solar value and original mode restored, offline background JobService completed; no forecast request";
        } finally {
            if (car != null) car.disconnect();
        }
    }

    private static int pack(int rise, int set) {
        return rise / 60 * 1000000 + rise % 60 * 10000 + set / 60 * 100 + set % 60;
    }

    private static void waitForNight(Context context, boolean expected) throws Exception {
        long until = SystemClock.elapsedRealtime() + 8000;
        while (((context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES) != expected) {
            SolarTimesChecks.require(SystemClock.elapsedRealtime() < until, "OEM automatic night mode becomes " + expected);
            Thread.sleep(100);
        }
    }

    private static String property(String name) throws Exception {
        return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, name);
    }
}
