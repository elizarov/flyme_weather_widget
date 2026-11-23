package me.elizarov.weather;

import java.time.LocalDate;
import java.time.ZoneId;

/** Fixed NOAA calculator references; all checks are offline. */
final class SolarTimesChecks {
    static void run() {
        reference("2026-11-22", "Europe/Moscow", 55.7558, 37.6173, 498, 972);
        reference("2026-06-21", "Europe/Moscow", 55.7558, 37.6173, 225, 1278);
        reference("2026-11-22", "Europe/Moscow", 59.9343, 30.3351, 553, 976);
        reference("2026-06-21", "Europe/Moscow", 59.9343, 30.3351, 215, 1346);
        reference("2026-11-22", "Asia/Vladivostok", 43.1155, 131.8855, 493, 1063);
        SolarTimes winter = calculate("2026-12-21", "Europe/Moscow", 68.9707, 33.0749);
        SolarTimes summer = calculate("2026-06-21", "Europe/Moscow", 68.9707, 33.0749);
        require(winter.state == SolarTimes.State.POLAR_NIGHT, "Murmansk polar night");
        require(summer.state == SolarTimes.State.POLAR_DAY, "Murmansk polar day");
        require(calculate("2026-11-22", "Pacific/Honolulu", 55.7558, 37.6173).state
                == SolarTimes.State.UNREPRESENTABLE, "OEM interval cannot represent daylight across local midnight");
        for (String day : new String[]{"2024-02-29", "2026-12-31", "2027-01-01"}) {
            SolarTimes times = calculate(day, "Asia/Kamchatka", 53.02, 158.65);
            require(times.state == SolarTimes.State.NORMAL && times.sunriseMinute < times.sunsetMinute,
                    "leap/year boundary and east-of-UTC calendar: " + day);
        }
        boolean rejected = false;
        try {
            calculate("2026-11-22", "Europe/Moscow", Double.NaN, 37);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, "invalid coordinates rejected");
        rejected = false;
        try {
            summer.packed();
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        require(rejected, "polar conditions never become fabricated SUN_TIME values");
    }

    private static SolarTimes calculate(String day, String zone, double lat, double lon) {
        return SolarTimes.calculate(LocalDate.parse(day), ZoneId.of(zone), lat, lon);
    }

    private static void reference(String day, String zone, double lat, double lon, int rise, int set) {
        SolarTimes times = calculate(day, zone, lat, lon);
        require(times.state == SolarTimes.State.NORMAL, "normal solar day: " + day + " " + lat);
        require(Math.abs(times.sunriseMinute - rise) <= 1 && Math.abs(times.sunsetMinute - set) <= 1,
                "NOAA reference within one minute: " + day + " " + lat + " got "
                        + times.sunriseMinute + "," + times.sunsetMinute);
        int packed = times.packed();
        require(packed / 1000000 * 60 + packed / 10000 % 100 == times.sunriseMinute
                && packed % 10000 / 100 * 60 + packed % 100 == times.sunsetMinute,
                "production HHmmHHmm packing");
    }

    static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
