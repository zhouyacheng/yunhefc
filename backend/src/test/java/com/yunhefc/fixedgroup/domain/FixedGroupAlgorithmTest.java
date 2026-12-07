package com.yunhefc.fixedgroup.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.fixedgroup.application.FixedGroupStatisticsResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FixedGroupAlgorithmTest {

    private static final long SEED = 42L;

    @Test
    void thirtyTwoPlayersProduceEightGroupsOfFourWithContinuousNumbers() {
        FixedGroupDraft draft = FixedGroupAlgorithm.assign(ranking(32), SEED);

        assertThat(draft.groupCount()).isEqualTo(8);
        assertThat(draft.groups()).hasSize(8);
        assertThat(draft.groups()).extracting(FixedGroupDraft.FixedGroupDraftGroup::groupNo)
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
        assertThat(draft.groups()).allSatisfy(group ->
                assertThat(group.playerIds()).hasSize(4));
        assertThat(draft.pool()).isEmpty();
        assertThat(allPlayerIds(draft)).hasSize(32).containsExactlyInAnyOrderElementsOf(ids(1, 32));
    }

    @Test
    void capsFixedGroupsAtThirtyTwoAndPutsRestInPool() {
        FixedGroupDraft draft = FixedGroupAlgorithm.assign(ranking(40), SEED);

        assertThat(draft.groupCount()).isEqualTo(8);
        assertThat(draft.pool()).hasSize(8);
        assertThat(allPlayerIds(draft)).hasSize(40)
                .containsExactlyInAnyOrderElementsOf(ids(1, 40));
    }

    @Test
    void eightToFifteenPlayersUseTwoGroupsAndLeaveRestInPool() {
        FixedGroupDraft ten = FixedGroupAlgorithm.assign(ranking(10), SEED);

        assertThat(ten.groupCount()).isEqualTo(2);
        assertThat(ten.groups()).hasSize(2);
        assertThat(ten.pool()).hasSize(2);
        assertThat(allPlayerIds(ten)).hasSize(10)
                .containsExactlyInAnyOrderElementsOf(ids(1, 10));
    }

    @Test
    void rejectsRosterBelowTwoGroups() {
        assertThatThrownBy(() -> FixedGroupAlgorithm.assign(ranking(7), SEED))
                .isInstanceOf(BusinessException.class)
                .satisfies(exception -> assertThat(((BusinessException) exception).errorCode())
                        .isEqualTo(ErrorCode.FIXED_GROUP_ROSTER_INVALID));
    }

    @Test
    void balancesDefenderMidfielderForwardGapsWhenFeasible() {
        // 蛇形初值让七组/八组缺少后卫与中场，局部搜索应把位置缺口压到 0。
        List<FixedGroupRankedPlayer> ranked = new ArrayList<>();
        int[] bandOne = {1, 1, 1, 1, 2, 2, 2, 2};
        int[] bandTwo = {0, 0, 1, 1, 1, 1, 1, 1};
        int[] bandThree = {3, 3, 3, 3, 3, 3, 3, 3};
        int[] bandFour = {0, 0, 0, 0, 2, 2, 2, 2};
        addBand(ranked, bandOne);
        addBand(ranked, bandTwo);
        addBand(ranked, bandThree);
        addBand(ranked, bandFour);

        FixedGroupDraft draft = FixedGroupAlgorithm.assign(ranked, SEED);
        List<FixedGroupMembership> memberships = memberships(draft);

        assertThat(FixedGroupWarnings.compute(draft.groupCount(), memberships, statsOf(ranked),
                Map.of())).noneMatch(warning -> warning.contains("缺少"));
    }

    @Test
    void doesNotWarnAboutGoalkeepersWhenNoGoalkeeperInFixedGroups() {
        List<FixedGroupRankedPlayer> ranked = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            ranked.add(ranked(index + 1, 1));
            ranked.add(ranked(index + 9, 2));
            ranked.add(ranked(index + 17, 3));
            ranked.add(ranked(index + 25, 1));
        }

        FixedGroupDraft draft = FixedGroupAlgorithm.assign(ranked, SEED);

        assertThat(FixedGroupWarnings.compute(draft.groupCount(), memberships(draft),
                statsOf(ranked), Map.of())).noneMatch(warning -> warning.contains("门将"));
    }

    @Test
    void sameSeedAndRankingProduceSameGrouping() {
        FixedGroupStatisticsResult first = statistics(FixedGroupRanking.rank(
                tiedStats(8), SEED));
        FixedGroupStatisticsResult second = statistics(FixedGroupRanking.rank(
                tiedStats(8), SEED));

        assertThat(FixedGroupAlgorithm.assign(first.ranking(), SEED).groups())
                .isEqualTo(FixedGroupAlgorithm.assign(second.ranking(), SEED).groups());
    }

    @Test
    void goldenThirtyTwoPlayersProduceFrozenGroupsAndWarnings() {
        List<FixedGroupRankedPlayer> ranked = ranking(32);

        FixedGroupDraft draft = FixedGroupAlgorithm.assign(ranked, SEED);

        assertThat(draft.groups())
                .extracting(FixedGroupDraft.FixedGroupDraftGroup::playerIds)
                .containsExactly(
                        List.of(13L, 27L, 32L, 18L),
                        List.of(14L, 5L, 3L, 12L),
                        List.of(23L, 21L, 22L, 4L),
                        List.of(10L, 31L, 8L, 9L),
                        List.of(24L, 6L, 25L, 19L),
                        List.of(15L, 28L, 17L, 26L),
                        List.of(20L, 29L, 2L, 7L),
                        List.of(30L, 1L, 16L, 11L));
        assertThat(draft.pool()).isEmpty();
        assertThat(FixedGroupWarnings.compute(draft.groupCount(), memberships(draft),
                statsOf(ranked), Map.of())).isEmpty();
    }

    @Test
    void differentSeedCanChangeGroupingWithoutRankingTies() {
        List<FixedGroupRankedPlayer> ranked = ranking(16);

        assertThat(FixedGroupAlgorithm.assign(ranked, 1L).groups())
                .isNotEqualTo(FixedGroupAlgorithm.assign(ranked, 2L).groups());
    }

    @Test
    void differentSeedCanChangeGroupingThroughRankingTies() {
        List<FixedGroupRankedPlayer> first = FixedGroupRanking.rank(tiedStats(8), 1L);
        List<FixedGroupRankedPlayer> second = FixedGroupRanking.rank(tiedStats(8), 2L);

        assertThat(FixedGroupAlgorithm.assign(first, 1L).groups())
                .isNotEqualTo(FixedGroupAlgorithm.assign(second, 2L).groups());
    }

    private static FixedGroupStatisticsResult statistics(List<FixedGroupRankedPlayer> ranking) {
        return new FixedGroupStatisticsResult(FixedGroupWindow.ofQuarter("2027Q1"), SEED, ranking);
    }

    private static List<FixedGroupRankedPlayer> ranking(int count) {
        List<FixedGroupPlayerStat> stats = IntStream.rangeClosed(1, count)
                .mapToObj(FixedGroupAlgorithmTest::stat)
                .toList();
        return FixedGroupRanking.rank(stats, SEED);
    }

    private static List<FixedGroupPlayerStat> tiedStats(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(id -> new FixedGroupPlayerStat((long) id, 1, 1,
                        new BigDecimal("1.0000"), new BigDecimal("3.00"), null, 0, 0, 1, 2, 3))
                .toList();
    }

    private static FixedGroupPlayerStat stat(long id) {
        int position = (int) ((id - 1) % 4);
        return new FixedGroupPlayerStat(id, 1, 1, new BigDecimal("1.0000"),
                new BigDecimal("3.00"), null, 0, 0,
                position, (position + 1) % 4, (position + 2) % 4);
    }

    private static void addBand(List<FixedGroupRankedPlayer> ranked, int[] positions) {
        for (int position : positions) {
            ranked.add(ranked(ranked.size() + 1, position));
        }
    }

    private static FixedGroupRankedPlayer ranked(int rankNo, int position) {
        return new FixedGroupRankedPlayer(rankNo, new FixedGroupPlayerStat(
                (long) rankNo, 1, 1, new BigDecimal("1.0000"), new BigDecimal("3.00"),
                null, 0, 0, position, (position + 1) % 4, (position + 2) % 4));
    }

    private static List<FixedGroupMembership> memberships(FixedGroupDraft draft) {
        List<FixedGroupMembership> memberships = new ArrayList<>();
        for (FixedGroupDraft.FixedGroupDraftGroup group : draft.groups()) {
            group.playerIds().forEach(playerId ->
                    memberships.add(new FixedGroupMembership(group.groupNo(), playerId)));
        }
        return memberships;
    }

    private static Map<Long, FixedGroupPlayerStat> statsOf(List<FixedGroupRankedPlayer> ranking) {
        Map<Long, FixedGroupPlayerStat> stats = new HashMap<>();
        ranking.forEach(player -> stats.put(player.player().playerId(), player.player()));
        return stats;
    }

    private static List<Long> allPlayerIds(FixedGroupDraft draft) {
        List<Long> ids = new ArrayList<>();
        draft.groups().forEach(group -> ids.addAll(group.playerIds()));
        ids.addAll(draft.pool());
        return ids;
    }

    private static Set<Long> ids(int from, int to) {
        Set<Long> ids = new HashSet<>();
        for (long id = from; id <= to; id++) {
            ids.add(id);
        }
        return ids;
    }
}
