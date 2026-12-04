package me.elizarov.weather;

/** Empty strings denote unavailable daily extremes in the OEM weather contract. */
public final class DailyRange {
    public static final DailyRange UNKNOWN = new DailyRange("", "");
    public final String low, high;

    private DailyRange(String low, String high) {
        this.low = low;
        this.high = high;
    }

    public DailyRange(int low, int high) {
        this(Integer.toString(low), Integer.toString(high));
    }
}
