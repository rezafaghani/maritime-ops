package com.maritimeops.organization;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class CollaborationController {
    private static final Logger LOG = LoggerFactory.getLogger(CollaborationController.class);
    private static final String ACTIVE_GRANT = """
            revoked_at IS NULL AND valid_from <= statement_timestamp() AND valid_until > statement_timestamp()
            """;
    private static final String GRANT_STATE = """
            SELECT g.*, CASE WHEN revoked_at IS NOT NULL THEN 'REVOKED'
                 WHEN valid_until <= statement_timestamp() THEN 'EXPIRED'
                 WHEN valid_from > statement_timestamp() THEN 'SCHEDULED'
                 ELSE 'ACTIVE' END AS status FROM collaboration_grant g
            """;
    private final JdbcClient db;
    private final JwtDecoder decoder;

    CollaborationController(JdbcClient db, JwtDecoder decoder) {
        this.db = db;
        this.decoder = decoder;
    }

    @PostMapping("/api/v1/organizations/{grantor}/collaboration-grants")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Grant create(@AuthenticationPrincipal Jwt caller, @PathVariable UUID grantor, @Valid @RequestBody Request input) {
        requireAdministrator(grantor, caller, true);
        if (grantor.equals(input.recipient()) || !MembershipPolicy.canInviteUntil(
                input.validFrom(), input.validUntil(), Instant.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Grant requires a different recipient and valid times.");
        }
        if (!db.sql("SELECT EXISTS (SELECT 1 FROM organization WHERE id = ? AND active)")
                .param(input.recipient()).query(Boolean.class).single()) {
            throw missing();
        }
        var id = UUID.randomUUID();
        db.sql("""
                INSERT INTO collaboration_grant
                    (id, grantor, recipient, permission, resource_type, resource_id, valid_from, valid_until, created_by)
                VALUES (:id, :grantor, :recipient, :permission, :type, :resource, :start, :end, :actor)
                """).param("id", id).param("grantor", grantor).param("recipient", input.recipient())
                .param("permission", input.permission().name()).param("type", input.resourceType().name())
                .param("resource", input.resourceId()).param("start", input.validFrom().atOffset(ZoneOffset.UTC))
                .param("end", input.validUntil().atOffset(ZoneOffset.UTC)).param("actor", caller.getSubject()).update();
        LOG.info("Organization collaboration grant created");
        return find(grantor, id);
    }

    @GetMapping("/api/v1/organizations/{grantor}/collaboration-grants/{id}")
    @Transactional(readOnly = true)
    Grant get(@AuthenticationPrincipal Jwt caller, @PathVariable UUID grantor, @PathVariable UUID id) {
        requireAdministrator(grantor, caller, false);
        return find(grantor, id);
    }

    @DeleteMapping("/api/v1/organizations/{grantor}/collaboration-grants/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void revoke(@AuthenticationPrincipal Jwt caller, @PathVariable UUID grantor, @PathVariable UUID id) {
        requireAdministrator(grantor, caller, true);
        find(grantor, id);
        int updated = db.sql("""
                UPDATE collaboration_grant SET revoked_at = statement_timestamp(), revoked_by = ?
                WHERE grantor = ? AND id = ? AND revoked_at IS NULL
                """).params(caller.getSubject(), grantor, id).update();
        if (updated != 0) {
            LOG.info("Organization collaboration grant revoked");
        }
    }

    @PostMapping("/internal/v1/collaboration/decision")
    Decision decide(@RequestHeader("X-Maritime-Actor-Token") String actorToken, @Valid @RequestBody Scope input) {
        Jwt actor;
        try {
            actor = decoder.decode(actorToken);
        } catch (JwtException invalid) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid delegated actor token.");
        }
        if (!ApiSecurity.isUser(actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A delegated end-user token is required.");
        }
        boolean allowed = db.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM collaboration_grant
                    JOIN organization source ON source.id = grantor AND source.active
                    JOIN organization target ON target.id = recipient AND target.active
                    WHERE grantor = :grantor AND recipient = :recipient
                      AND permission = :permission AND resource_type = :type
                      AND (resource_id IS NULL OR resource_id = :resource)
                      AND
                """ + ACTIVE_GRANT + """
                      AND EXISTS (
                          SELECT 1 FROM membership WHERE organization_id = :recipient AND subject = :subject
                          AND status = 'ACTIVE' AND valid_from <= statement_timestamp() AND valid_until > statement_timestamp()
                      )
                )
                """).param("grantor", input.grantor()).param("recipient", input.recipient())
                .param("permission", input.permission().name()).param("type", input.resourceType().name())
                .param("resource", input.resourceId()).param("subject", actor.getSubject()).query(Boolean.class).single();
        return new Decision(allowed);
    }

    private void requireAdministrator(UUID organization, Jwt caller, boolean lock) {
        if (lock && db.sql("SELECT id FROM organization WHERE id = ? FOR UPDATE")
                .param(organization).query(UUID.class).optional().isEmpty()) {
            throw missing();
        }
        if (!db.sql("""
                SELECT EXISTS (SELECT 1 FROM membership m JOIN organization o ON o.id = m.organization_id
                  WHERE o.id = ? AND o.active AND m.subject = ? AND m.role = 'ORGANIZATION_ADMIN'
                  AND m.status = 'ACTIVE' AND m.valid_from <= statement_timestamp()
                  AND m.valid_until > statement_timestamp())
                """).params(organization, caller.getSubject()).query(Boolean.class).single()) {
            throw missing();
        }
    }

    private Grant find(UUID grantor, UUID id) {
        return db.sql(GRANT_STATE + " WHERE grantor = ? AND id = ?").params(grantor, id)
                .query(Grant.class).optional().orElseThrow(CollaborationController::missing);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Organization or collaboration grant unavailable.");
    }

    enum Permission { VIEW_SHIPPING_LINE }
    enum ResourceType { SHIPPING_LINE }
    record Request(@NotNull UUID recipient, @NotNull Permission permission, @NotNull ResourceType resourceType,
                   UUID resourceId, @NotNull Instant validFrom, @NotNull Instant validUntil) {}
    record Scope(@NotNull UUID grantor, @NotNull UUID recipient, @NotNull Permission permission,
                 @NotNull ResourceType resourceType, @NotNull UUID resourceId) {}
    record Decision(boolean allowed) {}
    record Grant(UUID id, UUID grantor, UUID recipient, Permission permission, ResourceType resourceType,
                 UUID resourceId, OffsetDateTime validFrom, OffsetDateTime validUntil, String createdBy,
                 OffsetDateTime createdAt, String revokedBy, OffsetDateTime revokedAt, String status) {}
}
