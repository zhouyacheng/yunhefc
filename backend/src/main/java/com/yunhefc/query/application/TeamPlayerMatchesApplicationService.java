package com.yunhefc.query.application;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.event.EventStatsReadPort;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.match.MatchSummaryReadPort;
import com.yunhefc.contracts.match.MatchSummarySnapshot;
import com.yunhefc.contracts.player.PlayerPublicSnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.contracts.registration.RegistrationSnapshot;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.infra.storage.AvatarUrlSigner;
import com.yunhefc.query.dto.TeamPlayerDtos.PlayerIdentityView;
import com.yunhefc.query.dto.TeamPlayerDtos.PlayerMatchesView;
import com.yunhefc.query.dto.TeamPlayerDtos.PlayerMatchView;
import com.yunhefc.stats.application.StatsQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 球员个人比赛数据：公开名单、报名、比赛摘要与事件读模型的跨域只读组合。
 */
@Service
@RequiredArgsConstructor
public class TeamPlayerMatchesApplicationService {

    private final TeamReadPort teamReadPort;
    private final PlayerReadPort playerReadPort;
    private final RegistrationReadPort registrationReadPort;
    private final MatchSummaryReadPort matchSummaryReadPort;
    private final EventStatsReadPort eventStatsReadPort;
    private final StatsQueryService statsQueryService;
    private final AvatarUrlSigner avatarUrlSigner;

    @Transactional(readOnly = true)
    public PlayerMatchesView list(Long playerId, String requestedSeason) {
        String season = statsQueryService.resolveSeason(requestedSeason);
        Long teamId = teamReadPort.currentTeamId();

        // 公开名单口径与 PLR-01 一致：正式且账号 ACTIVE。
        PlayerPublicSnapshot player = playerReadPort.findPublicRoster(teamId).stream()
                .filter(row -> row.id().equals(playerId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "球员不存在"));

        List<Long> matchIds = registrationReadPort.findLatestByPlayer(playerId).stream()
                .filter(RegistrationSnapshot::confirmed)
                .map(RegistrationSnapshot::matchId)
                .toList();
        Map<Long, MatchSummarySnapshot> summaries = matchSummaryReadPort.findSummaries(matchIds, teamId);

        List<MatchSummarySnapshot> matches = summaries.values().stream()
                .filter(match -> match.finishedInSeason(season))
                .sorted(Comparator.comparing(MatchSummarySnapshot::startAt, Comparator.reverseOrder())
                        .thenComparing(MatchSummarySnapshot::id, Comparator.reverseOrder()))
                .toList();

        Map<Long, List<EventStatsSnapshot>> events = eventStatsReadPort.findByMatchIds(
                        matches.stream().map(MatchSummarySnapshot::id).toList())
                .stream()
                .collect(Collectors.groupingBy(EventStatsSnapshot::matchId));

        List<PlayerMatchView> items = new ArrayList<>();
        for (MatchSummarySnapshot match : matches) {
            int goals = 0;
            int assists = 0;
            for (EventStatsSnapshot event : events.getOrDefault(match.id(), List.of())) {
                if (event.personalGoal() && playerId.equals(event.playerId())) {
                    goals++;
                }
                if (event.assistedBy(playerId)) {
                    assists++;
                }
            }
            items.add(new PlayerMatchView(
                    match.id(),
                    match.startAt(),
                    match.effectiveSeason(),
                    match.seasonMatchNo(),
                    match.totalMatchNo(),
                    match.homeTeamName(),
                    match.awayTeamName(),
                    match.scoreHome(),
                    match.scoreAway(),
                    goals,
                    assists));
        }

        return new PlayerMatchesView(toIdentity(player), season, items);
    }

    private PlayerIdentityView toIdentity(PlayerPublicSnapshot player) {
        return PlayerViewFields.identity(PlayerViewFields.profile(player, avatarUrlSigner));
    }
}
