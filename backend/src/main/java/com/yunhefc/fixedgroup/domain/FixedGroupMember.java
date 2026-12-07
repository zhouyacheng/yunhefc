package com.yunhefc.fixedgroup.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yunhefc.contracts.player.Position;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 季度固定小组成员：{@code groupId} 为空表示机动池；四项统计与位置为生成时快照（04 §5.43、P-191）。
 */
@Getter
@Setter
@TableName("fixed_group_member")
public class FixedGroupMember {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private Long cycleId;
    private Long groupId;
    private Long playerId;
    private Integer rankNo;
    private Integer attendancePresent;
    private Integer attendanceTotal;
    private BigDecimal attendanceRate;
    private BigDecimal star;
    private BigDecimal winRate;
    private Integer goals;
    private Integer assists;
    private Position position;
    private Position secondaryPosition;
    private Position thirdPosition;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;

    /**
     * 已公示周期动态补入机动池的新入队成员：无窗口统计快照，出勤/进球+助攻为 0、胜率为空。
     */
    public static FixedGroupMember poolEntrant(FixedGroupCycle cycle, FixedGroupPoolEntrant entrant) {
        FixedGroupMember member = new FixedGroupMember();
        member.setTeamId(cycle.getTeamId());
        member.setCycleId(cycle.getId());
        member.setPlayerId(entrant.playerId());
        member.setRankNo(entrant.rankNo());
        member.setAttendancePresent(0);
        member.setAttendanceTotal(0);
        member.setAttendanceRate(FixedGroupStatsAggregator.ZERO_RATE);
        member.setStar(entrant.star());
        member.setGoals(0);
        member.setAssists(0);
        member.setPosition(entrant.position());
        member.setSecondaryPosition(entrant.secondaryPosition());
        member.setThirdPosition(entrant.thirdPosition());
        member.setIsDeleted(0);
        return member;
    }
}
