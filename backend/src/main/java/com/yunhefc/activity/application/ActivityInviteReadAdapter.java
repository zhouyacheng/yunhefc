package com.yunhefc.activity.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunhefc.activity.domain.TeamActivity;
import com.yunhefc.activity.infrastructure.ActivitySignupCountRow;
import com.yunhefc.activity.infrastructure.ActivitySignupMapper;
import com.yunhefc.activity.infrastructure.TeamActivityMapper;
import com.yunhefc.contracts.activity.ActivityInviteReadPort;
import com.yunhefc.contracts.activity.ActivityInviteSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ActivityInviteReadAdapter implements ActivityInviteReadPort {

    private final TeamActivityMapper teamActivityMapper;
    private final ActivitySignupMapper activitySignupMapper;

    @Override
    public Optional<ActivityInviteSnapshot> findForInvite(Long teamId, Long activityId) {
        TeamActivity activity = teamActivityMapper.selectOne(new LambdaQueryWrapper<TeamActivity>()
                .eq(TeamActivity::getId, activityId)
                .eq(TeamActivity::getTeamId, teamId));
        if (activity == null) {
            return Optional.empty();
        }
        return Optional.of(toSnapshot(activity, activitySignupMapper.countActive(activityId)));
    }

    @Override
    public Map<Long, ActivityInviteSnapshot> findForDisplay(Long teamId, Collection<Long> activityIds) {
        return toSnapshots(teamActivityMapper.selectByIdsIncludingDeleted(teamId, activityIds));
    }

    @Override
    public Map<Long, ActivityInviteSnapshot> findActiveForDisplay(
            Long teamId, Collection<Long> activityIds) {
        return toSnapshots(teamActivityMapper.selectActiveByIds(teamId, activityIds));
    }

    private Map<Long, ActivityInviteSnapshot> toSnapshots(List<TeamActivity> activities) {
        if (activities.isEmpty()) {
            return Map.of();
        }
        List<Long> activityIds = activities.stream().map(TeamActivity::getId).toList();
        Map<Long, Integer> counts = activitySignupMapper.selectActiveCounts(activityIds).stream()
                .collect(Collectors.toMap(ActivitySignupCountRow::getActivityId,
                        ActivitySignupCountRow::getSignupCount));
        return activities.stream()
                .map(activity -> toSnapshot(activity, counts.getOrDefault(activity.getId(), 0)))
                .collect(Collectors.toMap(ActivityInviteSnapshot::id, Function.identity()));
    }

    private static ActivityInviteSnapshot toSnapshot(TeamActivity activity, int signupCount) {
        return new ActivityInviteSnapshot(
                activity.getId(),
                activity.getTitle(),
                activity.getType().code(),
                activity.getType().label(),
                activity.getStartAt(),
                activity.getEndAt(),
                activity.getSignupDeadline(),
                activity.getCapacity(),
                signupCount,
                activity.getLocation(),
                activity.getStatus().code(),
                activity.getStatus().label());
    }
}
