package com.yunhefc.match.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.settings.AutoCreateMatchSettingsPort;
import com.yunhefc.contracts.settings.AutoCreateMatchTemplate;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.match.domain.TeamMatch;
import com.yunhefc.match.dto.MatchDtos.MatchCreateRequest;
import com.yunhefc.match.infrastructure.TeamMatchMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;

/**
 * 每周自动创建本周六的比赛（类型取系统设置模板，仅支持队内赛/训练赛）。
 *
 * <p>开关缺失时默认开启；字段模板取系统设置（缺失或非法按默认模板）；目标开赛时间已有未删除比赛、或补跑时已过开赛时间，均跳过。
 */
@Service
@RequiredArgsConstructor
public class MatchAutoCreationApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MatchAutoCreationApplicationService.class);

    private final TeamReadPort teamReadPort;
    private final AutoCreateMatchSettingsPort settingsPort;
    private final TeamMatchMapper teamMatchMapper;
    private final MatchAdminApplicationService matchAdminApplicationService;

    /**
     * @param scheduledFireDate 计划触发日（无上下文时传当前日期）；取该日所在周的周六，
     *                          补跑落在周日时仍回退到该周周六，避免误建下周比赛
     * @return 是否实际创建
     */
    public boolean createForWeek(LocalDate scheduledFireDate) {
        Long teamId = teamReadPort.currentTeamId();
        if (!settingsPort.isEnabled(teamId)) {
            log.debug("auto match creation disabled, skip, teamId={}", teamId);
            return false;
        }
        LocalDate saturday = scheduledFireDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusDays(5);
        LocalDateTime startAt = saturday.atTime(16, 0);
        LocalDateTime endAt = saturday.atTime(18, 0);
        if (!startAt.isAfter(ShanghaiTime.now())) {
            log.debug("auto match creation window passed, skip, startAt={}", startAt);
            return false;
        }
        if (existsAt(teamId, startAt)) {
            log.debug("match already exists at {}, skip auto creation", startAt);
            return false;
        }
        AutoCreateMatchTemplate template = settingsPort.loadTemplate(teamId);
        MatchCreateRequest request = MatchCreateRequest.builder()
                .title(template.title())
                .type(template.type().code())
                .startAt(startAt)
                .endAt(endAt)
                .venue(template.venue())
                .homeTeamName(template.homeTeam())
                .awayTeamName(template.awayTeam())
                .format(template.format())
                .season(String.valueOf(saturday.getYear()))
                .includeGuests(template.includeGuests())
                .scoreHome(template.scoreHome())
                .scoreAway(template.scoreAway())
                .build();
        matchAdminApplicationService.createScheduled(teamId, request);
        log.info("auto match created, teamId={}, startAt={}, season={}",
                teamId, startAt, saturday.getYear());
        return true;
    }

    private boolean existsAt(Long teamId, LocalDateTime startAt) {
        return teamMatchMapper.selectCount(new LambdaQueryWrapper<TeamMatch>()
                .eq(TeamMatch::getTeamId, teamId)
                .eq(TeamMatch::getStartAt, startAt)) > 0;
    }
}
