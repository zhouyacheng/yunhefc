package com.yunhefc.stats.application;

import com.yunhefc.stats.domain.PlayerStatsImport;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 历史排行榜导入数据审计快照；无 PII，不脱敏。
 */
final class StatsImportAuditSnapshot {

    private StatsImportAuditSnapshot() {
    }

    static Map<String, Object> of(PlayerStatsImport row) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("playerId", row.getPlayerId());
        snapshot.put("season", row.getSeason());
        snapshot.put("source", row.getSource());
        snapshot.put("legacyPlayerId", row.getLegacyPlayerId());
        snapshot.put("appearances", row.getAppearances());
        snapshot.put("goals", row.getGoals());
        snapshot.put("assists", row.getAssists());
        snapshot.put("importedAt", row.getImportedAt());
        return snapshot;
    }

    static Map<String, Object> deleted(PlayerStatsImport row) {
        Map<String, Object> snapshot = of(row);
        snapshot.put("deleted", true);
        return snapshot;
    }
}
