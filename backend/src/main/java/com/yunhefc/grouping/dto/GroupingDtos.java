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
            BigDecimal finalScore,
            Boolean captain) {
    }

    public record GroupingTeamsView(
            @JsonProperty("A") List<GroupedPlayerView> teamA,
            @JsonProperty("B") List<GroupedPlayerView> teamB) {
    }

    public record FixedGroupRefView(
            Long id,
            Integer groupNo,
            String name) {
    }

    public record GroupingFixedGroupsView(
            @JsonProperty("A") List<FixedGroupRefView> teamA,
            @JsonProperty("B") List<FixedGroupRefView> teamB) {
    }

    /** 自动补位来源；groupNo 为侧别字母（A/B），补位球员来自机动池而非固定组。 */
    public record FixedGroupFillView(
            Long playerId,
            String name,
            Integer position,
            String positionLabel,
            String groupNo,
            String reason) {
    }

    public record GroupingView(
            GroupingTeamsView teams,
            BigDecimal diff,
            List<String> warnings,
            LocalDateTime savedAt,
            Integer strategy,
            String strategyLabel,
            GroupingFixedGroupsView fixedGroups,
            List<FixedGroupFillView> fills) {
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
            String strategyLabel,
            GroupingFixedGroupsView fixedGroups,
            List<FixedGroupFillView> fills) {
    }

    /** 策略 2 的侧别固定组选择：每侧 1–4 个、两侧互不重叠（P-193）。 */
    public record GroupingFixedGroupsRequest(
            @JsonProperty("A") @Size(max = 4) List<@NotNull Long> teamA,
            @JsonProperty("B") @Size(max = 4) List<@NotNull Long> teamB) {
    }

    public record GroupingGenerateRequest(
            Boolean confirm,
            @Min(0) @Max(2) Integer strategy,
            @Valid GroupingFixedGroupsRequest fixedGroups) {
    }

    public record GroupingTeamsRequest(
            @JsonProperty("A") @NotNull @Size(max = 100) List<@NotNull Long> teamA,
            @JsonProperty("B") @NotNull @Size(max = 100) List<@NotNull Long> teamB) {
    }

    /**
     * 可选队长：A/B 各至多一位，须属于对应队伍（P-252）。
     * 请求省略 captains 时不修改既有队长；提供时按请求全量替换，侧字段为 null/缺省即清除该侧。
     */
    public record GroupingCaptainsRequest(
            @JsonProperty("A") Long teamA,
            @JsonProperty("B") Long teamB) {
    }

    public record GroupingAdjustRequest(
            @Valid @NotNull GroupingTeamsRequest teams,
            @Valid GroupingCaptainsRequest captains,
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
            String strategyLabel,
            GroupingFixedGroupsView fixedGroups,
            List<FixedGroupFillView> fills) {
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
