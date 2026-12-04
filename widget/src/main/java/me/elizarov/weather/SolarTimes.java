package me.elizarov.weather;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Local NOAA/Meeus sunrise and sunset calculation, with a 90.833 degree zenith.
 * https://gml.noaa.gov/grad/solcalc/calcdetails.html
 * No weather service, city catalogue, or network connection is involved. */
final class SolarTimes {
    enum State { NORMAL, POLAR_DAY, POLAR_NIGHT, UNREPRESENTABLE }

    final State state;
    final int sunriseMinute, sunsetMinute;
    final Instant sunrise, sunset;

    private SolarTimes(State state, int sunriseMinute, int sunsetMinute, Instant sunrise, Instant sunset) {
        this.state = state;
        this.sunriseMinute = sunriseMinute;
        this.sunsetMinute = sunsetMinute;
        this.sunrise = sunrise;
        this.sunset = sunset;
    }

    int packed() {
        if (state != State.NORMAL) throw new IllegalStateException("No SUN_TIME interval: " + state);
        return (sunriseMinute / 60) * 1000000 + (sunriseMinute % 60) * 10000
                + (sunsetMinute / 60) * 100 + sunsetMinute % 60;
    }

    static SolarTimes calculate(LocalDate date, ZoneId zone, double latitude, double longitude) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                || Math.abs(latitude) > 90 || Math.abs(longitude) > 180)
            throw new IllegalArgumentException("Invalid coordinates");
        LocalDate utcDay = date.atTime(12, 0).atZone(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDate();
        int rise = -1, set = -1;
        Instant riseInstant = null, setInstant = null;
        // UTC and local calendar dates can differ, especially in the Russian Far East.
        for (int offset = -1; offset <= 1; offset++) {
            LocalDate day = utcDay.plusDays(offset);
            for (boolean sunrise : new boolean[]{true, false}) {
                double minutes = event(day.toEpochDay() + 2440587.5, latitude, longitude, sunrise);
                if (!Double.isFinite(minutes)) continue;
                Instant instant = day.atStartOfDay(ZoneOffset.UTC).toInstant()
                        .plusSeconds(Math.round(minutes * 60));
                if (date.equals(instant.atZone(zone).toLocalDate())) {
                    if (sunrise) riseInstant = instant;
                    else setInstant = instant;
                }
                // SUN_TIME has minute precision. Round once, before selecting the local date.
                var local = Instant.ofEpochSecond(Math.floorDiv(instant.getEpochSecond() + 30, 60) * 60).atZone(zone);
                if (!date.equals(local.toLocalDate())) continue;
                int minute = local.getHour() * 60 + local.getMinute();
                if (sunrise) rise = minute;
                else set = minute;
            }
        }
        if (rise >= 0 && set > rise) return new SolarTimes(State.NORMAL, rise, set, riseInstant, setInstant);
        if (rise >= 0 || set >= 0) return new SolarTimes(State.UNREPRESENTABLE, rise, set, riseInstant, setInstant);
        double t = (utcDay.toEpochDay() + 2440588.0 - 2451545) / 36525;
        double cosine = hourAngleCos(latitude, declination(t));
        return new SolarTimes(cosine < -1 ? State.POLAR_DAY
                : cosine > 1 ? State.POLAR_NIGHT : State.UNREPRESENTABLE, -1, -1, riseInstant, setInstant);
    }

    private static double event(double jd, double latitude, double longitude, boolean sunrise) {
        double minutes = utcMinutes(jd, latitude, longitude, sunrise);
        if (!Double.isFinite(minutes)) return Double.NaN;
        // Refine the declination and equation of time at the event itself.
        double t = (jd + minutes / 1440 - 2451545) / 36525;
        double angle = Math.toDegrees(Math.acos(hourAngleCos(latitude, declination(t))));
        return 720 - 4 * (longitude + (sunrise ? angle : -angle)) - equationOfTime(t);
    }

    private static double utcMinutes(double jd, double latitude, double longitude, boolean sunrise) {
        double t = (jd - 2451545) / 36525;
        double angle = Math.toDegrees(Math.acos(hourAngleCos(latitude, declination(t))));
        return 720 - 4 * (longitude + (sunrise ? angle : -angle)) - equationOfTime(t);
    }

    private static double hourAngleCos(double latitude, double declination) {
        double lat = Math.toRadians(latitude);
        return Math.cos(Math.toRadians(90.833)) / (Math.cos(lat) * Math.cos(declination))
                - Math.tan(lat) * Math.tan(declination);
    }

    private static double obliquity(double t) {
        double seconds = 21.448 - t * (46.815 + t * (0.00059 - t * 0.001813));
        return Math.toRadians(23 + (26 + seconds / 60) / 60
                + 0.00256 * Math.cos(Math.toRadians(125.04 - 1934.136 * t)));
    }

    private static double meanLongitude(double t) {
        return Math.toRadians((280.46646 + t * (36000.76983 + 0.0003032 * t)) % 360);
    }

    private static double anomaly(double t) {
        return Math.toRadians(357.52911 + t * (35999.05029 - 0.0001537 * t));
    }

    private static double declination(double t) {
        double m = anomaly(t);
        double center = Math.sin(m) * (1.914602 - t * (0.004817 + 0.000014 * t))
                + Math.sin(2 * m) * (0.019993 - 0.000101 * t) + Math.sin(3 * m) * 0.000289;
        double apparent = meanLongitude(t) + Math.toRadians(center - 0.00569
                - 0.00478 * Math.sin(Math.toRadians(125.04 - 1934.136 * t)));
        return Math.asin(Math.sin(obliquity(t)) * Math.sin(apparent));
    }

    private static double equationOfTime(double t) {
        double y = Math.pow(Math.tan(obliquity(t) / 2), 2);
        double l = meanLongitude(t), m = anomaly(t);
        double e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t);
        return 4 * Math.toDegrees(y * Math.sin(2 * l) - 2 * e * Math.sin(m)
                + 4 * e * y * Math.sin(m) * Math.cos(2 * l) - 0.5 * y * y * Math.sin(4 * l)
                - 1.25 * e * e * Math.sin(2 * m));
    }
}
