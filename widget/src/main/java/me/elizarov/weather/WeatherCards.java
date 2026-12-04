package me.elizarov.weather;

/**
 * The renderer knows only these two identically shaped cards.
 */
public final class WeatherCards {
    final Card first, second;
    final String city;

    public static final class Card {
        final Integer temperature;
        final String caption, icon, description;
        final WeatherCondition condition;
        final long validFrom, validUntil;

        public Card(Integer temperature, String caption, String icon, String description) {
            this(temperature, caption, icon, description, WeatherCondition.UNKNOWN, 0, 0);
        }

        public Card(Integer temperature, String caption, String icon, String description,
                    WeatherCondition condition, long validFrom, long validUntil) {
            this.temperature = temperature;
            this.caption = caption;
            this.icon = icon;
            this.description = description;
            this.condition = condition;
            this.validFrom = validFrom;
            this.validUntil = validUntil;
        }

        String temperatureText() {
            return temperature == null ? "—" : (temperature > 0 ? "+" : "") + temperature + "°";
        }
    }

    public WeatherCards(Card first, Card second, String city) {
        this.first = first;
        this.second = second;
        this.city = city;
    }
}
