package com.maritimeops.organization;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class MembershipPolicyTest {
    private final Instant start = Instant.parse("2026-12-01T10:00:00Z");
    private final Instant expiry = start.plusSeconds(60);

    @Test
    void acceptanceRequiresTheInvitedSubjectAnActiveOrganizationAndTheValidityWindow() {
        assertThat(MembershipPolicy.canAccept("member", "member", true, start, expiry, start)).isTrue();
        assertThat(MembershipPolicy.canAccept("member", "member", true, start, expiry, expiry)).isFalse();
        assertThat(MembershipPolicy.canAccept("member", "member", true, start, expiry, start.minusSeconds(1))).isFalse();
        assertThat(MembershipPolicy.canAccept("outsider", "member", true, start, expiry, start)).isFalse();
        assertThat(MembershipPolicy.canAccept("member", "member", false, start, expiry, start)).isFalse();
    }

    @Test
    void rejectsExpiredAndEmptyInvitationWindows() {
        assertThat(MembershipPolicy.canInviteUntil(start, expiry, expiry)).isFalse();
        assertThat(MembershipPolicy.canInviteUntil(start, start, start.minusSeconds(1))).isFalse();
        assertThat(MembershipPolicy.canInviteUntil(start, expiry, start)).isTrue();
    }
}
