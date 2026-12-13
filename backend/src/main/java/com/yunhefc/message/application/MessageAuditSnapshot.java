package com.yunhefc.message.application;

import com.yunhefc.message.domain.Message;

import java.time.LocalDateTime;

/**
 * 公共消息审计快照（05 §3.23）：只记录识别与状态字段，不复制整行。
 */
public record MessageAuditSnapshot(
        Long id,
        String title,
        String content,
        int status,
        String statusLabel,
        LocalDateTime publishedAt,
        boolean deleted) {

    public static MessageAuditSnapshot of(Message message) {
        return of(message, false);
    }

    public static MessageAuditSnapshot deleted(Message message) {
        return of(message, true);
    }

    private static MessageAuditSnapshot of(Message message, boolean deleted) {
        return new MessageAuditSnapshot(
                message.getId(),
                message.getTitle(),
                message.getContent(),
                message.getStatus().code(),
                message.getStatus().label(),
                message.getPublishedAt(),
                deleted);
    }
}
