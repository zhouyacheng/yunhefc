package com.yunhefc.registration.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("registration")
public class Registration {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long matchId;
    private Long playerId;
    private RegistrationType type;
    private RegistrationStatus status;
    private LocalDateTime registeredAt;
    private LocalDateTime cancelledAt;
    private Long cancelledBy;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;

    public boolean isSoftDeleted() {
        return isDeleted != null && isDeleted == SOFT_DELETED;
    }

    /**
     * 比赛删除级联伪删除的报名仍占用 active 唯一键；重新报名时原地复活，
     * 按新报名重置状态、类型与时间并清空取消信息。
     */
    public void reviveOnReRegister(RegistrationType newType, RegistrationStatus newStatus,
                                   LocalDateTime newRegisteredAt) {
        this.isDeleted = NOT_DELETED;
        this.type = newType;
        this.status = newStatus;
        this.registeredAt = newRegisteredAt;
        this.cancelledAt = null;
        this.cancelledBy = null;
    }

    private static final int NOT_DELETED = 0;
    private static final int SOFT_DELETED = 1;
}
