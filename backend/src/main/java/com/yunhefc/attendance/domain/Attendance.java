package com.yunhefc.attendance.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("attendance")
public class Attendance {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long matchId;
    private Long playerId;
    private AttendanceStatus status;
    private AttendanceSource source;
    private Long recordedBy;
    private LocalDateTime recordedAt;
    @TableLogic
    private Integer isDeleted;

    public boolean isSoftDeleted() {
        return isDeleted != null && isDeleted == SOFT_DELETED;
    }

    /**
     * 比赛删除级联伪删除的考勤仍占用 (match_id, player_id) 唯一键；
     * 重新写入时原地复活并覆盖为新记录。
     */
    public void revive(AttendanceStatus newStatus, AttendanceSource newSource,
                       Long newRecordedBy, LocalDateTime newRecordedAt) {
        this.isDeleted = NOT_DELETED;
        this.status = newStatus;
        this.source = newSource;
        this.recordedBy = newRecordedBy;
        this.recordedAt = newRecordedAt;
    }

    private static final int NOT_DELETED = 0;
    private static final int SOFT_DELETED = 1;
}
