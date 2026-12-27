package com.yunhefc.contracts.messaging;

/**
 * P-254 已结束比赛移除球员后的进程内领域事件：由 stats/query 监听器在移除事务提交后重算读模型。
 * 该事件走 Spring 事务事件（@TransactionalEventListener），不经 Outbox；失败由既有 Quartz 任务兜底。
 */
public record PlayerMatchDataChangedEvent(Long teamId, Long matchId, Long playerId) {
}
