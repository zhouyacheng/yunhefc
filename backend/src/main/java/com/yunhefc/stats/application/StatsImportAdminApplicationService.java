package com.yunhefc.stats.application;

import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.stats.domain.PlayerStatsImport;
import com.yunhefc.stats.domain.StatsImportRules;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportAdminSummary;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportCreateRequest;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportDeleteResult;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportUpdateRequest;
import com.yunhefc.stats.infrastructure.PlayerStatsImportMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * B 端历史排行榜导入数据维护（STA-05~07）：新增/编辑/伪删除；写审计、不发通知。
 */
@Service
@RequiredArgsConstructor
public class StatsImportAdminApplicationService {

    private static final Logger log = LoggerFactory.getLogger(StatsImportAdminApplicationService.class);

    private final PlayerStatsImportMapper importMapper;
    private final StatsImportQueryService queryService;
    private final PlayerReadPort playerReadPort;
    private final AuditRecorder auditRecorder;

    private record ImportValues(
            Long playerId,
            String season,
            String source,
            String legacyPlayerId,
            int appearances,
            int goals,
            int assists) {
    }

    @Transactional(rollbackFor = Exception.class)
    public StatsImportAdminSummary create(StatsImportCreateRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        Long teamId = principal.teamId();
        ImportValues values = createValues(teamId, request);

        PlayerStatsImport existing = importMapper.selectByKeyForUpdate(
                teamId, values.playerId(), values.season(), values.source());
        if (existing != null) {
            if (!Integer.valueOf(1).equals(existing.getIsDeleted())) {
                throw duplicate();
            }
            // 伪删除行仍占用唯一键：重新创建同键时原地复活并复用原行。
            LocalDateTime now = ShanghaiTime.now();
            applyValues(existing, values);
            existing.setImportedAt(now);
            existing.setCreatedBy(principal.userId());
            existing.setUpdatedAt(now);
            existing.setIsDeleted(0);
            importMapper.revive(existing);
            auditRecorder.recordCurrent("STATS_IMPORT_CREATE", "STATS_IMPORT", existing.getId(),
                    null, StatsImportAuditSnapshot.of(existing));
            log.info("stats import revived, importId={}, teamId={}, playerId={}, season={}",
                    existing.getId(), teamId, values.playerId(), values.season());
            return queryService.adminSummary(existing.getId());
        }

        PlayerStatsImport row = new PlayerStatsImport();
        row.setTeamId(teamId);
        applyValues(row, values);
        row.setImportedAt(ShanghaiTime.now());
        row.setCreatedBy(principal.userId());
        try {
            importMapper.insert(row);
        } catch (DuplicateKeyException ex) {
            throw duplicate();
        }
        auditRecorder.recordCurrent("STATS_IMPORT_CREATE", "STATS_IMPORT", row.getId(),
                null, StatsImportAuditSnapshot.of(row));
        log.info("stats import created, importId={}, teamId={}, playerId={}, season={}",
                row.getId(), teamId, values.playerId(), values.season());
        return queryService.adminSummary(row.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public StatsImportAdminSummary update(Long id, StatsImportUpdateRequest request) {
        request.rejectUnknownFields();
        if (!request.hasAnyField()) {
            throw StatsImportRules.validationError("body", "没有可修改的字段");
        }
        AuthPrincipal principal = CurrentUser.principal();
        Long teamId = principal.teamId();
        PlayerStatsImport row = importMapper.selectActiveByIdForUpdate(id, teamId);
        if (row == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "历史排行榜数据不存在");
        }
        Map<String, Object> before = StatsImportAuditSnapshot.of(row);

        ImportValues values = updateValues(teamId, row, request);
        boolean keyChanged = !values.playerId().equals(row.getPlayerId())
                || !values.season().equals(row.getSeason())
                || !values.source().equals(row.getSource());
        if (keyChanged) {
            PlayerStatsImport conflict = importMapper.selectByKeyForUpdate(
                    teamId, values.playerId(), values.season(), values.source());
            if (conflict != null && !conflict.getId().equals(row.getId())) {
                throw duplicate();
            }
        }
        applyValues(row, values);
        row.setUpdatedAt(ShanghaiTime.now());
        try {
            importMapper.updateById(row);
        } catch (DuplicateKeyException ex) {
            throw duplicate();
        }
        auditRecorder.recordCurrent("STATS_IMPORT_UPDATE", "STATS_IMPORT", id,
                before, StatsImportAuditSnapshot.of(row));
        log.info("stats import updated, importId={}, teamId={}", id, teamId);
        return queryService.adminSummary(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public StatsImportDeleteResult delete(Long id) {
        AuthPrincipal principal = CurrentUser.principal();
        Long teamId = principal.teamId();
        PlayerStatsImport row = importMapper.selectActiveByIdForUpdate(id, teamId);
        if (row == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "历史排行榜数据不存在");
        }
        Map<String, Object> before = StatsImportAuditSnapshot.of(row);
        int deleted = importMapper.softDelete(row.getId(), teamId, ShanghaiTime.now());
        if (deleted == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "历史排行榜数据不存在");
        }
        auditRecorder.recordCurrent("STATS_IMPORT_DELETE", "STATS_IMPORT", id,
                before, StatsImportAuditSnapshot.deleted(row));
        log.info("stats import deleted, importId={}, teamId={}", id, teamId);
        return new StatsImportDeleteResult(true);
    }

    private ImportValues createValues(Long teamId, StatsImportCreateRequest request) {
        return new ImportValues(
                requirePlayer(teamId, request.playerId()),
                StatsImportRules.requireSeason(request.season()),
                StatsImportRules.requireSource(request.source()),
                StatsImportRules.requireLegacyPlayerId(request.legacyPlayerId()),
                StatsImportRules.requireCount("appearances", request.appearances(), "出场次数"),
                StatsImportRules.requireCount("goals", request.goals(), "进球数"),
                StatsImportRules.requireCount("assists", request.assists(), "助攻数"));
    }

    private ImportValues updateValues(Long teamId, PlayerStatsImport row,
                                      StatsImportUpdateRequest request) {
        return new ImportValues(
                request.hasPlayerId() && !Objects.equals(request.getPlayerId(), row.getPlayerId())
                        ? requirePlayer(teamId, request.getPlayerId()) : row.getPlayerId(),
                pick(request.hasSeason(), () -> StatsImportRules.requireSeason(request.getSeason()),
                        row.getSeason()),
                pick(request.hasSource(), () -> StatsImportRules.requireSource(request.getSource()),
                        row.getSource()),
                pick(request.hasLegacyPlayerId(),
                        () -> StatsImportRules.requireLegacyPlayerId(request.getLegacyPlayerId()),
                        row.getLegacyPlayerId()),
                pick(request.hasAppearances(),
                        () -> StatsImportRules.requireCount(
                                "appearances", request.getAppearances(), "出场次数"),
                        row.getAppearances()),
                pick(request.hasGoals(),
                        () -> StatsImportRules.requireCount("goals", request.getGoals(), "进球数"),
                        row.getGoals()),
                pick(request.hasAssists(),
                        () -> StatsImportRules.requireCount("assists", request.getAssists(), "助攻数"),
                        row.getAssists()));
    }

    private static <T> T pick(boolean present, Supplier<T> validator, T current) {
        return present ? validator.get() : current;
    }

    private static void applyValues(PlayerStatsImport row, ImportValues values) {
        row.setPlayerId(values.playerId());
        row.setSeason(values.season());
        row.setSource(values.source());
        row.setLegacyPlayerId(values.legacyPlayerId());
        row.setAppearances(values.appearances());
        row.setGoals(values.goals());
        row.setAssists(values.assists());
    }

    private Long requirePlayer(Long teamId, Long playerId) {
        if (playerId == null) {
            throw StatsImportRules.validationError("playerId", "球员不能为空");
        }
        if (playerReadPort.findByIds(teamId, List.of(playerId)).isEmpty()) {
            throw StatsImportRules.validationError("playerId", "球员不存在或不属于本队");
        }
        return playerId;
    }

    private BusinessException duplicate() {
        return new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                "该球员在该赛季与来源下已有历史排行榜数据");
    }
}
