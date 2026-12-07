package com.yunhefc.fixedgroup.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FixedGroupRankingTest {

    @Test
    void ordersByAttendanceStarWinRateThenGoalsPlusAssists() {
        List<FixedGroupPlayerStat> stats = List.of(
                stat(1, "0.9000", "3.00", null, 0, 0),
                stat(2, "0.8000", "4.00", "0.0000", 0, 0),
                stat(3, "0.8000", "4.00", "0.7000", 0, 0),
                stat(4, "0.8000", "4.00", "0.6000", 99, 0),
                stat(5, "0.8000", "4.00", "0.6000", 1, 2),
                stat(6, "0.8000", "4.00", "0.6000", 2, 1),
                stat(7, "0.8000", "4.00", "0.6000", 1, 1));

        List<FixedGroupRankedPlayer> ranked = FixedGroupRanking.rank(stats, 7L);

        assertThat(ranked).extracting(player -> player.player().playerId())
                .containsExactly(1L, 3L, 4L, 6L, 5L, 7L, 2L);
        assertThat(ranked).extracting(FixedGroupRankedPlayer::rankNo)
                .containsExactly(1, 2, 3, 4, 5, 6, 7);
    }

    @Test
    void fullyTiedPlayersUseSeedAndStayReproducible() {
        List<FixedGroupPlayerStat> stats = List.of(
                stat(1, "0.5000", "3.00", "0.5000", 1, 1),
                stat(2, "0.5000", "3.00", "0.5000", 1, 1),
                stat(3, "0.5000", "3.00", "0.5000", 1, 1));

        List<Long> first = ids(FixedGroupRanking.rank(stats, 11L));
        assertThat(ids(FixedGroupRanking.rank(stats, 11L))).isEqualTo(first);

        boolean differentOrderExists = false;
        for (long seed = 12L; seed < 200L; seed++) {
            if (!ids(FixedGroupRanking.rank(stats, seed)).equals(first)) {
                differentOrderExists = true;
                break;
            }
        }
        assertThat(differentOrderExists).isTrue();
    }

    @Test
    void inputOrderDoesNotAffectSeededResult() {
        List<FixedGroupPlayerStat> stats = new ArrayList<>(List.of(
                stat(1, "0.5000", "3.00", "0.5000", 1, 1),
                stat(2, "0.5000", "3.00", "0.5000", 1, 1),
                stat(3, "0.5000", "3.00", "0.5000", 1, 1)));
        List<Long> expected = ids(FixedGroupRanking.rank(stats, 21L));

        Collections.reverse(stats);
        assertThat(ids(FixedGroupRanking.rank(stats, 21L))).isEqualTo(expected);
    }

    @Test
    void randomTieDoesNotCrossStrictlyOrderedPlayers() {
        List<FixedGroupPlayerStat> stats = List.of(
                stat(1, "0.9000", "3.00", null, 0, 0),
                stat(2, "0.5000", "3.00", null, 0, 0),
                stat(3, "0.5000", "3.00", null, 0, 0));

        for (long seed = 0; seed < 20; seed++) {
            List<Long> ranked = ids(FixedGroupRanking.rank(stats, seed));
            assertThat(ranked.get(0)).isEqualTo(1L);
            assertThat(ranked.subList(1, 3)).containsExactlyInAnyOrder(2L, 3L);
        }
    }

    private static List<Long> ids(List<FixedGroupRankedPlayer> ranked) {
        return ranked.stream().map(player -> player.player().playerId()).toList();
    }

    private static FixedGroupPlayerStat stat(long playerId, String attendanceRate, String star,
                                             String winRate, int goals, int assists) {
        return new FixedGroupPlayerStat(playerId, 0, 0,
                new BigDecimal(attendanceRate), new BigDecimal(star),
                winRate == null ? null : new BigDecimal(winRate),
                goals, assists, 1, null, null);
    }
}
