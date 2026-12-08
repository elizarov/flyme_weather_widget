package me.elizarov.weather;

import android.app.Instrumentation;
import android.os.Bundle;

/**
 * Offline instrumented checks use isolated preferences and never need an API key.
 */
public final class WidgetSmoke extends Instrumentation {
    private Bundle arguments;

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        arguments = args == null ? new Bundle() : args;
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            String message;
            if ("true".equals(arguments.getString("conditions"))) {
                WeatherConditionChecks.run();
                me.elizarov.weather.yandex.YandexForecastChecks.run(getTargetContext());
                Object[][] samples = {
                        {WeatherCondition.fromYandex("OVERCAST", "FOG"), "雾"},
                        {WeatherCondition.fromYandex("CLEAR", "TORNADO"), "晴"},
                        {WeatherCondition.fromYandex("THUNDERSTORM_WITH_HAIL"), "雷阵雨伴有冰雹"},
                        {WeatherCondition.fromYandex("OVERCAST", "ICE_PELLETS"), "冰粒"},
                        {WeatherCondition.fromYandex("OVERCAST", "DUSTSTORM"), "沙尘暴"},
                        {WeatherCondition.fromWmo(48), "冻雾"},
                        {WeatherCondition.fromWmo(66), "冻雨"},
                        {WeatherCondition.fromHmc("Небольшой снег"), "小雪"},
                        {WeatherCondition.fromHmc("Сильный снег"), "大雪"},
                        {WeatherCondition.fromHmc("Небольшой дождь"), "小雨"},
                        {WeatherCondition.fromHmc("Облачно, осадки"), "雨"}
                };
                for (Object[] sample : samples)
                    if (!sample[1].equals(WeatherPublication.condition((WeatherCondition) sample[0])))
                        throw new AssertionError("Provider-to-OEM condition mismatch: " + sample[0]);
                for (WeatherCondition condition : WeatherCondition.values()) {
                    if (condition == WeatherCondition.UNKNOWN) continue;
                    if (WeatherPublication.condition(condition) == null
                            || WeatherIcons.resource(getTargetContext(), condition.icon(false), false) == 0
                            || WeatherIcons.resource(getTargetContext(), condition.icon(true), true) == 0)
                        throw new AssertionError("Missing OEM condition or day/night artwork: " + condition);
                }
                message = "PASS: provider conversions, Yandex now/forecast phenomena, exact OEM condition mapping and day/night artwork; zero HTTP, no shared Settings writes";
            } else if ("true".equals(arguments.getString("sharing_live"))) {
                message = WeatherSharingChecks.live(this);
            } else if ("true".equals(arguments.getString("sharing"))) {
                message = WeatherSharingChecks.run(this);
            } else if ("true".equals(arguments.getString("passenger_windows"))) {
                message = LiveThemeChecks.placement(this);
            } else if ("true".equals(arguments.getString("live_theme"))) {
                message = LiveThemeChecks.run(this);
            } else if ("true".equals(arguments.getString("solar_location"))) {
                message = SunTimeLocationChecks.run(this);
            } else if ("true".equals(arguments.getString("solar_car"))) {
                SolarTimesChecks.run();
                message = CarSunTimeChecks.run(this);
            } else if ("true".equals(arguments.getString("solar"))) {
                SolarTimesChecks.run();
                message = "PASS: offline NOAA sunrise/sunset references, Moscow/St Petersburg/Vladivostok, local date/timezone, leap/year boundaries, polar conditions and SUN_TIME packing; zero HTTP";
            } else if (arguments.containsKey("api"))
                message = "live".equals(arguments.getString("api")) ? WeatherApiChecks.live(this) : WeatherApiChecks.local(this);
            else if ("true".equals(arguments.getString("browser")))
                message = BrowserChecks.run(this);
            else if ("true".equals(arguments.getString("cache")))
                message = CacheJobChecks.run(this);
            else if ("true".equals(arguments.getString("sources")))
                message = SourceChecks.run(this);
            else if ("true".equals(arguments.getString("settings")))
                message = SettingsChecks.run(this);
            else {
                WeatherCardChecks.run(this);
                message = "PASS: RemoteViews, identical two-card layout, OEM clock/date typography, 08:00/20:00 periods, midnight/month/year/timezone boundaries, RSS parsing/conditions, official icons, hourly persistent cache and same-hour retry guard; zero HTTP";
            }
            result.putString("stream", message);
            finish(-1, result);
        } catch (Throwable error) {
            result.putString("stream", "FAIL: " + android.util.Log.getStackTraceString(error));
            finish(1, result);
        }
    }
}
