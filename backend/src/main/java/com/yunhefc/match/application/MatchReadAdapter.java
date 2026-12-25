package com.yunhefc.match.application;

import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.match.domain.MatchStatus;
import com.yunhefc.match.domain.MatchType;
import com.yunhefc.match.domain.TeamMatch;
import com.yunhefc.match.infrastructure.TeamMatchMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class MatchReadAdapter implements MatchReadPort {

    private final TeamMatchMapper teamMatchMapper;

    @Override
    public Optional<MatchSnapshot> findById(Long matchId) {
        return Optional.ofNullable(teamMatchMapper.selectById(matchId)).map(MatchReadAdapter::toSnapshot);
    }

    @Override
    public Optional<MatchSnapshot> findByIdForUpdate(Long matchId, Long teamId) {
        return Optional.ofNullable(teamMatchMapper.selectByIdForUpdate(matchId, teamId))
                .map(MatchReadAdapter::toSnapshot);
    }

    @Override
    public List<MatchSnapshot> findByIds(Collection<Long> matchIds) {
        if (matchIds == null || matchIds.isEmpty()) {
            return List.of();
        }
        return teamMatchMapper.selectBatchIds(matchIds).stream()
                .map(MatchReadAdapter::toSnapshot)
                .toList();
    }

    @Override
    public List<MatchSnapshot> findFinishedBefore(LocalDateTime cutoff) {
        return teamMatchMapper.selectFinishedBefore(MatchStatus.FINISHED.code(), cutoff).stream()
                .map(MatchReadAdapter::toSnapshot)
                .toList();
    }

    @Override
    public List<MatchSnapshot> findRollupMatches(Long teamId) {
        return teamMatchMapper.selectRollupMatches(teamId, MatchStatus.CANCELLED.code()).stream()
                .map(MatchReadAdapter::toSnapshot)
                .toList();
    }

    @Override
    public Optional<MatchSnapshot> lockForGrouping(Long matchId, Long teamId) {
        return findByIdForUpdate(matchId, teamId);
    }

    @Override
    public List<MatchSnapshot> findLockedInternalMatches(Long teamId, LocalDateTime now) {
        return teamMatchMapper.selectLockedInternalMatches(teamId,
                        MatchStatus.LOCKED.code(), MatchType.INTERNAL.code(),
                        MatchType.TRAINING.code(), now).stream()
                .map(MatchReadAdapter::toSnapshot)
                .toList();
    }

    static MatchSnapshot toSnapshot(TeamMatch match) {
        return new MatchSnapshot(
                match.getId(),
                match.getTeamId(),
                match.getTitle(),
                match.getStartAt(),
                match.getEndAt(),
                match.getSignupDeadline(),
                match.getCancelLock(),
                match.getCapacity(),
                match.getGuestCapacity(),
                match.getWaitlistCapacity(),
                match.getVenue(),
                match.getStatus().code(),
                match.getHomeTeamName(),
                match.getAwayTeamName(),
                match.getStatusUpdatedAt(),
                match.getSeason(),
                match.getType().code(),
                match.getOurSide() == null ? null : match.getOurSide().code(),
                match.getIncludeGuests(),
                match.getSeasonMatchNo(),
                match.getTotalMatchNo());
    }
}
