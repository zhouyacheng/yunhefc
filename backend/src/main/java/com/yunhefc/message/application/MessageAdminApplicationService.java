package com.yunhefc.message.application;

import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.infra.tx.AfterCommit;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.message.domain.Message;
import com.yunhefc.message.domain.MessageRules;
import com.yunhefc.message.domain.MessageStatus;
import com.yunhefc.message.dto.MessageDtos.MessageAdminSummary;
import com.yunhefc.message.dto.MessageDtos.MessageCreateRequest;
import com.yunhefc.message.dto.MessageDtos.MessageDeleteResult;
import com.yunhefc.message.dto.MessageDtos.MessageUpdateRequest;
import com.yunhefc.message.infrastructure.MessageMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * B 端公共消息维护（MSC-03~05）：创建/编辑/发布/下架/伪删除；写审计、不发通知（05 §3.23）。
 */
@Service
@RequiredArgsConstructor
public class MessageAdminApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MessageAdminApplicationService.class);

    private final MessageMapper messageMapper;
    private final MessageQueryService queryService;
    private final AuditRecorder auditRecorder;
    private final MessagePublicCachePort publicCache;

    @Transactional
    public MessageAdminSummary create(MessageCreateRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        String title = MessageRules.requireTitle(request.title());
        String content = MessageRules.requireContent(request.content());
        MessageStatus status = MessageRules.requireCreateStatus(request.status());

        Message message = new Message();
        message.setTeamId(principal.teamId());
        message.setTitle(title);
        message.setContent(content);
        message.setStatus(status);
        message.setPublishedAt(status == MessageStatus.PUBLISHED ? ShanghaiTime.now() : null);
        message.setCreatedBy(principal.userId());
        message.setUpdatedBy(principal.userId());
        messageMapper.insert(message);
        evictPublicCacheAfterCommit(principal.teamId());
        auditRecorder.recordCurrent("MESSAGE_CREATE", "MESSAGE", message.getId(),
                null, MessageAuditSnapshot.of(message));
        log.info("message created, messageId={}, teamId={}, status={}",
                message.getId(), principal.teamId(), status.code());
        return queryService.adminSummary(message.getId());
    }

    @Transactional
    public MessageAdminSummary update(Long messageId, MessageUpdateRequest request) {
        request.rejectUnknownFields();
        if (!request.hasTitle() && !request.hasContent() && !request.hasStatus()) {
            throw MessageRules.validationError("body", "没有可修改的字段");
        }
        AuthPrincipal principal = CurrentUser.principal();
        Message message = requireForUpdate(principal.teamId(), messageId);
        MessageAuditSnapshot before = MessageAuditSnapshot.of(message);

        if (request.hasTitle()) {
            message.setTitle(MessageRules.requireTitle(request.getTitle()));
        }
        if (request.hasContent()) {
            message.setContent(MessageRules.requireContent(request.getContent()));
        }
        if (request.hasStatus()) {
            MessageStatus target = MessageRules.requireStatus(request.getStatus());
            MessageRules.requireTransition(message.getStatus(), target);
            if (target == MessageStatus.PUBLISHED && message.getStatus() != MessageStatus.PUBLISHED) {
                message.setStatus(target);
                message.setPublishedAt(ShanghaiTime.now());
            } else if (target != message.getStatus()) {
                message.setStatus(target);
            }
        }
        message.setUpdatedBy(principal.userId());
        messageMapper.updateById(message);
        evictPublicCacheAfterCommit(principal.teamId());
        auditRecorder.recordCurrent("MESSAGE_UPDATE", "MESSAGE", messageId,
                before, MessageAuditSnapshot.of(message));
        log.info("message updated, messageId={}, status={}", messageId, message.getStatus().code());
        return queryService.adminSummary(messageId);
    }

    @Transactional
    public MessageDeleteResult delete(Long messageId) {
        AuthPrincipal principal = CurrentUser.principal();
        Message message = requireForUpdate(principal.teamId(), messageId);
        MessageAuditSnapshot before = MessageAuditSnapshot.of(message);
        message.setUpdatedBy(principal.userId());
        messageMapper.updateById(message);
        messageMapper.deleteById(message.getId());
        evictPublicCacheAfterCommit(principal.teamId());
        auditRecorder.recordCurrent("MESSAGE_DELETE", "MESSAGE", messageId,
                before, MessageAuditSnapshot.deleted(message));
        log.info("message deleted, messageId={}", messageId);
        return new MessageDeleteResult(true);
    }

    private void evictPublicCacheAfterCommit(Long teamId) {
        AfterCommit.run(() -> {
            try {
                publicCache.evict(teamId);
            } catch (RuntimeException ex) {
                log.warn("public message cache evict failed, teamId={}", teamId, ex);
            }
        });
    }

    private Message requireForUpdate(Long teamId, Long messageId) {
        Message message = messageMapper.selectByIdForUpdate(messageId, teamId);
        if (message == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "消息不存在");
        }
        return message;
    }
}
