package com.yunhefc.query.application;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.player.PlayerPublicSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.infra.storage.AvatarUrlSigner;
import com.yunhefc.query.dto.TeamPlayerDtos.TeamPlayerView;
import com.yunhefc.query.dto.TeamPlayerDtos.TeamPlayersView;
import com.yunhefc.stats.application.RosterStats;
import com.yunhefc.stats.application.StatsQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * 球队页球员预览：球员域公开名单与统计汇总的跨域只读组合。
 */
@Service
@RequiredArgsConstructor
public class TeamPlayersApplicationService {

    private static final List<Integer> POSITION_ORDER = List.of(
            Position.FORWARD.code(),
            Position.MIDFIELDER.code(),
            Position.DEFENDER.code(),
            Position.GOALKEEPER.code());

    private final TeamReadPort teamReadPort;
    private final StatsQueryService statsQueryService;
    private final MatchReadPort matchReadPort;
    private final RegistrationReadPort registrationReadPort;
    private final AvatarUrlSigner avatarUrlSigner;

    @Transactional(readOnly = true)
    public TeamPlayersView list(String requestedSeason, Integer limit, boolean all) {
        int perGroup = all ? Integer.MAX_VALUE : validateLimit(limit);
        Long teamId = teamReadPort.currentTeamId();
        String season = statsQueryService.resolveSeason(requestedSeason);
        List<RosterStats> roster = statsQueryService.rosterStats(teamId, season);
        Map<Long, Integer> matchCounts = loadMatchCounts(teamId, season);

        Comparator<RosterStats> order = Comparator
                .comparingInt((RosterStats row) ->
                        matchCounts.getOrDefault(row.player().id(), 0))
                .reversed()
                .thenComparing(row -> row.player().jersey(), Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(row -> row.player().id());

        List<TeamPlayerView> items = new ArrayList<>();
        for (int position : POSITION_ORDER) {
            roster.stream()
                    .filter(row -> row.player().position() == position)
                    .sorted(order)
                    .limit(perGroup)
                    .map(row -> toView(row, matchCounts.getOrDefault(row.player().id(), 0)))
                    .forEach(items::add);
        }
        return new TeamPlayersView(items, roster.size());
    }

    private int validateLimit(Integer limit) {
        int value = limit == null ? 10 : limit;
        if (value < 1 || value > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "limit 必须为 1–100");
        }
        return value;
    }

    private Map<Long, Integer> loadMatchCounts(Long teamId, String season) {
        List<Long> matchIds = matchReadPort.findRollupMatches(teamId).stream()
                .filter(match -> match.finishedInSeason(season))
                .map(MatchSnapshot::id)
                .toList();
        Map<Long, Integer> counts = new HashMap<>();
        registrationReadPort.findConfirmedPlayerIdsByMatchIds(matchIds).values().forEach(playerIds ->
                new HashSet<>(playerIds).forEach(playerId -> counts.merge(playerId, 1, Integer::sum)));
        return counts;
    }

    private TeamPlayerView toView(RosterStats row, int matchCount) {
        PlayerPublicSnapshot player = row.player();
        return PlayerViewFields.teamPlayer(
                PlayerViewFields.profile(player, avatarUrlSigner),
                player.type(),
                PlayerType.of(player.type()).label(),
                row.stats().appearances(),
                matchCount);
    }
}
