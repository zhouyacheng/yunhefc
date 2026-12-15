package com.yunhefc.stats.domain;

import com.yunhefc.common.error.BusinessException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StatsImportRulesTest {

    @Test
    void acceptsYearOrHistSeason() {
        assertThat(StatsImportRules.requireSeason("2026")).isEqualTo("2026");
        assertThat(StatsImportRules.requireSeason("HIST")).isEqualTo("HIST");
    }

    @Test
    void rejectsInvalidSeason() {
        assertThatThrownBy(() -> StatsImportRules.requireSeason(" "))
                .isInstanceOf(BusinessException.class)
                .hasMessage("参数/字段校验失败");
        assertThatThrownBy(() -> StatsImportRules.requireSeason("202"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.requireSeason("hist"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.requireSeason(" 2026 "))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void validatesSourceAndLegacyId() {
        assertThat(StatsImportRules.requireSource("legacy_leaderboard_2024_2026"))
                .isEqualTo("legacy_leaderboard_2024_2026");
        assertThatThrownBy(() -> StatsImportRules.requireSource("bad source"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.requireSource(" legacy "))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.requireSource("a".repeat(65)))
                .isInstanceOf(BusinessException.class);
        assertThat(StatsImportRules.requireLegacyPlayerId("15,16")).isEqualTo("15,16");
        assertThatThrownBy(() -> StatsImportRules.requireLegacyPlayerId(" 15,16 "))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.requireLegacyPlayerId(" "))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.requireLegacyPlayerId("1".repeat(256)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void validatesCountsAndFilters() {
        assertThat(StatsImportRules.requireCount("goals", 0, "进球数")).isZero();
        assertThat(StatsImportRules.requireCount("goals", 1_000_000, "进球数")).isEqualTo(1_000_000);
        assertThatThrownBy(() -> StatsImportRules.requireCount("goals", null, "进球数"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.requireCount("goals", -1, "进球数"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.requireCount("goals", 1_000_001, "进球数"))
                .isInstanceOf(BusinessException.class);

        assertThat(StatsImportRules.filterSeason("")).isNull();
        assertThat(StatsImportRules.filterSeason("2025")).isEqualTo("2025");
        assertThatThrownBy(() -> StatsImportRules.filterSeason("25"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.filterSeason(" 2025 "))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> StatsImportRules.filterSeason(" "))
                .isInstanceOf(BusinessException.class);
        assertThat(StatsImportRules.filterSource("")).isNull();
        assertThat(StatsImportRules.filterSource(" legacy ")).isEqualTo("legacy");
        assertThat(StatsImportRules.normalizeKeyword(" 张三 ")).isEqualTo("张三");
        assertThatThrownBy(() -> StatsImportRules.normalizeKeyword("字".repeat(101)))
                .isInstanceOf(BusinessException.class);
    }
}
