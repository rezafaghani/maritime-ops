package com.maritimeops.shippingline;

import com.maritimeops.shippingline.domain.ShippingLine;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static com.maritimeops.shippingline.domain.ShippingLine.Status.ACTIVE;
import static com.maritimeops.shippingline.domain.ShippingLine.Status.INACTIVE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ShippingLineTest {
    private static final Instant REGISTERED = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant CHANGED = REGISTERED.plusSeconds(60);

    @Test
    void registersActiveWithCanonicalCodeAndNormalizedProfile() {
        var line = ShippingLine.register("dEmO", new ShippingLine.Profile(" Synthetic Line ", null, " "), REGISTERED);
        assertThat(line.code()).isEqualTo("DEMO");
        assertThat(line.status()).isEqualTo(ACTIVE);
        assertThat(line.profile()).isEqualTo(new ShippingLine.Profile("Synthetic Line", null, null));
        assertThat(line.createdAt()).isEqualTo(REGISTERED);
        assertThat(line.updatedAt()).isEqualTo(REGISTERED);
    }

    @Test
    void rejectsMalformedCodes() {
        for (String code : new String[]{null, "A", "A-1", "ÉX", "ABCDEFGHIJKLM"}) {
            assertThatIllegalArgumentException().isThrownBy(() -> ShippingLine.canonicalCode(code));
        }
    }

    @Test
    void transitionsAreReversibleAndNoOpWhenStatusIsAlreadySet() {
        var line = ShippingLine.register("DEMO", new ShippingLine.Profile("Synthetic Line", null, null), REGISTERED);
        var inactive = line.changeStatus(INACTIVE, CHANGED);
        assertThat(inactive.status()).isEqualTo(INACTIVE);
        assertThat(inactive.updatedAt()).isEqualTo(CHANGED);
        assertThat(inactive.changeStatus(INACTIVE, CHANGED.plusSeconds(1))).isSameAs(inactive);
        var reactivated = inactive.changeStatus(ACTIVE, CHANGED.plusSeconds(2));
        assertThat(reactivated.id()).isEqualTo(line.id());
        assertThat(reactivated.status()).isEqualTo(ACTIVE);
        assertThat(reactivated.createdAt()).isEqualTo(REGISTERED);
    }

    @Test
    void profileReplacementPreservesIdentityAndStatus() {
        var line = ShippingLine.register("DEMO", new ShippingLine.Profile("Synthetic Line", null, null), REGISTERED)
                .changeStatus(INACTIVE, CHANGED);
        assertThat(line.updateProfile(line.profile(), CHANGED)).isSameAs(line);
        var profile = new ShippingLine.Profile("New Name", "local@example.test", "+45 12345678");
        var updated = line.updateProfile(profile, CHANGED.plusSeconds(1));
        assertThat(updated.profile()).isEqualTo(profile);
        assertThat(updated.id()).isEqualTo(line.id());
        assertThat(updated.code()).isEqualTo(line.code());
        assertThat(updated.status()).isEqualTo(INACTIVE);
        assertThat(updated.createdAt()).isEqualTo(REGISTERED);
        assertThat(updated.updatedAt()).isEqualTo(CHANGED.plusSeconds(1));
    }
}
