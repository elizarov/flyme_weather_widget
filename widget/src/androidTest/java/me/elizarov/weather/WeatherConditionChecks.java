package me.elizarov.weather;

/** Pure Java conversion checks, executable on Android and the host JDK. */
public final class WeatherConditionChecks {
    private WeatherConditionChecks() {}

    public static void main(String[] args) {
        run();
        System.out.println("PASS: provider conditions, phenomena, WMO coverage, HMC intensities and priorities");
    }

    public static void run() {
        Object[][] yandex = {
                {"CLEAR", WeatherCondition.CLEAR}, {"PARTLY_CLOUDY", WeatherCondition.PARTLY_CLOUDY},
                {"CLOUDY", WeatherCondition.CLOUDY}, {"OVERCAST", WeatherCondition.OVERCAST},
                {"LIGHT_RAIN", WeatherCondition.LIGHT_RAIN}, {"RAIN", WeatherCondition.RAIN},
                {"HEAVY_RAIN", WeatherCondition.HEAVY_RAIN}, {"SHOWERS", WeatherCondition.HEAVY_RAIN},
                {"SLEET", WeatherCondition.SLEET}, {"LIGHT_SNOW", WeatherCondition.LIGHT_SNOW},
                {"SNOW", WeatherCondition.SNOW}, {"SNOWFALL", WeatherCondition.SNOWFALL},
                {"HAIL", WeatherCondition.HAIL}, {"THUNDERSTORM", WeatherCondition.THUNDERSTORM},
                {"THUNDERSTORM_WITH_RAIN", WeatherCondition.THUNDERSTORM_RAIN},
                {"THUNDERSTORM_WITH_HAIL", WeatherCondition.THUNDERSTORM_HAIL}
        };
        for (Object[] sample : yandex)
            equal(WeatherCondition.fromYandex((String) sample[0]), sample[1], "Yandex " + sample[0]);

        Object[][] phenomena = {
                {"FOG", WeatherCondition.FOG}, {"MIST", WeatherCondition.FOG},
                {"FREEZING_RAIN", WeatherCondition.FREEZING_RAIN}, {"ICE_PELLETS", WeatherCondition.ICE_PELLETS},
                {"DRIZZLE", WeatherCondition.LIGHT_RAIN}, {"MODERATE_RAIN", WeatherCondition.RAIN},
                {"CONTINUOUS_HEAVY_RAIN", WeatherCondition.HEAVY_RAIN},
                {"BLOWING_SNOW", WeatherCondition.SNOW}, {"DRIFTING_SNOW", WeatherCondition.SNOW},
                {"DUST", WeatherCondition.DUST}, {"DUST_SUSPENSION", WeatherCondition.DUST},
                {"VOLCANIC_ASH", WeatherCondition.DUST}, {"DUSTSTORM", WeatherCondition.DUSTSTORM},
                {"SMOKE", WeatherCondition.HAZE}, {"THUNDERSTORM_WITH_DUSTSTORM", WeatherCondition.THUNDERSTORM}
        };
        for (Object[] sample : phenomena)
            equal(WeatherCondition.fromYandex("OVERCAST", (String) sample[0]), sample[1], "phenomenon " + sample[0]);
        for (String value : new String[]{null, "", "TORNADO", "UNRECOGNIZED"})
            equal(WeatherCondition.fromYandex("LIGHT_SNOW", value), WeatherCondition.LIGHT_SNOW, "base fallback " + value);
        equal(WeatherCondition.fromYandex("UNRECOGNIZED", "FOG"), WeatherCondition.FOG, "known phenomenon with unknown base");
        equal(WeatherCondition.fromYandex("UNRECOGNIZED", "UNRECOGNIZED"), WeatherCondition.UNKNOWN, "no invented condition");

        Object[][] wmo = {
                {new int[]{0}, WeatherCondition.CLEAR}, {new int[]{1}, WeatherCondition.PARTLY_CLOUDY},
                {new int[]{2}, WeatherCondition.CLOUDY}, {new int[]{3}, WeatherCondition.OVERCAST},
                {new int[]{45}, WeatherCondition.FOG}, {new int[]{48}, WeatherCondition.FREEZING_FOG},
                {new int[]{51, 53, 55, 61, 80}, WeatherCondition.LIGHT_RAIN},
                {new int[]{56, 57, 66, 67}, WeatherCondition.FREEZING_RAIN},
                {new int[]{63, 81}, WeatherCondition.RAIN}, {new int[]{65, 82}, WeatherCondition.HEAVY_RAIN},
                {new int[]{71, 77, 85}, WeatherCondition.LIGHT_SNOW}, {new int[]{73}, WeatherCondition.SNOW},
                {new int[]{75, 86}, WeatherCondition.SNOWFALL}, {new int[]{95}, WeatherCondition.THUNDERSTORM},
                {new int[]{96, 99}, WeatherCondition.THUNDERSTORM_HAIL}, {new int[]{-1, 999}, WeatherCondition.UNKNOWN}
        };
        for (Object[] sample : wmo)
            for (int code : (int[]) sample[0]) equal(WeatherCondition.fromWmo(code), sample[1], "WMO " + code);

        Object[][] hmc = {
                {"Небольшой снег", WeatherCondition.LIGHT_SNOW}, {"Слабый снег", WeatherCondition.LIGHT_SNOW},
                {"Сильный снег", WeatherCondition.SNOWFALL}, {"Снег, местами сильный", WeatherCondition.SNOWFALL},
                {"Небольшой снег, местами сильный снег", WeatherCondition.SNOWFALL},
                {"Сильный ветер, небольшой снег", WeatherCondition.LIGHT_SNOW},
                {"Небольшой ветер, снег", WeatherCondition.SNOW},
                {"Небольшие дожди", WeatherCondition.LIGHT_RAIN}, {"Морось", WeatherCondition.LIGHT_RAIN},
                {"Слабый кратковременный дождь", WeatherCondition.LIGHT_RAIN},
                {"Небольшой ливневый дождь", WeatherCondition.LIGHT_RAIN},
                {"Сильные дожди", WeatherCondition.HEAVY_RAIN}, {"Небольшой дождь, ливни", WeatherCondition.HEAVY_RAIN},
                {"Сильный ветер, дождь", WeatherCondition.RAIN},
                {"Небольшой дождь со снегом", WeatherCondition.SLEET},
                {"Гроза с дождём", WeatherCondition.THUNDERSTORM_RAIN},
                {"Дождь с грозой и градом", WeatherCondition.THUNDERSTORM_HAIL},
                {"Местами грозы", WeatherCondition.THUNDERSTORM},
                {"Ледяной дождь", WeatherCondition.FREEZING_RAIN}, {"Ледяная крупа", WeatherCondition.ICE_PELLETS},
                {"Переохлаждённый туман", WeatherCondition.FREEZING_FOG}, {"Туман", WeatherCondition.FOG},
                {"Дымка", WeatherCondition.FOG}, {"Дым", WeatherCondition.HAZE},
                {"Пыльная буря", WeatherCondition.DUSTSTORM}, {"Пыль", WeatherCondition.DUST},
                {"Облачно, осадки", WeatherCondition.RAIN}, {"Осадки", WeatherCondition.RAIN},
                {"Осадки, снег", WeatherCondition.SNOW}, {"Гроза, осадки", WeatherCondition.THUNDERSTORM},
                {"Облачно, снег", WeatherCondition.SNOW},
                {"Переменная облачность", WeatherCondition.CLOUDY}, {"Малооблачно", WeatherCondition.PARTLY_CLOUDY},
                {"Ясно, без снега", WeatherCondition.CLEAR}, {"Облачно, без осадков", WeatherCondition.OVERCAST},
                {"", WeatherCondition.UNKNOWN}, {null, WeatherCondition.UNKNOWN}
        };
        for (Object[] sample : hmc)
            equal(WeatherCondition.fromHmc((String) sample[0]), sample[1], "HMC " + sample[0]);
    }

    private static void equal(Object actual, Object expected, String message) {
        if (actual != expected) throw new AssertionError(message + ": " + actual + " != " + expected);
    }
}
