package com.yunhefc.fixedgroup.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * M20 季度固定小组请求与响应对象（05 §3.21、§4）。
 */
public final class FixedGroupDtos {

    private FixedGroupDtos() {
    }

    /** 周期统计窗口：起（含）与统计日（含）。 */
    public record FixedGroupStatsWindow(LocalDate start, LocalDate end) {
    }

    public record FixedGroupMemberView(
            Long playerId,
            String name,
            Integer jersey,
            Integer position,
            String positionLabel,
            Integer secondaryPosition,
            Integer thirdPosition,
            String avatarUrl,
            Integer rankNo,
            Integer attendancePresent,
            Integer attendanceTotal,
            BigDecimal attendanceRate,
            BigDecimal star,
            BigDecimal winRate,
            Integer goals,
            Integer assists) {
    }

    public record FixedGroupView(
            Long id,
            Integer groupNo,
            String name,
            List<FixedGroupMemberView> members) {
    }

    /** FGR-01 当前公示；无已公示周期时 quarter/publishedAt/statsWindow 为 null、groups/pool 为空。 */
    public record FixedGroupPublicView(
            String quarter,
            LocalDateTime publishedAt,
            FixedGroupStatsWindow statsWindow,
            List<FixedGroupView> groups,
            List<FixedGroupMemberView> pool) {
    }

    public record FixedGroupCycleSummaryView(
            Long id,
            String quarter,
            Integer status,
            String statusLabel,
            FixedGroupStatsWindow statsWindow,
            LocalDateTime publishedAt,
            LocalDateTime generatedAt,
            Long generatedBy,
            String generatedByName) {
    }

    public record FixedGroupCycleDetailView(
            Long id,
            String quarter,
            Integer status,
            String statusLabel,
            LocalDateTime publishedAt,
            LocalDateTime generatedAt,
            FixedGroupStatsWindow statsWindow,
            Long seed,
            String rosterFingerprint,
            List<String> warnings,
            List<FixedGroupView> groups,
            List<FixedGroupMemberView> pool) {
    }

    public record FixedGroupPairingView(
            Long matchId,
            String matchTitle,
            LocalDateTime startAt,
            List<Integer> sideA,
            List<Integer> sideB) {
    }

    public record FixedGroupPairingsView(List<FixedGroupPairingView> items) {
    }

    public record FixedGroupGenerateRequest(
            @Size(max = 6) String quarter,
            Boolean confirm) {
    }

    public record FixedGroupGroupAssignment(
            @NotNull @Min(1) @Max(8) Integer groupNo,
            @NotNull @Size(max = 100) List<@NotNull Long> playerIds) {
    }

    public record FixedGroupAdjustRequest(
            @Valid @NotNull @Size(max = 8) List<FixedGroupGroupAssignment> groups,
            @NotNull @Size(max = 100) List<@NotNull Long> pool,
            @NotBlank @Size(max = 64) String expectedFingerprint) {
    }

    public record FixedGroupSwapRequest(
            @NotNull @Min(1) @Max(8) Integer outGroupNo,
            @NotNull Long outPlayerId,
            @NotNull @Min(1) @Max(8) Integer inGroupNo,
            @NotNull Long inPlayerId) {
    }
}
