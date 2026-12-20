package com.yunhefc.stats.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yunhefc.common.api.PresenceTrackedRequest;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 历史排行榜导入数据接口对象（05 §3.14 STA-04~07）。
 */
public final class StatsImportDtos {

    private StatsImportDtos() {
    }

    public record StatsImportAdminSummary(
            Long id,
            Long playerId,
            String playerName,
            Integer playerJersey,
            String season,
            String source,
            String legacyPlayerId,
            int appearances,
            int goals,
            int assists,
            LocalDateTime importedAt,
            Long createdBy,
            String createdByName,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    public record StatsImportDeleteResult(boolean deleted) {
    }

    public record StatsImportCreateRequest(
            Long playerId,
            String season,
            String source,
            String legacyPlayerId,
            Integer appearances,
            Integer goals,
            Integer assists) {
    }

    /**
     * STA-06 部分更新：缺省字段不修改；显式 null 由规则层拒绝。
     */
    @Getter
    public static class StatsImportUpdateRequest extends PresenceTrackedRequest {

        private Long playerId;
        private String season;
        private String source;
        private String legacyPlayerId;
        private Integer appearances;
        private Integer goals;
        private Integer assists;

        @JsonProperty("playerId")
        public void setPlayerId(Long playerId) {
            markPresent("playerId");
            this.playerId = playerId;
        }

        @JsonProperty("season")
        public void setSeason(String season) {
            markPresent("season");
            this.season = season;
        }

        @JsonProperty("source")
        public void setSource(String source) {
            markPresent("source");
            this.source = source;
        }

        @JsonProperty("legacyPlayerId")
        public void setLegacyPlayerId(String legacyPlayerId) {
            markPresent("legacyPlayerId");
            this.legacyPlayerId = legacyPlayerId;
        }

        @JsonProperty("appearances")
        public void setAppearances(Integer appearances) {
            markPresent("appearances");
            this.appearances = appearances;
        }

        @JsonProperty("goals")
        public void setGoals(Integer goals) {
            markPresent("goals");
            this.goals = goals;
        }

        @JsonProperty("assists")
        public void setAssists(Integer assists) {
            markPresent("assists");
            this.assists = assists;
        }

        @JsonIgnore
        public boolean hasAnyField() {
            return !getPresentFields().isEmpty();
        }

        @JsonIgnore
        public boolean hasPlayerId() {
            return getPresentFields().contains("playerId");
        }

        @JsonIgnore
        public boolean hasSeason() {
            return getPresentFields().contains("season");
        }

        @JsonIgnore
        public boolean hasSource() {
            return getPresentFields().contains("source");
        }

        @JsonIgnore
        public boolean hasLegacyPlayerId() {
            return getPresentFields().contains("legacyPlayerId");
        }

        @JsonIgnore
        public boolean hasAppearances() {
            return getPresentFields().contains("appearances");
        }

        @JsonIgnore
        public boolean hasGoals() {
            return getPresentFields().contains("goals");
        }

        @JsonIgnore
        public boolean hasAssists() {
            return getPresentFields().contains("assists");
        }
    }
}
