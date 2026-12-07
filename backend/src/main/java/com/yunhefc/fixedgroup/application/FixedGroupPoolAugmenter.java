package com.yunhefc.fixedgroup.application;

import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerRosterSnapshot;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import com.yunhefc.fixedgroup.domain.FixedGroupCycleStatus;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;
import com.yunhefc.fixedgroup.domain.FixedGroupPoolEntrant;
import com.yunhefc.fixedgroup.domain.FixedGroupStatsAggregator;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 已公示周期机动池动态补入季度内新入队的正式 ACTIVE 球员（P-195）。
 *
 * <p>周期成员在生成时冻结；读取时把未出现在成员行、且建档日期不晚于周期季度末的在册球员
 * 接在现有排名之后。只对已公示周期生效，草稿仍以生成快照为准。
 */
final class FixedGroupPoolAugmenter {

    private FixedGroupPoolAugmenter() {
    }

    /** 返回需追加到机动池的新入队成员（已应用默认统计），按排名升序。 */
    static List<FixedGroupMember> resolvePoolMembers(FixedGroupCycle cycle,
                                                     List<FixedGroupMember> members,
                                                     PlayerReadPort playerReadPort) {
        if (cycle.getStatus() != FixedGroupCycleStatus.PUBLISHED) {
            return List.of();
        }
        Set<Long> memberIds = members.stream()
                .map(FixedGroupMember::getPlayerId)
                .collect(Collectors.toSet());
        int maxRank = members.stream()
                .map(FixedGroupMember::getRankNo)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .max()
                .orElse(0);
        LocalDate quarterEnd = FixedGroupWindow.ofQuarter(cycle.getQuarter()).quarterEnd();
        List<FixedGroupMember> entrants = new ArrayList<>();
        int rank = maxRank;
        for (PlayerRosterSnapshot player : playerReadPort.findActiveRoster(cycle.getTeamId()).stream()
                .filter(player -> !memberIds.contains(player.id()))
                // 建档时间为空的历史脏数据按在册处理，与统计口径一致；player.created_at 实为 NOT NULL。
                .filter(player -> player.joinedAt() == null
                        || !player.joinedAt().toLocalDate().isAfter(quarterEnd))
                .sorted(Comparator.comparingLong(PlayerRosterSnapshot::id))
                .toList()) {
            rank++;
            entrants.add(FixedGroupMember.poolEntrant(cycle, entrant(player, rank)));
        }
        return List.copyOf(entrants);
    }

    private static FixedGroupPoolEntrant entrant(PlayerRosterSnapshot player, int rankNo) {
        return new FixedGroupPoolEntrant(
                player.id(), rankNo,
                Position.of(player.position()),
                player.secondaryPosition() == null ? null : Position.of(player.secondaryPosition()),
                player.thirdPosition() == null ? null : Position.of(player.thirdPosition()),
                player.skill() == null
                        ? FixedGroupStatsAggregator.DEFAULT_STAR : player.skill());
    }
}
