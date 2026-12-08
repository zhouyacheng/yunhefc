package com.yunhefc.fixedgroup.application;

import com.yunhefc.contracts.player.PlayerRosterSnapshot;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.fixedgroup.domain.FixedGroup;
import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import com.yunhefc.fixedgroup.domain.FixedGroupCycleStatus;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;
import com.yunhefc.fixedgroup.domain.FixedGroupNames;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 固定小组应用层单测共用的周期、成员与球员快照构造器。 */
final class FixedGroupTestFixtures {

    static final long TEAM_ID = 1L;
    static final long USER_ID = 9L;
    static final long CYCLE_ID = 10L;

    private FixedGroupTestFixtures() {
    }

    static FixedGroupCycle cycle(FixedGroupCycleStatus status) {
        FixedGroupCycle cycle = new FixedGroupCycle();
        cycle.setId(CYCLE_ID);
        cycle.setTeamId(TEAM_ID);
        cycle.setQuarter("2027Q1");
        cycle.setStatsWindowStart(LocalDate.of(2026, 10, 1));
        cycle.setStatsWindowEnd(LocalDate.of(2026, 12, 15));
        cycle.setStatus(status);
        cycle.setSeed(42L);
        cycle.setRosterFingerprint("fingerprint");
        cycle.setPublishedAt(LocalDateTime.of(2026, 12, 20, 0, 0));
        return cycle;
    }

    static FixedGroup group(Long id, int groupNo) {
        FixedGroup group = new FixedGroup();
        group.setId(id);
        group.setTeamId(TEAM_ID);
        group.setCycleId(CYCLE_ID);
        group.setGroupNo(groupNo);
        group.setName(FixedGroupNames.name(groupNo));
        return group;
    }

    static FixedGroupMember member(Long playerId, Long groupId, int rankNo) {
        FixedGroupMember member = new FixedGroupMember();
        member.setTeamId(TEAM_ID);
        member.setCycleId(CYCLE_ID);
        member.setGroupId(groupId);
        member.setPlayerId(playerId);
        member.setRankNo(rankNo);
        member.setAttendancePresent(0);
        member.setAttendanceTotal(0);
        member.setAttendanceRate(new BigDecimal("0.0000"));
        member.setStar(new BigDecimal("3.00"));
        member.setGoals(0);
        member.setAssists(0);
        member.setPosition(Position.MIDFIELDER);
        member.setIsDeleted(0);
        return member;
    }

    static PlayerRosterSnapshot roster(Long playerId) {
        return roster(playerId, null);
    }

    static PlayerRosterSnapshot roster(Long playerId, LocalDateTime joinedAt) {
        return new PlayerRosterSnapshot(playerId, new BigDecimal("3.50"),
                Position.FORWARD.code(), Position.MIDFIELDER.code(),
                Position.DEFENDER.code(), joinedAt);
    }

    static PlayerSnapshot player(Long playerId) {
        return PlayerSnapshot.withoutRemark(
                playerId, TEAM_ID, playerId + 1000, "球员" + playerId,
                (int) (playerId % 100), 1, Position.MIDFIELDER.code(),
                new BigDecimal("3.50"), null, null, null);
    }
}
