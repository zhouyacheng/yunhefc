package com.yunhefc.stats.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.common.api.PageQuery;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.util.LikePattern;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.stats.domain.PlayerStatsImport;
import com.yunhefc.stats.domain.StatsImportRules;
import com.yunhefc.stats.dto.StatsImportDtos.StatsImportAdminSummary;
import com.yunhefc.stats.infrastructure.PlayerStatsImportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 历史排行榜导入数据读侧（STA-04）：B 端分页筛选，球员信息经 PlayerReadPort 读取。
 */
@Service
@RequiredArgsConstructor
public class StatsImportQueryService {

    private final PlayerStatsImportMapper importMapper;
    private final PlayerReadPort playerReadPort;

    @Transactional(readOnly = true)
    public PageResponse<StatsImportAdminSummary> adminPage(String season, String source, String keyword,
                                                           long page, long pageSize) {
        PageQuery pageQuery = PageQuery.of(page, pageSize);
        AuthPrincipal principal = CurrentUser.principal();
        Long teamId = principal.teamId();
        String seasonFilter = StatsImportRules.filterSeason(season);
        String sourceFilter = StatsImportRules.filterSource(source);
        String key = StatsImportRules.normalizeKeyword(keyword);

        LambdaQueryWrapper<PlayerStatsImport> query = new LambdaQueryWrapper<PlayerStatsImport>()
                .eq(PlayerStatsImport::getTeamId, teamId)
                .eq(seasonFilter != null, PlayerStatsImport::getSeason, seasonFilter)
                .eq(sourceFilter != null, PlayerStatsImport::getSource, sourceFilter)
                .orderByDesc(PlayerStatsImport::getSeason)
                .orderByAsc(PlayerStatsImport::getPlayerId)
                .orderByAsc(PlayerStatsImport::getId);
        if (!key.isEmpty()) {
            String escaped = LikePattern.escape(key);
            List<Long> matchedPlayerIds = playerReadPort.findIdsByNameContaining(teamId, key);
            query.and(wrapper -> {
                wrapper.like(PlayerStatsImport::getLegacyPlayerId, escaped);
                if (!matchedPlayerIds.isEmpty()) {
                    wrapper.or().in(PlayerStatsImport::getPlayerId, matchedPlayerIds);
                }
            });
        }
        Page<PlayerStatsImport> result = importMapper.selectPage(
                new Page<>(pageQuery.page(), pageQuery.pageSize()), query);
        return PageResponse.of(toViews(teamId, result.getRecords()),
                result.getTotal(), pageQuery.page(), pageQuery.pageSize());
    }

    @Transactional(readOnly = true)
    public StatsImportAdminSummary adminSummary(Long id) {
        AuthPrincipal principal = CurrentUser.principal();
        PlayerStatsImport row = importMapper.selectOne(new LambdaQueryWrapper<PlayerStatsImport>()
                .eq(PlayerStatsImport::getId, id)
                .eq(PlayerStatsImport::getTeamId, principal.teamId()));
        if (row == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "历史排行榜数据不存在");
        }
        PlayerSnapshot player = playerReadPort.findByIds(principal.teamId(), List.of(row.getPlayerId()))
                .stream()
                .findFirst()
                .orElse(null);
        String createdByName = playerReadPort.findNameByUserId(principal.teamId(), row.getCreatedBy())
                .orElse(null);
        return toView(row, player, createdByName);
    }

    private List<StatsImportAdminSummary> toViews(Long teamId, List<PlayerStatsImport> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> playerIds = rows.stream()
                .map(PlayerStatsImport::getPlayerId)
                .distinct()
                .toList();
        Map<Long, PlayerSnapshot> players = playerReadPort.findByIds(teamId, playerIds).stream()
                .collect(Collectors.toMap(PlayerSnapshot::id, Function.identity()));
        Map<Long, String> creatorNames = playerReadPort.findNamesByUserIds(teamId,
                rows.stream().map(PlayerStatsImport::getCreatedBy).toList());
        return rows.stream()
                .map(row -> toView(row, players.get(row.getPlayerId()),
                        creatorNames.get(row.getCreatedBy())))
                .toList();
    }

    private StatsImportAdminSummary toView(PlayerStatsImport row, PlayerSnapshot player,
                                           String createdByName) {
        return new StatsImportAdminSummary(
                row.getId(),
                row.getPlayerId(),
                player == null ? null : player.name(),
                player == null ? null : player.jersey(),
                row.getSeason(),
                row.getSource(),
                row.getLegacyPlayerId(),
                row.getAppearances(),
                row.getGoals(),
                row.getAssists(),
                row.getImportedAt(),
                row.getCreatedBy(),
                createdByName,
                row.getCreatedAt(),
                row.getUpdatedAt());
    }
}
