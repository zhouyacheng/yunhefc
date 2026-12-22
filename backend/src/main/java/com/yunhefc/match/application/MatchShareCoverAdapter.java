package com.yunhefc.match.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunhefc.contracts.match.MatchShareCoverPort;
import com.yunhefc.contracts.match.MatchShareCoverSnapshot;
import com.yunhefc.contracts.registration.RegistrationQueueCounts;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.match.domain.TeamMatch;
import com.yunhefc.match.infrastructure.TeamMatchMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class MatchShareCoverAdapter implements MatchShareCoverPort {

    private final TeamMatchMapper teamMatchMapper;
    private final RegistrationReadPort registrationReadPort;

    @Override
    public Optional<MatchShareCoverSnapshot> findForCover(Long teamId, Long matchId) {
        TeamMatch match = teamMatchMapper.selectOne(new LambdaQueryWrapper<TeamMatch>()
                .eq(TeamMatch::getId, matchId)
                .eq(TeamMatch::getTeamId, teamId));
        if (match == null) {
            return Optional.empty();
        }
        int confirmedCount = registrationReadPort.queueCounts(List.of(matchId))
                .getOrDefault(matchId, RegistrationQueueCounts.EMPTY)
                .confirmedCount();
        return Optional.of(new MatchShareCoverSnapshot(
                match.getId(),
                match.getTitle(),
                match.getStartAt(),
                match.getEndAt(),
                match.getVenue(),
                match.getSignupDeadline(),
                confirmedCount,
                match.getCapacity(),
                match.getStatus() == null ? null : match.getStatus().code()));
    }
}
