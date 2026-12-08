package me.elizarov.weather;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public enum WeatherCondition {
    // Hydrometcentre descriptions may name several conditions. The first match wins.
    THUNDERSTORM_HAIL("Гроза с градом", "ovc_ts_h", "ovc_ts_h", List.of("THUNDERSTORM_WITH_HAIL"),
            List.of(List.of("гроз", "град"))),
    THUNDERSTORM_RAIN("Гроза с дождём", "ovc_ts_ra", "ovc_ts_ra", List.of("THUNDERSTORM_WITH_RAIN"),
            List.of(List.of("гроз", "дожд"))),
    THUNDERSTORM("Гроза", "ovc_ts_ra", List.of("THUNDERSTORM", "THUNDERSTORM_WITH_DUSTSTORM"), "гроз"),
    FREEZING_RAIN("Ледяной дождь", "ovc_ra", "ovc_ra", List.of("FREEZING_RAIN"),
            List.of(List.of("ледян", "дожд"), List.of("переохлажден", "дожд"))),
    SLEET("Дождь со снегом", "ovc_ra_sn", "ovc_ra_sn", List.of("SLEET"), List.of(List.of("снег", "дожд"))),
    HAIL("Град", "ovc_h", List.of("HAIL"), "град"),
    ICE_PELLETS("Ледяная крупа", "ovc_h", "ovc_h", List.of("ICE_PELLETS"),
            List.of(List.of("ледян", "круп"), List.of("ледян", "зерн"))),
    SNOWFALL("Снегопад", "ovc_+sn", List.of("SNOWFALL")),
    LIGHT_SNOW("Небольшой снег", "ovc_-sn", List.of("LIGHT_SNOW")),
    SNOW("Снег", "ovc_sn", List.of("SNOW", "BLOWING_SNOW", "DRIFTING_SNOW"), "снег", "снежн", "метел"),
    HEAVY_RAIN("Ливень", "ovc_+ra", List.of("HEAVY_RAIN", "SHOWERS", "CONTINUOUS_HEAVY_RAIN"), "ливен", "ливн"),
    LIGHT_RAIN("Небольшой дождь", "ovc_-ra", List.of("LIGHT_RAIN", "DRIZZLE"), "морось"),
    RAIN("Дождь", "ovc_ra", List.of("RAIN", "MODERATE_RAIN"), "дожд"),
    PRECIPITATION("Осадки", "ovc_ra", List.of(), "осадки"),
    FREEZING_FOG("Переохлаждённый туман", "fg_d", "fg_n", List.of(),
            List.of(List.of("переохлажден", "туман"), List.of("ледян", "туман"))),
    FOG("Туман", "fg_d", "fg_n", List.of("FOG", "MIST"), List.of(List.of("туман"), List.of("дымк"))),
    DUSTSTORM("Пыльная буря", "fg_d", "fg_n", List.of("DUSTSTORM"),
            List.of(List.of("пыльн", "бур"), List.of("пылев", "бур"), List.of("песчан", "бур"))),
    DUST("Пыль", "fg_d", "fg_n", List.of("DUST", "DUST_SUSPENSION", "VOLCANIC_ASH"),
            List.of(List.of("пыль"), List.of("пыл"), List.of("пепел"))),
    HAZE("Мгла", "fg_d", "fg_n", List.of("SMOKE"), List.of(List.of("мгла"), List.of("смог"), List.of("дым"))),
    PARTLY_CLOUDY("Малооблачно", "bkn_d", "bkn_n", List.of("PARTLY_CLOUDY"), List.of(List.of("малооблачно"))),
    CLOUDY("Облачно с прояснениями", "bkn_d", "bkn_n", List.of("CLOUDY"),
            List.of(List.of("переменная"), List.of("прояснен"))),
    CLEAR("Ясно", "skc_d", "skc_n", List.of("CLEAR"), List.of(List.of("ясно"))),
    OVERCAST("Пасмурно", "ovc", List.of("OVERCAST"), "облач", "пасмурно"),
    UNKNOWN("", "", List.of());

    public final String description;
    private final String dayIcon;
    private final String nightIcon;
    private final List<String> yandexCodes;
    private final List<List<String>> hmcSubstrings;

    private static final WeatherCondition[] CONDITIONS = values();
    private static final Map<String, WeatherCondition> BY_YANDEX_CODE = new HashMap<>();
    private static final Pattern LIGHT_SNOW_TEXT = intensity("(?:небольш|слаб|мелк)\\p{L}*", "снег\\p{L}*");
    private static final Pattern HEAVY_SNOW_TEXT = intensity("(?:сильн|интенсивн|обильн)\\p{L}*", "снег\\p{L}*");
    private static final Pattern LIGHT_RAIN_TEXT = intensity("(?:небольш|слаб|мелк)\\p{L}*", "дожд\\p{L}*");
    private static final Pattern HEAVY_RAIN_TEXT = intensity("(?:сильн|интенсивн|обильн)\\p{L}*", "дожд\\p{L}*");
    private static final Pattern WITHOUT_WEATHER = Pattern.compile("(?<!\\p{L})без\\s+(?:(?:существенн|заметн|сильн|интенсивн)\\p{L}*\\s+)?"
            + "(?:осадк|дожд|снег|снежн|град|туман|гроз|морос|метел|ливн)\\p{L}*(?!\\p{L})");

    static {
        for (WeatherCondition condition : CONDITIONS) {
            for (String code : condition.yandexCodes) BY_YANDEX_CODE.put(code, condition);
        }
    }

    WeatherCondition(String description, String icon, List<String> yandexCodes, String... hmcSubstrings) {
        this(description, icon, icon, yandexCodes, Arrays.stream(hmcSubstrings).map(List::of).collect(Collectors.toList()));
    }

    WeatherCondition(String description, String dayIcon, String nightIcon, List<String> yandexCodes,
                     List<List<String>> hmcSubstrings) {
        this.description = description;
        this.dayIcon = dayIcon;
        this.nightIcon = nightIcon;
        this.yandexCodes = yandexCodes;
        this.hmcSubstrings = hmcSubstrings;
    }

    public static WeatherCondition fromYandex(String code) {
        return BY_YANDEX_CODE.getOrDefault(code, UNKNOWN);
    }

    public static WeatherCondition fromYandex(String code, String phenomenon) {
        WeatherCondition detail = fromYandexPhenomenon(phenomenon);
        return detail == UNKNOWN ? fromYandex(code) : detail;
    }

    public static WeatherCondition fromYandexPhenomenon(String code) {
        // Phenomena supplement the base condition; unrepresented phenomena keep the base weather.
        return switch (code == null ? "" : code) {
            case "FOG", "MIST", "DRIZZLE", "MODERATE_RAIN", "CONTINUOUS_HEAVY_RAIN", "FREEZING_RAIN",
                    "ICE_PELLETS", "BLOWING_SNOW", "DRIFTING_SNOW", "DUST", "DUST_SUSPENSION", "DUSTSTORM",
                    "SMOKE", "VOLCANIC_ASH", "THUNDERSTORM_WITH_DUSTSTORM" -> fromYandex(code);
            default -> UNKNOWN;
        };
    }

    public static WeatherCondition fromWmo(int code) {
        return switch (code) {
            case 0 -> CLEAR;
            case 1 -> PARTLY_CLOUDY;
            case 2 -> CLOUDY;
            case 3 -> OVERCAST;
            case 45 -> FOG;
            case 48 -> FREEZING_FOG;
            case 51, 53, 55, 61, 80 -> LIGHT_RAIN;
            case 56, 57, 66, 67 -> FREEZING_RAIN;
            case 63, 81 -> RAIN;
            case 65, 82 -> HEAVY_RAIN;
            case 71, 77, 85 -> LIGHT_SNOW;
            case 73 -> SNOW;
            case 75, 86 -> SNOWFALL;
            case 95 -> THUNDERSTORM;
            case 96, 99 -> THUNDERSTORM_HAIL;
            default -> UNKNOWN;
        };
    }

    public static WeatherCondition fromHmc(String description) {
        String normalized = WITHOUT_WEATHER.matcher((description == null ? "" : description).toLowerCase(Locale.ROOT).replace('ё', 'е'))
                .replaceAll(" ");
        for (WeatherCondition condition : CONDITIONS) {
            boolean intensity = switch (condition) {
                case LIGHT_SNOW -> LIGHT_SNOW_TEXT.matcher(normalized).find();
                case SNOWFALL -> HEAVY_SNOW_TEXT.matcher(normalized).find();
                case LIGHT_RAIN -> LIGHT_RAIN_TEXT.matcher(normalized).find();
                case HEAVY_RAIN -> HEAVY_RAIN_TEXT.matcher(normalized).find();
                default -> false;
            };
            if (intensity) return condition;
            String candidate = condition == HEAVY_RAIN ? LIGHT_RAIN_TEXT.matcher(normalized).replaceAll(" ") : normalized;
            for (List<String> required : condition.hmcSubstrings) {
                if (required.stream().allMatch(candidate::contains)) return condition;
            }
        }
        return UNKNOWN;
    }

    private static Pattern intensity(String modifier, String precipitation) {
        return Pattern.compile("(?:(?<!\\p{L})" + modifier + "\\s+(?:(?:кратковременн|ливнев)\\p{L}*\\s+)?"
                + precipitation + "(?!\\p{L})|(?<!\\p{L})" + precipitation + "\\s*,?\\s*(?:местами\\s+)?" + modifier + "(?!\\p{L}))");
    }

    public String icon(boolean night) {
        return night ? nightIcon : dayIcon;
    }
}
