package com.yunhefc.grouping.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GroupingStrategyTest {

    @Test
    void exposesCodesAndEnumLabels() {
        assertThat(GroupingStrategy.STAR_BALANCED.code()).isZero();
        assertThat(GroupingStrategy.STAR_BALANCED.label()).isEqualTo("STAR_BALANCED");
        assertThat(GroupingStrategy.POSITION_BALANCED.code()).isEqualTo(1);
        assertThat(GroupingStrategy.POSITION_BALANCED.label()).isEqualTo("POSITION_BALANCED");
        assertThat(GroupingStrategy.FIXED_GROUPS.code()).isEqualTo(2);
        assertThat(GroupingStrategy.FIXED_GROUPS.label()).isEqualTo("FIXED_GROUPS");
    }

    @Test
    void resolvesKnownCodes() {
        assertThat(GroupingStrategy.fromCode(0)).isEqualTo(GroupingStrategy.STAR_BALANCED);
        assertThat(GroupingStrategy.fromCode(1)).isEqualTo(GroupingStrategy.POSITION_BALANCED);
        assertThat(GroupingStrategy.fromCode(2)).isEqualTo(GroupingStrategy.FIXED_GROUPS);
    }

    @Test
    void defaultsMissingCodeToStarBalanced() {
        assertThat(GroupingStrategy.fromCodeOrDefault(null)).isEqualTo(GroupingStrategy.STAR_BALANCED);
        assertThat(GroupingStrategy.fromCodeOrDefault(1)).isEqualTo(GroupingStrategy.POSITION_BALANCED);
    }

    @Test
    void rejectsUnknownCodes() {
        assertThatThrownBy(() -> GroupingStrategy.fromCode(3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GroupingStrategy.fromCode(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void storedCodesFallBackToDefaultInsteadOfThrowing() {
        assertThat(GroupingStrategy.fromStoredCode(null))
                .isEqualTo(GroupingStrategy.STAR_BALANCED);
        assertThat(GroupingStrategy.fromStoredCode(1))
                .isEqualTo(GroupingStrategy.POSITION_BALANCED);
        assertThat(GroupingStrategy.fromStoredCode(9))
                .isEqualTo(GroupingStrategy.STAR_BALANCED);
    }
}
