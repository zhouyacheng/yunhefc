package com.yunhefc.message.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.message.domain.Message;
import com.yunhefc.message.domain.MessageRules;
import com.yunhefc.message.domain.MessageStatus;
import com.yunhefc.message.dto.MessageDtos.MessagePublic;
import com.yunhefc.message.dto.MessageDtos.MessagePublicList;
import com.yunhefc.message.infrastructure.MessageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 公共消息数据库回源加载器（应用层只读组件，非领域服务）：独立只读事务，与 C 端读路径的缓存读写分离。
 */
@Component
@RequiredArgsConstructor
public class MessagePublicLoader {

    private final MessageMapper messageMapper;

    @Transactional(readOnly = true)
    public MessagePublicList loadPublished(Long teamId) {
        Page<Message> result = messageMapper.selectPage(
                new Page<>(1, MessageRules.PUBLIC_LIMIT, false),
                new LambdaQueryWrapper<Message>()
                        .eq(Message::getTeamId, teamId)
                        .eq(Message::getStatus, MessageStatus.PUBLISHED)
                        .isNotNull(Message::getPublishedAt)
                        .orderByDesc(Message::getPublishedAt)
                        .orderByDesc(Message::getId));
        List<MessagePublic> items = result.getRecords().stream()
                .map(message -> new MessagePublic(message.getId(), message.getTitle(),
                        message.getContent(), message.getPublishedAt()))
                .toList();
        return new MessagePublicList(items);
    }
}
