package com.yunhefc.stats.application;

import com.yunhefc.contracts.messaging.PlayerMatchDataChangedEvent;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * P-254 统计汇总刷新：移除事务提交后立即重算该队排行榜汇总；失败只告警，由既有汇总任务兜底。
 */
@Component("statsPlayerMatchDataChangedHandler")
@RequiredArgsConstructor
public class PlayerMatchDataChangedHandler {

    private static final Logger log = LoggerFactory.getLogger(PlayerMatchDataChangedHandler.class);

    private final StatsRollupApplicationService statsRollupApplicationService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPlayerMatchDataChanged(PlayerMatchDataChangedEvent event) {
        try {
            statsRollupApplicationService.rollUpTeam(event.teamId());
        } catch (RuntimeException ex) {
            log.warn("stats refresh failed after player match data changed, teamId={}, matchId={}",
                    event.teamId(), event.matchId(), ex);
        }
    }
}
