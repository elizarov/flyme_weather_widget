package me.elizarov.weather;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;

import java.time.ZoneId;
import java.util.function.BooleanSupplier;

/** Event-driven publication to OEM screens. Never observes the shared key or fights another writer. */
final class WeatherSharing {
    static final String KEY = "time_condition_temperature";
    static final String PERMISSION = "android.permission.WRITE_SECURE_SETTINGS";
    static final int JOB = 4821;

    static SharedPreferences status(Context context) {
        return context.getSharedPreferences("weather_sharing", Context.MODE_PRIVATE);
    }

    static boolean permitted(Context context) {
        return context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean needsPoint(Context context, WeatherConfig config) {
        SharedPreferences cache = config.source.provider.cache(context);
        return permitted(context) && config.source.provider.matches(cache, config)
                && cache.getString("target", "").matches("[0-9]{5}")
                && config.source.provider.sharingPoint(context, cache) == null;
    }

    static void configurationChanged(Context context) {
        context.getSystemService(JobScheduler.class).cancel(JOB);
        status(context).edit().remove("checked_key").remove("published_fingerprint").apply();
        schedule(context);
    }

    private static String requestKey(Context context, long now) {
        WeatherConfig config = WeatherConfig.read(context);
        SharedPreferences cache = config.source.provider.cache(context);
        LocationPolicy.Coordinates point = config.source.provider.sharingPoint(context, cache);
        return config.source.provider.id + "|" + config.key + "|"
                + ZoneId.systemDefault().getId() + "|" + Math.floorDiv(now, HourClock.HOUR) + "|"
                + HourClock.start(now) + "|" + cache.getLong("fetched_at", 0) + "|" + permitted(context)
                + "|" + (point == null ? "" : point.latitude + "," + point.longitude);
    }

    static void schedule(Context context) {
        SharedPreferences state = status(context);
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (requestKey(context, System.currentTimeMillis()).equals(state.getString("checked_key", ""))
                && jobs.getPendingJob(JOB) != null) return;
        arm(context, 0);
    }

    private static void arm(Context context, long delay) {
        context.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(JOB,
                new ComponentName(context, WeatherSharingService.class)).setMinimumLatency(delay).setPersisted(true).build());
    }

    static void scheduleNext(Context context) {
        long now = System.currentTimeMillis();
        long nextUtcHour = (Math.floorDiv(now, HourClock.HOUR) + 1) * HourClock.HOUR;
        long midnight = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
                .plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        arm(context, Math.max(1000, Math.min(Math.min(nextUtcHour, HourClock.next(now)), midnight) - now));
    }

    static void update(Context context, long now, BooleanSupplier active) {
        WeatherConfig config = WeatherConfig.read(context);
        SharedPreferences state = status(context);
        String checked = requestKey(context, now);
        BooleanSupplier current = () -> active.getAsBoolean() && config.isCurrent(context);
        String outcome = "unavailable";
        try {
            if (!current.getAsBoolean()) return;
            if (!permitted(context)) {
                outcome = "permission_required";
            } else {
                WeatherPublication publication = WeatherPublication.read(context, config, now);
                if (!current.getAsBoolean()) return;
                if (publication.fingerprint.equals(state.getString("published_fingerprint", ""))) {
                    // This includes another writer replacing our value: wait for our next genuine event.
                    outcome = state.getString("last_json", "").equals(
                            Settings.Global.getString(context.getContentResolver(), KEY)) ? "unchanged" : "overwritten";
                } else {
                    long writtenAt = System.currentTimeMillis();
                    if (!publication.currentAt(writtenAt)) return;
                    String json = publication.json(writtenAt);
                    String previousOwn = state.getString("last_json", null);
                    // Write-ahead ownership survives process loss immediately after a Settings write.
                    state.edit().putString("last_json", json).commit();
                    boolean written = false;
                    try {
                        if (!current.getAsBoolean() || publication.fetchedAt != config.source.provider
                                .lastUpdate(config.source.provider.cache(context), config)) return;
                        written = Settings.Global.putString(context.getContentResolver(), KEY, json);
                    } finally {
                        if (!written) state.edit().putString("last_json", previousOwn).commit();
                    }
                    if (written) {
                        state.edit().putString("published_fingerprint", publication.fingerprint)
                                .putLong("published_at", writtenAt).putLong("valid_until", publication.validUntil).commit();
                        outcome = json.equals(Settings.Global.getString(context.getContentResolver(), KEY))
                                ? "published" : "overwritten";
                    } else outcome = "write_failed";
                }
            }
        } catch (WeatherPublication.Missing missing) {
            outcome = missing.reason;
            if (current.getAsBoolean()) {
                try { clearOwn(context, current); }
                catch (SecurityException denied) { outcome = "permission_required"; }
                catch (Exception error) { outcome = "unavailable"; }
            }
        } catch (SecurityException denied) {
            outcome = "permission_required";
        } catch (Exception error) {
            outcome = "unavailable";
        }
        if (current.getAsBoolean()) state.edit().putString("state", outcome).putString("checked_key", checked).commit();
    }

    private static void clearOwn(Context context, BooleanSupplier current) {
        SharedPreferences state = status(context);
        String own = state.getString("last_json", null);
        if (own == null || !current.getAsBoolean() || !permitted(context)) return;
        String actual = Settings.Global.getString(context.getContentResolver(), KEY);
        if (own.equals(actual) && current.getAsBoolean()
                && own.equals(Settings.Global.getString(context.getContentResolver(), KEY))) {
            // Settings has no compare-and-set API. Never clear a value known to be another writer's.
            if (!Settings.Global.putString(context.getContentResolver(), KEY, null)) return;
        }
        state.edit().remove("last_json").remove("published_fingerprint").commit();
    }

}
