package com.yunhefc.fixedgroup.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FixedGroupRankingTest {

    @Test
    void ordersByAttendanceCountThenAttendanceRateThenStarWhenCountsTie() {
        List<FixedGroupPlayerStat> stats = List.of(
                stat(1).attendance(6, 10, "0.6000").star("3.00").build(),
                stat(2).attendance(5, 8, "0.6250").star("3.00").build(),
                stat(3).attendance(6, 12, "0.5000").star("3.00").build(),
                stat(4).attendance(6, 10, "0.6000").star("4.00").build());

        List<FixedGroupRankedPlayer> ranked = FixedGroupRanking.rank(stats, 7L);

        assertThat(ranked).extracting(player -> player.player().playerId())
                .containsExactly(4L, 1L, 3L, 2L);
    }

    @Test
    void ordersByAttendanceRateStarWinRateThenGoalsPlusAssistsWhenCountsTie() {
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
        return stat(playerId).attendance(0, 0, attendanceRate).star(star).winRate(winRate)
                .goals(goals, assists).build();
    }

    private static PlayerStatBuilder stat(long playerId) {
        return new PlayerStatBuilder(playerId);
    }

    private static final class PlayerStatBuilder {
        private final long playerId;
        private int attendancePresent;
        private int attendanceTotal;
        private BigDecimal attendanceRate = BigDecimal.ZERO;
        private BigDecimal star = new BigDecimal("3.00");
        private BigDecimal winRate;
        private int goals;
        private int assists;

        private PlayerStatBuilder(long playerId) {
            this.playerId = playerId;
        }

        PlayerStatBuilder attendance(int present, int total, String rate) {
            this.attendancePresent = present;
            this.attendanceTotal = total;
            this.attendanceRate = new BigDecimal(rate);
            return this;
        }

        PlayerStatBuilder star(String value) {
            this.star = new BigDecimal(value);
            return this;
        }

        PlayerStatBuilder winRate(String value) {
            this.winRate = value == null ? null : new BigDecimal(value);
            return this;
        }

        PlayerStatBuilder goals(int goals, int assists) {
            this.goals = goals;
            this.assists = assists;
            return this;
        }

        FixedGroupPlayerStat build() {
            return new FixedGroupPlayerStat(playerId, attendancePresent, attendanceTotal,
                    attendanceRate, star, winRate, goals, assists, 1, null, null);
        }
    }
}
