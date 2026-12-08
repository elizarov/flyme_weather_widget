package me.elizarov.weather;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Eight-field OEM contract. Local Android solar clocks deliberately match the OEM 3D consumer. */
final class WeatherPublication {
    private static final DateTimeFormatter SOLAR = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
    final JSONObject body;
    final long fetchedAt, validUntil;
    final long validFrom;
    final ZoneId zone;
    final java.time.LocalDate date;
    final String fingerprint;

    static final class Missing extends Exception {
        final String reason;
        Missing(String reason) { super(reason); this.reason = reason; }
    }

    private WeatherPublication(JSONObject body, long fetchedAt, long validFrom, long validUntil,
                               WeatherConfig config, ZoneId zone) {
        this.body = body;
        this.fetchedAt = fetchedAt;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.zone = zone;
        this.date = java.time.LocalDateTime.parse(body.optString("sunrise"), SOLAR).toLocalDate();
        // No API key, location history or source timestamp is put into the public JSON.
        fingerprint = config.source.provider.id + "|" + config.key + "|" + zone.getId()
                + "|" + validFrom + "|" + fetchedAt + "|" + body;
    }

    static WeatherPublication read(Context context, WeatherConfig config, long now) throws Exception {
        ForecastProvider<?> provider = config.source.provider;
        SharedPreferences cache = provider.cache(context);
        long fetched = provider.lastUpdate(cache, config);
        if (fetched <= 0) throw new Missing("no_forecast");
        WeatherCards cards = provider.cards(context, config, now);
        WeatherCards.Card current = cards.first;
        if (current.temperature == null || current.validFrom > now || now >= current.validUntil)
            throw new Missing("no_forecast");
        String condition = condition(current.condition);
        if (condition == null) throw new Missing("unknown_condition");
        LocationPolicy.Coordinates point = provider.sharingPoint(context, cache);
        if (point == null) throw new Missing("no_coordinates");
        ZoneId zone = ZoneId.systemDefault();
        SolarTimes solar = SolarTimes.calculate(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),
                zone, point.latitude, point.longitude);
        if (solar.sunrise == null || solar.sunset == null || !solar.sunrise.isBefore(solar.sunset))
            throw new Missing("no_solar_pair");
        DailyRange range = provider.dailyRange(context, config, now);
        JSONObject body = new JSONObject().put("condition", condition).put("temperature", current.temperature)
                .put("sunrise", SOLAR.withZone(zone).format(solar.sunrise))
                .put("sunset", SOLAR.withZone(zone).format(solar.sunset))
                .put("lowTemp", range.low).put("highTemp", range.high).put("area", cards.city);
        return new WeatherPublication(body, fetched, current.validFrom, current.validUntil, config, zone);
    }

    String json(long writtenAt) throws Exception {
        return new JSONObject(body.toString()).put("time", writtenAt).toString();
    }

    boolean currentAt(long now) {
        return zone.equals(ZoneId.systemDefault()) && validFrom <= now && now < validUntil
                && date.equals(Instant.ofEpochMilli(now).atZone(zone).toLocalDate());
    }

    static String condition(WeatherCondition condition) {
        return switch (condition) {
            case CLEAR -> "晴";
            case PARTLY_CLOUDY -> "少云";
            case CLOUDY -> "多云";
            case OVERCAST -> "阴";
            case FOG -> "雾";
            case FREEZING_FOG -> "冻雾";
            case HAZE -> "霾";
            case DUST -> "浮尘";
            case DUSTSTORM -> "沙尘暴";
            case FREEZING_RAIN -> "冻雨";
            case ICE_PELLETS -> "冰粒";
            case LIGHT_RAIN -> "小雨";
            case RAIN -> "雨";
            case HEAVY_RAIN -> "暴雨";
            case THUNDERSTORM -> "雷暴";
            case THUNDERSTORM_RAIN -> "雷阵雨";
            case THUNDERSTORM_HAIL -> "雷阵雨伴有冰雹";
            case SLEET -> "雨夹雪";
            case HAIL -> "冰雹";
            case LIGHT_SNOW -> "小雪";
            case SNOW -> "雪";
            case SNOWFALL -> "大雪";
            case PRECIPITATION, UNKNOWN -> null;
        };
    }
}
