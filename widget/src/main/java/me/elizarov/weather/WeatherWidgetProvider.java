package me.elizarov.weather;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;

public final class WeatherWidgetProvider extends AppWidgetProvider {
    private static final String TICK = "me.elizarov.weather.UPDATE_MINUTE";

    private static BroadcastReceiver paletteReceiver;

    private static synchronized void observeColor(Context context) {
        if (paletteReceiver != null) return;
        Context app = context.getApplicationContext();
        paletteReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                AppWidgetManager manager = AppWidgetManager.getInstance(app);
                int[] ids = manager.getAppWidgetIds(new ComponentName(app, WeatherWidgetProvider.class));
                if (ids.length > 0) redraw(app, manager, ids, System.currentTimeMillis());
            }
        };
        // Flyme sends an implicit broadcast after writing the new foreground color.
        app.registerReceiver(paletteReceiver, new IntentFilter("action_aicy_color_change"));
    }

    private static synchronized void stopObservingColor(Context context) {
        if (paletteReceiver == null) return;
        context.getApplicationContext().unregisterReceiver(paletteReceiver);
        paletteReceiver = null;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (WeatherRepository.REFRESH.equals(intent.getAction()))
            WeatherRepository.schedule(context);
        // Widget lifecycle, time/date/locale changes, and our explicit minute alarm.
        refresh(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refresh(context);
    }

    @Override
    public void onDisabled(Context context) {
        stopObservingColor(context);
        ((AlarmManager) context.getSystemService(Context.ALARM_SERVICE)).cancel(tickIntent(context));
        if (!WeatherSharing.permitted(context))
            context.getSystemService(android.app.job.JobScheduler.class).cancel(WeatherRepository.JOB);
        WeatherSharing.schedule(context);
        context.getSystemService(android.app.job.JobScheduler.class).cancel(SunTimeSync.JOB);
    }

    private static PendingIntent tickIntent(Context context) {
        return PendingIntent.getBroadcast(context, 0,
                new Intent(context, WeatherWidgetProvider.class).setAction(TICK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void refresh(Context context) {
        WeatherSharing.schedule(context);
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, WeatherWidgetProvider.class));
        if (ids.length == 0) return;
        observeColor(context);
        SunTimeSync.schedule(context);
        long now = System.currentTimeMillis();
        redraw(context, manager, ids, now);
        // RTC (not RTC_WAKEUP): do not wake a sleeping car solely to update a clock.
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        alarms.setExact(AlarmManager.RTC, (now / 60000 + 1) * 60000, tickIntent(context));
        WeatherRepository.schedule(context);
    }

    private static void redraw(Context context, AppWidgetManager manager, int[] ids, long now) {
        manager.updateAppWidget(ids, WidgetRenderer.views(context, now, WidgetRenderer.lightText(context)));
    }
}
