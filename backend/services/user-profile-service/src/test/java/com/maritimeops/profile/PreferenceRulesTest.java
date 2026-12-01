package com.maritimeops.profile;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PreferenceRulesTest {
    @Test
    void canonicalizesValidTagsAndRejectsBrokenLanguageTags() {
        assertThat(PreferenceRules.language("DA-dk")).isEqualTo("da-DK");
        assertThatIllegalArgumentException().isThrownBy(() -> PreferenceRules.language("en_US"));
        assertThatIllegalArgumentException().isThrownBy(() -> PreferenceRules.language("und"));
    }

    @Test
    void requiresAnIanaZoneRatherThanAnOffset() {
        assertThat(PreferenceRules.timeZone("Europe/Copenhagen")).isEqualTo("Europe/Copenhagen");
        assertThatIllegalArgumentException().isThrownBy(() -> PreferenceRules.timeZone("+01:00"));
    }
}
