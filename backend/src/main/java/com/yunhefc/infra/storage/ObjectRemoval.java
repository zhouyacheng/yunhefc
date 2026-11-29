package com.yunhefc.infra.storage;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collection;
import java.util.List;

/**
 * OSS 对象的 best-effort 删除：失败只记 WARN，不影响业务结果。
 * 业务删除路径用 deleteAfterCommit——时机是本 module 的 implementation：存在活动事务时推迟到提交后执行，
 * 避免回滚后对象已被删除（无事务时「提交后」即当前）；remove 用于上传失败补偿，立即执行。
 */
@Component
@RequiredArgsConstructor
public class ObjectRemoval {

    private static final Logger log = LoggerFactory.getLogger(ObjectRemoval.class);

    private final OssGateway ossGateway;

    public void remove(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        try {
            ossGateway.deleteObject(objectKey);
        } catch (RuntimeException ex) {
            log.warn("object delete failed, objectKey={}", objectKey, ex);
        }
    }

    /** 记录删除路径的批量回收：null/空串跳过；存在活动事务时推迟到提交后执行，无事务则立即执行。 */
    public void deleteAfterCommit(Collection<String> objectKeys) {
        if (objectKeys == null) {
            return;
        }
        List<String> keys = objectKeys.stream()
                .filter(objectKey -> objectKey != null && !objectKey.isBlank())
                .toList();
        if (keys.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    keys.forEach(ObjectRemoval.this::remove);
                }
            });
        } else {
            keys.forEach(this::remove);
        }
    }
}
