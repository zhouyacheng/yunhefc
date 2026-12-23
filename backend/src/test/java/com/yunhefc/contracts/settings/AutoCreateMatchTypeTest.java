package com.yunhefc.contracts.settings;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.match.domain.MatchType;
import org.junit.jupiter.api.Test;

class AutoCreateMatchTypeTest {

    @Test
    void codesMatchInternalMatchTypeAndExposeLabels() {
        assertThat(AutoCreateMatchType.values()).hasSize(2);
        for (AutoCreateMatchType type : AutoCreateMatchType.values()) {
            MatchType matchType = MatchType.of(type.code());
            assertThat(type.code()).isEqualTo(matchType.code());
            assertThat(type.label()).isEqualTo(type.name());
            assertThat(AutoCreateMatchType.of(type.code())).isEqualTo(type);
        }
        assertThat(AutoCreateMatchType.INTERNAL.code()).isEqualTo(MatchType.INTERNAL.code());
        assertThat(AutoCreateMatchType.TRAINING.code()).isEqualTo(MatchType.TRAINING.code());
    }
}
