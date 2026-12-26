package com.yunhefc.contracts.match;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import com.yunhefc.common.time.ShanghaiTime;

class MatchSnapshotTest {

    private static final LocalDateTime START = ShanghaiTime.parseLenient("2026-03-01T04:00:00Z");

    @Test
    void effectiveSeasonPrefersExplicitMatchSeason() {
        assertThat(snapshot("2025", START).effectiveSeason()).isEqualTo("2025");
    }

    @Test
    void effectiveSeasonFallsBackToStartYearInShanghai() {
        assertThat(snapshot(null, START).effectiveSeason()).isEqualTo("2026");
        assertThat(snapshot("", START).effectiveSeason()).isEqualTo("2026");
        // UTC 2025-12-31T16:00Z 在上海已是 2026 年。
        assertThat(snapshot(null, ShanghaiTime.parseLenient("2025-12-31T16:00:00Z")).effectiveSeason())
                .isEqualTo("2026");
    }

    @Test
    void effectiveSeasonIsNullWithoutSeasonOrStart() {
        assertThat(snapshot(null, null).effectiveSeason()).isNull();
    }

    @Test
    void adminRegistrationOpenOnlyBeforeStart() {
        for (int status : List.of(0, 1, 2)) {
            assertThat(snapshotWithStatus(status).adminRegistrationOpen()).isTrue();
        }
        for (int status : List.of(3, 4, 5, 6)) {
            assertThat(snapshotWithStatus(status).adminRegistrationOpen()).isFalse();
        }
        assertThat(snapshotWithStatus(null).adminRegistrationOpen()).isFalse();
    }

    @Test
    void autoGroupEligibleRequiresLockedInternalAndFutureStart() {
        LocalDateTime now = START.minusHours(1);
        assertThat(snapshotWithStatus(2).autoGroupEligible(now)).isTrue();
        assertThat(snapshotWithStatus(1).autoGroupEligible(now)).isFalse();
        assertThat(snapshotWithStatus(null).autoGroupEligible(now)).isFalse();
        assertThat(snapshotWithStatus(2).autoGroupEligible(START)).isFalse();
        assertThat(snapshotWithStatus(2).autoGroupEligible(START.plusHours(1))).isFalse();
        assertThat(snapshotWithTypeAndStatus(2, 2).autoGroupEligible(now)).isTrue();
        assertThat(snapshotWithTypeAndStatus(0, 2).autoGroupEligible(now)).isFalse();
    }

    private static MatchSnapshot snapshot(String season, LocalDateTime startAt) {
        return new MatchSnapshot(1L, 1L, "测试", startAt, startAt, null, null, 30, 4, 2,
                "场地", 4, "橙队", "兰队", null, season, 1, null, true, null, null);
    }

    private static MatchSnapshot snapshotWithStatus(Integer status) {
        return new MatchSnapshot(1L, 1L, "测试", START, START, null, null, 30, 4, 2,
                "场地", status, "橙队", "兰队", null, "2026", 1, null, true, null, null);
    }

    private static MatchSnapshot snapshotWithTypeAndStatus(int type, Integer status) {
        return new MatchSnapshot(1L, 1L, "测试", START, START, null, null, 30, 4, 2,
                "场地", status, "橙队", "兰队", null, "2026", type, null, true, null, null);
    }
}
