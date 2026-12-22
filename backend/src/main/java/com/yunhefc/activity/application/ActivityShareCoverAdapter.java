package com.yunhefc.activity.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunhefc.activity.domain.ActivityRules;
import com.yunhefc.activity.domain.TeamActivity;
import com.yunhefc.activity.infrastructure.ActivitySignupMapper;
import com.yunhefc.activity.infrastructure.TeamActivityMapper;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.activity.ActivityShareCoverPort;
import com.yunhefc.contracts.activity.ActivityShareCoverSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class ActivityShareCoverAdapter implements ActivityShareCoverPort {

    private final TeamActivityMapper teamActivityMapper;
    private final ActivitySignupMapper activitySignupMapper;

    @Override
    public Optional<ActivityShareCoverSnapshot> findForCover(Long teamId, Long activityId) {
        TeamActivity activity = teamActivityMapper.selectOne(new LambdaQueryWrapper<TeamActivity>()
                .eq(TeamActivity::getId, activityId)
                .eq(TeamActivity::getTeamId, teamId));
        if (activity == null) {
            return Optional.empty();
        }
        int signupCount = activitySignupMapper.countActive(activityId);
        return Optional.of(new ActivityShareCoverSnapshot(
                activity.getId(),
                activity.getTitle(),
                activity.getStartAt(),
                activity.getEndAt(),
                activity.getLocation(),
                activity.getSignupDeadline(),
                signupCount,
                activity.getCapacity(),
                activity.getCostPerPerson(),
                ActivityRules.signupOpen(activity, signupCount, ShanghaiTime.now())));
    }
}
