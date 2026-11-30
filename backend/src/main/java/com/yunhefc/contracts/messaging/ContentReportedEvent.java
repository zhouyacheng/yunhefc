package com.yunhefc.contracts.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * CNT-13 内容举报事件载荷：经 Outbox 通知通道投递，向持 {@code content:delete:any} 的
 * 正常账号广播 14-内容举报；{@code refId} 是通知落点（动态 ID 或照片所属相册 ID）。
 * 举报原因可选，缺省时不写键。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContentReportedEvent(
        int targetType,
        Long targetId,
        Long refId,
        String reason) {
}
