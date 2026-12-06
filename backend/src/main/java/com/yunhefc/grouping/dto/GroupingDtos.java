package com.yunhefc.grouping.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class GroupingDtos {

    private GroupingDtos() {
    }

    public record GroupedPlayerView(
            Long playerId,
            String name,
            Integer jersey,
            Integer position,
            BigDecimal manualScore,
            BigDecimal autoScore,
            BigDecimal finalScore) {
    }

    public record GroupingTeamsView(
            @JsonProperty("A") List<GroupedPlayerView> teamA,
            @JsonProperty("B") List<GroupedPlayerView> teamB) {
    }

    public record GroupingView(
            GroupingTeamsView teams,
            BigDecimal diff,
            List<String> warnings,
            LocalDateTime savedAt,
            Integer strategy,
            String strategyLabel) {
    }

    public record GroupingScoresView(
            @JsonProperty("A") BigDecimal teamA,
            @JsonProperty("B") BigDecimal teamB,
            BigDecimal diff) {
    }

    public record GroupingRosterDiffView(
            boolean changed,
            List<Long> addedPlayerIds,
            List<Long> removedPlayerIds) {
    }

    public record GroupingAdminView(
            GroupingTeamsView teams,
            BigDecimal diff,
            List<String> warnings,
            LocalDateTime savedAt,
            GroupingScoresView scores,
            String rosterFingerprint,
            LocalDateTime generatedAt,
            List<Long> ungroupedPlayerIds,
            GroupingRosterDiffView rosterDiff,
            Integer strategy,
            String strategyLabel) {
    }

    public record GroupingGenerateRequest(
            Boolean confirm,
            @Min(0) @Max(1) Integer strategy) {
    }

    public record GroupingTeamsRequest(
            @JsonProperty("A") @NotNull @Size(max = 100) List<@NotNull Long> teamA,
            @JsonProperty("B") @NotNull @Size(max = 100) List<@NotNull Long> teamB) {
    }

    public record GroupingAdjustRequest(
            @Valid @NotNull GroupingTeamsRequest teams,
            @NotBlank @Size(max = 64) String expectedFingerprint,
            Boolean confirm) {
    }

    public record GroupingSaveRequest(
            @NotBlank @Size(max = 64) String expectedFingerprint,
            Boolean confirm) {
    }

    public record GroupingSnapshotView(
            LocalDateTime savedAt,
            String rosterFingerprint,
            GroupingTeamsView teams,
            Integer strategy,
            String strategyLabel) {
    }

    public record GroupingSaveResponse(
            LocalDateTime savedAt,
            GroupingSnapshotView snapshot) {
    }

    public record GroupingClearResponse(boolean cleared) {
    }

    public record GroupingResponse(GroupingAdminView grouping) {
    }
}
