package com.yunhefc.registration.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.match.MatchRegistrationContextPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.registration.RegistrationLifecyclePort;
import com.yunhefc.registration.domain.Registration;
import com.yunhefc.registration.infrastructure.RegistrationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RegistrationLifecycleApplicationService implements RegistrationLifecyclePort {

    private final RegistrationMapper registrationMapper;
    private final MatchRegistrationContextPort matchRegistrationContextPort;
    private final RegistrationCancellationService registrationCancellationService;

    /**
     * P-05 注销编排：账号行已被排他锁定；先按主键升序锁定全部未开赛比赛行，再以当前读扫描
     * 有效报名并取消。报名/取消都先取账号共享锁，同一账号不会与注销交错；不同账号只在
     * 比赛行上单向等待，且注销不在持有报名行时等待比赛，避免与递补相互死锁。
     */
    @Override
    @Transactional
    public void cancelActiveForDisabledPlayer(Long teamId, Long playerId, Long cancelledBy) {
        Map<Long, MatchSnapshot> cancellable = matchRegistrationContextPort
                .lockNotStartedMatches(teamId).stream()
                .collect(Collectors.toMap(MatchSnapshot::id, Function.identity()));
        List<Registration> active = registrationMapper.selectActiveByPlayerIdForUpdate(playerId);
        if (active.isEmpty()) {
            return;
        }

        LocalDateTime now = ShanghaiTime.now();
        for (Registration registration : active) {
            MatchSnapshot match = cancellable.get(registration.getMatchId());
            if (match != null) {
                registrationCancellationService.cancelAndPromote(
                        registration, cancelledBy, now, match);
            }
        }
    }

    /**
     * P-182 比赛删除级联：比赛行已锁定，伪删除该场全部报名（不做递补与通知）。
     */
    @Transactional
    public void deleteByLockedMatch(Long matchId) {
        registrationMapper.delete(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getMatchId, matchId));
    }
}
