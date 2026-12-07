package com.yunhefc.fixedgroup.application;

import com.yunhefc.contracts.attendance.AttendanceReadPort;
import com.yunhefc.contracts.attendance.AttendanceSnapshot;
import com.yunhefc.contracts.event.EventStatsReadPort;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.grouping.GroupingReadPort;
import com.yunhefc.contracts.grouping.SavedGroupingSnapshot;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.match.MatchSummaryReadPort;
import com.yunhefc.contracts.match.MatchSummarySnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerRosterSnapshot;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.fixedgroup.domain.FixedGroupMatchScore;
import com.yunhefc.fixedgroup.domain.FixedGroupPlayerStat;
import com.yunhefc.fixedgroup.domain.FixedGroupRanking;
import com.yunhefc.fixedgroup.domain.FixedGroupRosterPlayer;
import com.yunhefc.fixedgroup.domain.FixedGroupStatsAggregator;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 季度统计编排：一次性批量读取比赛/考勤/事件/分组/比分与在册名单，计算统计并排名。
 *
 * <p>只读各域 contracts 端口，不读 {@code player_stats_summary}、不写比赛/考勤/事件表；
 * 种子为空时用 {@link SecureRandom} 生成，由调用方（草稿生成）落库。
 */
@Service
@RequiredArgsConstructor
public class FixedGroupStatisticsApplicationService {

    private static final SecureRandom SEED_SOURCE = new SecureRandom();

    private final TeamReadPort teamReadPort;
    private final PlayerReadPort playerReadPort;
    private final MatchReadPort matchReadPort;
    private final AttendanceReadPort attendanceReadPort;
    private final EventStatsReadPort eventStatsReadPort;
    private final GroupingReadPort groupingReadPort;
    private final MatchSummaryReadPort matchSummaryReadPort;

    /**
     * @param seed 并列抽签种子；为空表示生成新种子
     */
    @Transactional(readOnly = true)
    public FixedGroupStatisticsResult compute(FixedGroupWindow window, Long seed) {
        Objects.requireNonNull(window, "window");
        long effectiveSeed = seed == null ? SEED_SOURCE.nextLong() : seed;
        Long teamId = teamReadPort.currentTeamId();

        List<PlayerRosterSnapshot> roster = playerReadPort.findActiveRoster(teamId);
        List<MatchSnapshot> matches = FixedGroupStatsAggregator.eligibleMatches(
                window, matchReadPort.findRollupMatches(teamId));
        List<Long> matchIds = matches.stream().map(MatchSnapshot::id).toList();
        List<Long> internalMatchIds = matches.stream()
                .filter(MatchSnapshot::internal)
                .map(MatchSnapshot::id)
                .toList();

        List<AttendanceSnapshot> attendance = matchIds.isEmpty()
                ? List.of() : attendanceReadPort.findByMatchIds(matchIds);
        List<EventStatsSnapshot> events = matchIds.isEmpty()
                ? List.of() : eventStatsReadPort.findByMatchIds(matchIds);
        Map<Long, SavedGroupingSnapshot> groupings = internalMatchIds.isEmpty()
                ? Map.of() : groupingReadPort.findSavedByMatchIds(internalMatchIds);
        Map<Long, FixedGroupMatchScore> scores = internalMatchIds.isEmpty()
                ? Map.of() : internalScores(teamId, internalMatchIds);

        List<FixedGroupPlayerStat> stats = FixedGroupStatsAggregator.aggregate(
                window, toRosterPlayers(roster), matches, attendance, events, groupings, scores);
        return new FixedGroupStatisticsResult(
                window, effectiveSeed, FixedGroupRanking.rank(stats, effectiveSeed));
    }

    private static List<FixedGroupRosterPlayer> toRosterPlayers(List<PlayerRosterSnapshot> roster) {
        return roster.stream()
                .map(player -> new FixedGroupRosterPlayer(
                        player.id(),
                        player.skill(),
                        player.position(),
                        player.secondaryPosition(),
                        player.thirdPosition(),
                        player.joinedAt()))
                .toList();
    }

    private Map<Long, FixedGroupMatchScore> internalScores(Long teamId, List<Long> matchIds) {
        return matchSummaryReadPort.findSummaries(matchIds, teamId).values().stream()
                .collect(Collectors.toMap(
                        MatchSummarySnapshot::id,
                        summary -> new FixedGroupMatchScore(
                                summary.scoreHome(), summary.scoreAway())));
    }
}
