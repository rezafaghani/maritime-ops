package com.maritimeops.profile;

import java.time.ZoneId;
import java.util.IllformedLocaleException;
import java.util.Locale;

final class PreferenceRules {
    private PreferenceRules() {}

    static String language(String value) {
        try {
            var locale = new Locale.Builder().setLanguageTag(value).build();
            if (!locale.getLanguage().isEmpty()) {
                return locale.toLanguageTag();
            }
        } catch (IllformedLocaleException ignored) {
            // Map parser failures to the same API validation error.
        }
        throw new IllegalArgumentException("A BCP 47 language tag with a language is required.");
    }

    static String timeZone(String value) {
        if (ZoneId.getAvailableZoneIds().contains(value)) {
            return value;
        }
        throw new IllegalArgumentException("A supported IANA time zone is required.");
    }
}
