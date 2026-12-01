package com.maritimeops.organization;

import java.time.Instant;

final class MembershipPolicy {
    private MembershipPolicy() {}

    static boolean canAccept(String actor, String subject, boolean active, Instant from, Instant until, Instant now) {
        return actor.equals(subject) && active && !now.isBefore(from) && now.isBefore(until);
    }

    static boolean canInviteUntil(Instant from, Instant until, Instant now) {
        return until.isAfter(from) && until.isAfter(now);
    }
}
