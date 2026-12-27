package com.yunhefc.message.application;

import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.message.dto.MessageDtos.MessageCreateRequest;
import com.yunhefc.message.infrastructure.MessageMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class MessageAdminApplicationServiceTest {

    private static final Long TEAM_ID = 1L;

    private final MessageMapper messageMapper = mock(MessageMapper.class);
    private final MessageQueryService queryService = mock(MessageQueryService.class);
    private final AuditRecorder auditRecorder = mock(AuditRecorder.class);
    private final MessagePublicCachePort publicCache = mock(MessagePublicCachePort.class);
    private final MessageAdminApplicationService service =
            new MessageAdminApplicationService(messageMapper, queryService, auditRecorder, publicCache);

    @BeforeEach
    void setUp() {
        AuthPrincipal principal = new AuthPrincipal(9L, "13800000000", 1, TEAM_ID,
                "管理员", Set.of(), Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void createEvictsPublicCacheOnlyAfterCommit() {
        service.create(new MessageCreateRequest("标题", "正文", 1));

        verify(publicCache, never()).evict(TEAM_ID);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
        verify(publicCache).evict(TEAM_ID);
    }

    @Test
    void evictFailureAfterCommitDoesNotPropagate() {
        service.create(new MessageCreateRequest("标题", "正文", 1));
        doThrow(new RuntimeException("evict failed")).when(publicCache).evict(TEAM_ID);

        assertThatCode(() -> TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit))
                .doesNotThrowAnyException();
        verify(publicCache).evict(TEAM_ID);
    }

    @Test
    void rollbackDoesNotEvictPublicCache() {
        doThrow(new RuntimeException("audit failed"))
                .when(auditRecorder).recordCurrent(anyString(), anyString(), any(), any(), any());

        assertThatThrownBy(() -> service.create(new MessageCreateRequest("标题", "正文", 1)))
                .isInstanceOf(RuntimeException.class);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(publicCache, never()).evict(TEAM_ID);
    }
}
