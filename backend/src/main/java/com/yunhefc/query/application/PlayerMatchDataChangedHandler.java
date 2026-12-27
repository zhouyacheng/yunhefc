package com.yunhefc.query.application;

import com.yunhefc.contracts.messaging.PlayerMatchDataChangedEvent;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * P-254 相互配合快照刷新：移除事务提交后立即重算该队快照与缓存；失败只告警，由既有任务兜底。
 */
@Component("cooperationPlayerMatchDataChangedHandler")
@RequiredArgsConstructor
public class PlayerMatchDataChangedHandler {

    private static final Logger log = LoggerFactory.getLogger(PlayerMatchDataChangedHandler.class);

    private final CooperationApplicationService cooperationApplicationService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPlayerMatchDataChanged(PlayerMatchDataChangedEvent event) {
        try {
            cooperationApplicationService.refreshForTeam(event.teamId());
        } catch (RuntimeException ex) {
            log.warn("cooperation refresh failed after player match data changed, teamId={}, "
                    + "matchId={}", event.teamId(), event.matchId(), ex);
        }
    }
}
