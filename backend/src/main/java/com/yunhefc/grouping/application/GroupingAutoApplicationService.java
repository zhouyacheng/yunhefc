package com.yunhefc.grouping.application;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.settings.AutoGroupingSettingsPort;
import com.yunhefc.contracts.team.TeamReadPort;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 每周六 12:00 自动分组：全局开关开启时，为已锁定且未开赛的队内赛/训练赛按星级均衡生成并保存分组。
 * 单场失败不影响同一轮其他比赛，下一轮仍可重试。
 */
@Service
@RequiredArgsConstructor
public class GroupingAutoApplicationService {

    private static final Logger log = LoggerFactory.getLogger(GroupingAutoApplicationService.class);
    private static final int MAX_FAILURE_WARNINGS = 3;

    private final TeamReadPort teamReadPort;
    private final AutoGroupingSettingsPort settingsPort;
    private final MatchReadPort matchReadPort;
    private final GroupingApplicationService groupingApplicationService;

    /**
     * @return 本次实际生成并保存分组的比赛数
     */
    public int generateLockedMatches() {
        Long teamId = teamReadPort.currentTeamId();
        if (!settingsPort.isEnabled(teamId)) {
            log.debug("auto grouping disabled, skip, teamId={}", teamId);
            return 0;
        }
        LocalDateTime now = ShanghaiTime.now();
        List<MatchSnapshot> candidates = matchReadPort.findLockedInternalMatches(teamId, now);
        int generated = 0;
        int failed = 0;
        for (MatchSnapshot candidate : candidates) {
            try {
                if (groupingApplicationService.autoGenerateForLockedMatch(candidate.id(), teamId)) {
                    generated++;
                }
            } catch (RuntimeException ex) {
                failed++;
                logFailure(candidate.id(), failed, ex);
            }
        }
        int suppressed = failed - MAX_FAILURE_WARNINGS;
        if (suppressed > 0) {
            log.warn("auto grouping failures suppressed, teamId={}, failed={}, suppressed={}, generated={}",
                    teamId, failed, suppressed, generated);
        }
        return generated;
    }

    private void logFailure(Long matchId, int failureCount, RuntimeException ex) {
        if (failureCount <= MAX_FAILURE_WARNINGS) {
            log.warn("auto grouping failed, matchId={}, failureCount={}", matchId, failureCount, ex);
        } else {
            log.debug("auto grouping failed, matchId={}, failureCount={}",
                    matchId, failureCount, ex);
        }
    }
}
