package com.maritimeops.profile;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/users/me")
class ProfileController {
    private static final Logger LOG = LoggerFactory.getLogger(ProfileController.class);
    private final JdbcClient db;
    private final OrganizationMembership membership;
    private final Counter provisioned;

    ProfileController(JdbcClient db, OrganizationMembership membership, MeterRegistry metrics) {
        this.db = db;
        this.membership = membership;
        this.provisioned = metrics.counter("maritime.user.profile.provisioned");
    }

    @GetMapping
    Profile get(@AuthenticationPrincipal Jwt caller) {
        return ownProfile(caller);
    }

    @PutMapping
    Profile save(@AuthenticationPrincipal Jwt caller, @Valid @RequestBody ProfileRequest input) {
        String issuer = caller.getIssuer().toString();
        String name = input.displayName().strip();
        if (input.version() == null) {
            if (!input.active()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A new profile must be active.");
            }
            var created = db.sql("""
                    INSERT INTO user_profile (issuer, subject, display_name, active) VALUES (?, ?, ?, true)
                    ON CONFLICT (issuer, subject) DO NOTHING RETURNING display_name, active, version
                    """).params(issuer, caller.getSubject(), name).query(Profile.class).optional();
            if (created.isPresent()) {
                LOG.info("Self-service user profile provisioned");
                provisioned.increment();
                return created.get();
            }
            Profile existing = ownProfile(caller);
            if (existing.version() == 0 && existing.displayName().equals(name)) {
                return existing;
            }
            throw stale();
        }
        var updated = db.sql("""
                UPDATE user_profile SET display_name = ?, active = ?, version = version + 1
                WHERE issuer = ? AND subject = ? AND version = ?
                RETURNING display_name, active, version
                """).params(name, input.active(), issuer, caller.getSubject(), input.version())
                .query(Profile.class).optional().orElseThrow(ProfileController::stale);
        LOG.info("Self-service user profile updated");
        return updated;
    }

    @GetMapping("/preferences")
    Preferences preferences(@AuthenticationPrincipal Jwt caller) {
        var row = db.sql("""
                SELECT language, time_zone, default_organization, notifications_enabled, theme, version
                FROM user_profile WHERE issuer = ? AND subject = ? AND active
                """).params(caller.getIssuer().toString(), caller.getSubject())
                .query(Preferences.class).optional().orElseThrow(ProfileController::missing);
        if (row.defaultOrganization() != null && !activeMembership(caller, row.defaultOrganization())) {
            return new Preferences(row.language(), row.timeZone(), null, row.notificationsEnabled(), row.theme(), row.version());
        }
        return row;
    }

    @PutMapping("/preferences")
    Preferences changePreferences(@AuthenticationPrincipal Jwt caller, @Valid @RequestBody Preferences input) {
        if (!ownProfile(caller).active()) {
            throw missing();
        }
        final String language;
        final String zone;
        try {
            language = PreferenceRules.language(input.language());
            zone = PreferenceRules.timeZone(input.timeZone());
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, invalid.getMessage());
        }
        if (input.defaultOrganization() != null && !activeMembership(caller, input.defaultOrganization())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Default organization requires an active membership.");
        }
        var updated = db.sql("""
                UPDATE user_profile SET language = :language, time_zone = :zone, default_organization = :organization,
                notifications_enabled = :notifications, theme = :theme, version = version + 1
                WHERE issuer = :issuer AND subject = :subject AND active AND version = :version
                RETURNING language, time_zone, default_organization, notifications_enabled, theme, version
                """).param("language", language).param("zone", zone).param("organization", input.defaultOrganization())
                .param("notifications", input.notificationsEnabled()).param("theme", input.theme().name())
                .param("issuer", caller.getIssuer().toString()).param("subject", caller.getSubject())
                .param("version", input.version()).query(Preferences.class).optional().orElseThrow(ProfileController::stale);
        LOG.info("Self-service user preferences updated");
        return updated;
    }

    private Profile ownProfile(Jwt caller) {
        return db.sql("SELECT display_name, active, version FROM user_profile WHERE issuer = ? AND subject = ?")
                .params(caller.getIssuer().toString(), caller.getSubject()).query(Profile.class).optional()
                .orElseThrow(ProfileController::missing);
    }

    private boolean activeMembership(Jwt caller, UUID organization) {
        try {
            return membership.active(organization, caller.getTokenValue());
        } catch (OrganizationMembership.Unavailable exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Organization membership could not be verified.");
        }
    }

    private static ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Reload the profile before updating it.");
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Profile or preferences unavailable.");
    }

    enum Theme { SYSTEM, LIGHT, DARK }
    record Profile(String displayName, boolean active, long version) {}
    record ProfileRequest(@NotBlank @Size(max = 120) String displayName, @NotNull Boolean active,
                          @Min(0) Long version) {}
    record Preferences(@NotBlank @Size(max = 35) String language, @NotBlank @Size(max = 64) String timeZone,
                       UUID defaultOrganization, @NotNull Boolean notificationsEnabled, @NotNull Theme theme,
                       @NotNull @Min(0) Long version) {}
}
