package com.yunhefc.stats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.yunhefc.contracts.stats.SeasonGoalsAssists;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

@ExtendWith(MockitoExtension.class)
class StatsSeasonReadAdapterTest {

    private static final long TEAM_ID = 1L;

    @Mock
    private StatsSummaryReader summaryReader;

    @InjectMocks
    private StatsSeasonReadAdapter adapter;

    private final String currentYear = StatsSeasonResolver.current();
    private final String previousYear = String.valueOf(Integer.parseInt(currentYear) - 1);
    private final String futureYear = String.valueOf(Integer.parseInt(currentYear) + 1);

    @Test
    void aggregatesRosterPlayersBySeasonAndExcludesFutureAndDepartedSeasons() {
        String departedSeason = String.valueOf(Integer.parseInt(currentYear) - 2);
        when(summaryReader.seasons(TEAM_ID))
                .thenReturn(List.of(futureYear, currentYear, previousYear, departedSeason));
        when(summaryReader.load(eq(TEAM_ID), anyCollection())).thenReturn(List.of(
                row(1L, previousYear, 2, 1),
                row(2L, previousYear, 5, 4),
                row(2L, departedSeason, 9, 9),
                row(1L, futureYear, 7, 7)));

        List<SeasonGoalsAssists> rows = adapter.seasonGoalsAssists(TEAM_ID, List.of(1L));

        assertThat(rows)
                .extracting(SeasonGoalsAssists::season, SeasonGoalsAssists::goals,
                        SeasonGoalsAssists::assists)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(previousYear, 2, 1),
                        org.assertj.core.groups.Tuple.tuple(currentYear, 0, 0));
    }

    @Test
    void zeroFillsCurrentSeasonWhenSummaryHasNoRows() {
        when(summaryReader.seasons(TEAM_ID)).thenReturn(List.of());
        when(summaryReader.load(eq(TEAM_ID), anyCollection())).thenReturn(List.of());

        List<SeasonGoalsAssists> rows = adapter.seasonGoalsAssists(TEAM_ID, List.of(1L));

        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().season()).isEqualTo(currentYear);
        assertThat(rows.getFirst().goals()).isZero();
        assertThat(rows.getFirst().assists()).isZero();
    }

    private static PlayerStatsRow row(Long playerId, String season, int goals, int assists) {
        return new PlayerStatsRow(playerId, season, 1, goals, assists, 0, 0, 0, null);
    }
}
