package com.yunhefc.message.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.common.api.PageQuery;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.util.LikePattern;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.message.domain.Message;
import com.yunhefc.message.domain.MessageRules;
import com.yunhefc.message.domain.MessageStatus;
import com.yunhefc.message.dto.MessageDtos.MessageAdminSummary;
import com.yunhefc.message.dto.MessageDtos.MessagePublic;
import com.yunhefc.message.dto.MessageDtos.MessagePublicList;
import com.yunhefc.message.infrastructure.MessageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 公共消息读侧（MSC-01/02）：C 端只读已发布最多 10 条；B 端分页筛选（05 §3.23）。
 */
@Service
@RequiredArgsConstructor
public class MessageQueryService {

    private final MessageMapper messageMapper;
    private final PlayerReadPort playerReadPort;

    @Transactional(readOnly = true)
    public MessagePublicList listPublic() {
        AuthPrincipal principal = CurrentUser.principal();
        Page<Message> result = messageMapper.selectPage(
                new Page<>(1, MessageRules.PUBLIC_LIMIT, false),
                new LambdaQueryWrapper<Message>()
                        .eq(Message::getTeamId, principal.teamId())
                        .eq(Message::getStatus, MessageStatus.PUBLISHED)
                        .isNotNull(Message::getPublishedAt)
                        .orderByDesc(Message::getPublishedAt)
                        .orderByDesc(Message::getId));
        List<MessagePublic> items = result.getRecords().stream().map(this::toPublic).toList();
        return new MessagePublicList(items);
    }

    @Transactional(readOnly = true)
    public PageResponse<MessageAdminSummary> adminPage(Integer status, String keyword,
                                                       long page, long pageSize) {
        PageQuery pageQuery = PageQuery.of(page, pageSize);
        AuthPrincipal principal = CurrentUser.principal();
        MessageStatus statusFilter = status == null ? null : MessageRules.requireStatus(status);
        String key = MessageRules.normalizeKeyword(keyword);
        String escapedKey = LikePattern.escape(key);
        LambdaQueryWrapper<Message> query = new LambdaQueryWrapper<Message>()
                .eq(Message::getTeamId, principal.teamId())
                .eq(statusFilter != null, Message::getStatus, statusFilter)
                .orderByDesc(Message::getCreatedAt)
                .orderByDesc(Message::getId);
        if (!key.isEmpty()) {
            query.and(wrapper -> wrapper.like(Message::getTitle, escapedKey)
                    .or()
                    .like(Message::getContent, escapedKey));
        }
        Page<Message> result = messageMapper.selectPage(
                new Page<>(pageQuery.page(), pageQuery.pageSize()), query);
        Map<Long, String> creatorNames = playerReadPort.findNamesByUserIds(principal.teamId(),
                result.getRecords().stream().map(Message::getCreatedBy).toList());
        return PageResponse.of(result.getRecords().stream()
                        .map(message -> toAdmin(message, creatorNames.get(message.getCreatedBy())))
                        .toList(),
                result.getTotal(), pageQuery.page(), pageQuery.pageSize());
    }

    @Transactional(readOnly = true)
    public MessageAdminSummary adminSummary(Long messageId) {
        AuthPrincipal principal = CurrentUser.principal();
        Message message = messageMapper.selectOne(new LambdaQueryWrapper<Message>()
                .eq(Message::getId, messageId)
                .eq(Message::getTeamId, principal.teamId()));
        if (message == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "消息不存在");
        }
        return toAdmin(message,
                playerReadPort.findNameByUserId(principal.teamId(), message.getCreatedBy()).orElse(null));
    }

    private MessagePublic toPublic(Message message) {
        return new MessagePublic(message.getId(), message.getTitle(), message.getContent(),
                message.getPublishedAt());
    }

    private MessageAdminSummary toAdmin(Message message, String createdByName) {
        return new MessageAdminSummary(
                message.getId(),
                message.getTitle(),
                message.getContent(),
                message.getStatus().code(),
                message.getStatus().label(),
                message.getPublishedAt(),
                message.getCreatedBy(),
                createdByName,
                message.getCreatedAt(),
                message.getUpdatedAt());
    }
}
