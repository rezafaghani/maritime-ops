package com.maritimeops.shippingline.domain;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

public record ShippingLine(UUID id, String code, Profile profile, Status status,
                           long version, Instant createdAt, Instant updatedAt) {
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9]{2,12}");

    public static String canonicalCode(String rawCode) {
        if (rawCode == null || !CODE.matcher(rawCode).matches()) {
            throw new IllegalArgumentException("The code must contain 2 to 12 ASCII letters or digits.");
        }
        return rawCode.toUpperCase(Locale.ROOT);
    }

    public static ShippingLine register(String code, Profile profile, Instant now) {
        return new ShippingLine(UUID.randomUUID(), canonicalCode(code), profile, Status.ACTIVE, 0, now, now);
    }

    public ShippingLine updateProfile(Profile replacement, Instant now) {
        if (profile.equals(replacement)) {
            return this;
        }
        return new ShippingLine(id, code, replacement, status, version, createdAt, now);
    }

    public ShippingLine changeStatus(Status requested, Instant now) {
        if (status == requested) {
            return this;
        }
        return new ShippingLine(id, code, profile, requested, version, createdAt, now);
    }

    public enum Status { ACTIVE, INACTIVE }

    public record Profile(String name, String contactEmail, String contactPhone) {
        public Profile {
            name = name.strip();
            contactEmail = optional(contactEmail);
            contactPhone = optional(contactPhone);
        }

        private static String optional(String value) {
            return value == null || value.isBlank() ? null : value.strip();
        }
    }
}
