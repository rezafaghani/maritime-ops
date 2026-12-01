package com.maritimeops.organization;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations")
@Transactional
class OrganizationController {
    private static final Logger LOG = LoggerFactory.getLogger(OrganizationController.class);
    private final JdbcClient db;

    OrganizationController(JdbcClient db) {
        this.db = db;
    }

    @PostMapping
    ResponseEntity<Organization> register(@AuthenticationPrincipal Jwt caller, @Valid @RequestBody Registration input) {
        requirePlatformAdmin(caller);
        var organization = db.sql("""
                INSERT INTO organization (id, name, type) VALUES (?, ?, ?)
                RETURNING id, name, type, active, version, created_at
                """).params(UUID.randomUUID(), input.name().strip(), input.type().name())
                .query(Organization.class).single();
        LOG.info("Organization registered");
        return ResponseEntity.created(URI.create("/api/v1/organizations/" + organization.id())).body(organization);
    }

    @GetMapping
    @Transactional(readOnly = true)
    List<Organization> list(@AuthenticationPrincipal Jwt caller,
                            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return db.sql("""
                SELECT o.* FROM organization o
                WHERE :platform OR (o.active AND EXISTS (
                    SELECT 1 FROM membership m WHERE m.organization_id = o.id AND m.subject = :subject
                    AND m.status = 'ACTIVE' AND m.valid_from <= statement_timestamp()
                    AND m.valid_until > statement_timestamp()
                ))
                ORDER BY o.name, o.id LIMIT :size OFFSET :offset
                """).param("platform", platformAdmin(caller)).param("subject", caller.getSubject())
                .param("size", size).param("offset", (long) page * size).query(Organization.class).list();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    Organization get(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id) {
        var organization = find(id, false);
        if (!platformAdmin(caller)) {
            requireMembership(organization, caller);
        }
        return organization;
    }

    @PutMapping("/{id}")
    Organization rename(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id,
                        @Valid @RequestBody Rename input) {
        var organization = find(id, true);
        requireManager(organization, caller);
        if (input.version() != organization.version()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reload the organization before updating it.");
        }
        return db.sql("""
                UPDATE organization SET name = ?, version = version + 1 WHERE id = ?
                RETURNING id, name, type, active, version, created_at
                """).params(input.name().strip(), id).query(Organization.class).single();
    }

    @PostMapping("/{id}/activate")
    Organization activate(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id) {
        return changeStatus(caller, id, true);
    }

    @PostMapping("/{id}/suspend")
    Organization suspend(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id) {
        return changeStatus(caller, id, false);
    }

    @GetMapping("/{id}/access")
    @Transactional(readOnly = true)
    Membership access(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id) {
        return requireMembership(find(id, false), caller);
    }

    @PostMapping("/{id}/members")
    ResponseEntity<Membership> invite(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id,
                                      @Valid @RequestBody Invitation invitation) {
        var organization = find(id, true);
        requireManager(organization, caller);
        if (!organization.active()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The organization is suspended.");
        }
        if (invitation.role() == Role.ORGANIZATION_ADMIN) {
            requirePlatformAdmin(caller);
        }
        if (!MembershipPolicy.canInviteUntil(invitation.validFrom(), invitation.validUntil(), Instant.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Membership expiry must follow its start and the current time.");
        }
        try {
            var membership = db.sql("""
                    INSERT INTO membership (id, organization_id, subject, role, status, valid_from, valid_until)
                    VALUES (?, ?, ?, ?, 'INVITED', ?, ?) RETURNING *
                    """).params(UUID.randomUUID(), id, invitation.subject(), invitation.role().name(),
                    invitation.validFrom().atOffset(ZoneOffset.UTC), invitation.validUntil().atOffset(ZoneOffset.UTC))
                    .query(Membership.class).single();
            LOG.info("Organization membership invited");
            return ResponseEntity.status(HttpStatus.CREATED).body(membership);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An invitation or membership already exists.");
        }
    }

    @GetMapping("/{id}/members")
    @Transactional(readOnly = true)
    List<Membership> members(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id,
                             @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        requireManager(find(id, false), caller);
        return db.sql("SELECT * FROM membership WHERE organization_id = ? ORDER BY id LIMIT ? OFFSET ?")
                .params(id, size, (long) page * size).query(Membership.class).list();
    }

    @PostMapping("/{id}/members/{memberId}/accept")
    Membership accept(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id, @PathVariable UUID memberId) {
        var organization = find(id, true);
        var membership = findMember(id, memberId);
        if (!MembershipPolicy.canAccept(caller.getSubject(), membership.subject(), organization.active(),
                membership.validFrom().toInstant(), membership.validUntil().toInstant(), Instant.now())
                || membership.status().equals("REVOKED")) {
            throw missing();
        }
        return setMembershipStatus(membership, "ACTIVE");
    }

    @DeleteMapping("/{id}/members/{memberId}")
    ResponseEntity<Void> revoke(@AuthenticationPrincipal Jwt caller, @PathVariable UUID id, @PathVariable UUID memberId) {
        requireManager(find(id, true), caller);
        var membership = findMember(id, memberId);
        if (membership.role() == Role.ORGANIZATION_ADMIN) {
            requirePlatformAdmin(caller);
        }
        setMembershipStatus(membership, "REVOKED");
        return ResponseEntity.noContent().build();
    }

    private Organization changeStatus(Jwt caller, UUID id, boolean active) {
        requirePlatformAdmin(caller);
        var organization = find(id, true);
        if (organization.active() == active) {
            return organization;
        }
        var changed = db.sql("""
                UPDATE organization SET active = ?, version = version + 1 WHERE id = ?
                RETURNING id, name, type, active, version, created_at
                """).params(active, id).query(Organization.class).single();
        LOG.info("Organization operational status changed");
        return changed;
    }

    private Membership setMembershipStatus(Membership membership, String status) {
        if (membership.status().equals(status)) {
            return membership;
        }
        var changed = db.sql("UPDATE membership SET status = ? WHERE id = ? RETURNING *")
                .params(status, membership.id()).query(Membership.class).single();
        LOG.info("Organization membership status changed");
        return changed;
    }

    private Organization find(UUID id, boolean lock) {
        String sql = "SELECT * FROM organization WHERE id = ?";
        return db.sql(lock ? sql + " FOR UPDATE" : sql).param(id)
                .query(Organization.class).optional().orElseThrow(OrganizationController::missing);
    }

    private Membership findMember(UUID organization, UUID member) {
        return db.sql("SELECT * FROM membership WHERE organization_id = ? AND id = ?")
                .params(organization, member).query(Membership.class).optional().orElseThrow(OrganizationController::missing);
    }

    private Membership requireMembership(Organization organization, Jwt caller) {
        if (!organization.active()) {
            throw missing();
        }
        return db.sql("""
                SELECT m.* FROM membership m JOIN organization o ON o.id = m.organization_id
                WHERE m.organization_id = ? AND m.subject = ? AND o.active AND m.status = 'ACTIVE'
                  AND m.valid_from <= statement_timestamp() AND m.valid_until > statement_timestamp()
                """).params(organization.id(), caller.getSubject()).query(Membership.class)
                .optional().orElseThrow(OrganizationController::missing);
    }

    private void requireManager(Organization organization, Jwt caller) {
        if (!platformAdmin(caller) && requireMembership(organization, caller).role() != Role.ORGANIZATION_ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Organization administrator role required.");
        }
    }

    private static void requirePlatformAdmin(Jwt caller) {
        if (!platformAdmin(caller)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Platform administrator role required.");
        }
    }

    private static boolean platformAdmin(Jwt caller) {
        return caller.getClaims().get("realm_access") instanceof java.util.Map<?, ?> access
                && access.get("roles") instanceof Collection<?> roles && roles.contains("PLATFORM_ADMIN");
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Organization or membership unavailable.");
    }

    enum Type { SHIPPING_LINE, PORT_OPERATOR, TERMINAL_OPERATOR, LOGISTICS_PROVIDER, FREIGHT_FORWARDER, SHIPPING_AGENT, CUSTOMER }
    enum Role {
        ORGANIZATION_ADMIN, SHIPPING_LINE_ADMIN, PORT_ADMIN, TERMINAL_OPERATOR, FLEET_MANAGER,
        VESSEL_OPERATOR, LOGISTICS_COORDINATOR, GATE_OPERATOR, ORGANIZATION_AUDITOR, CUSTOMER
    }

    record Registration(@NotBlank @Size(max = 160) String name, @NotNull Type type) {}
    record Rename(@NotBlank @Size(max = 160) String name, @NotNull @Min(0) Long version) {}
    record Invitation(@NotBlank @Size(max = 255) String subject, @NotNull Role role,
                      @NotNull Instant validFrom, @NotNull Instant validUntil) {}
    record Organization(UUID id, String name, Type type, boolean active, long version, OffsetDateTime createdAt) {}
    record Membership(UUID id, UUID organizationId, String subject, Role role, String status,
                      OffsetDateTime validFrom, OffsetDateTime validUntil) {}
}
