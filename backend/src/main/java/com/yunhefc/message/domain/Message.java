package com.yunhefc.message.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 公共消息（M22）：管理员发布、C 端首页公告条展示；独立域，不复用站内通知（04 §5.46、P-224）。
 */
@Getter
@Setter
@TableName("message")
public class Message {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private String title;
    private String content;
    private MessageStatus status;
    private LocalDateTime publishedAt;
    private Long createdBy;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
