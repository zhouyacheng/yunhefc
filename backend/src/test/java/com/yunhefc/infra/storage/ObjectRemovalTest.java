package com.yunhefc.infra.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Arrays;
import java.util.List;

class ObjectRemovalTest {

    private static final Logger LOGGER = (Logger) LoggerFactory.getLogger(ObjectRemoval.class);

    private final OssGateway ossGateway = mock(OssGateway.class);
    private final ObjectRemoval removal = new ObjectRemoval(ossGateway);

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void removesEveryObjectImmediatelyWithoutTransaction() {
        removal.deleteAfterCommit(List.of("vote/1/a.jpg", "content/1/b.png"));

        verify(ossGateway).deleteObject("vote/1/a.jpg");
        verify(ossGateway).deleteObject("content/1/b.png");
    }

    @Test
    void defersUntilTransactionCommits() {
        TransactionSynchronizationManager.initSynchronization();

        removal.deleteAfterCommit(List.of("vote/1/a.jpg"));
        verify(ossGateway, never()).deleteObject("vote/1/a.jpg");

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

        verify(ossGateway).deleteObject("vote/1/a.jpg");
    }

    /** 提交前只登记不删除；回滚后 afterCommit 不触发，对象保持原样（删除时机不变量的另一半）。 */
    @Test
    void rolledBackTransactionNeverDeletes() {
        TransactionSynchronizationManager.initSynchronization();

        removal.deleteAfterCommit(List.of("vote/1/a.jpg"));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization.afterCompletion(
                        TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(ossGateway, never()).deleteObject("vote/1/a.jpg");
    }

    @Test
    void skipsNullOrEmptyCollections() {
        removal.deleteAfterCommit(null);
        removal.deleteAfterCommit(List.of());

        verifyNoInteractions(ossGateway);
    }

    @Test
    void filtersBlankAndNullKeys() {
        removal.deleteAfterCommit(Arrays.asList(null, "", "   "));

        verifyNoInteractions(ossGateway);
    }

    @Test
    void ossFailureIsSwallowedAndRemainingObjectsStillDeleted() {
        doThrow(new IllegalStateException("oss down")).when(ossGateway).deleteObject("vote/1/a.jpg");
        ListAppender<ILoggingEvent> appender = attachAppender();

        try {
            assertThatCode(() -> removal.deleteAfterCommit(List.of("vote/1/a.jpg", "vote/1/b.png")))
                    .doesNotThrowAnyException();
        } finally {
            LOGGER.detachAppender(appender);
        }

        verify(ossGateway).deleteObject("vote/1/b.png");
        assertThat(appender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("vote/1/a.jpg");
            assertThat(event.getThrowableProxy()).isNotNull();
        });
    }

    @Test
    void removeDeletesSingleObjectAndSwallowsFailures() {
        removal.remove(null);
        removal.remove("  ");
        verifyNoInteractions(ossGateway);

        doThrow(new IllegalStateException("oss down")).when(ossGateway).deleteObject("avatar/1/a.jpg");
        ListAppender<ILoggingEvent> appender = attachAppender();
        try {
            assertThatCode(() -> removal.remove("avatar/1/a.jpg")).doesNotThrowAnyException();
        } finally {
            LOGGER.detachAppender(appender);
        }

        verify(ossGateway).deleteObject("avatar/1/a.jpg");
        assertThat(appender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("avatar/1/a.jpg");
        });
    }

    private ListAppender<ILoggingEvent> attachAppender() {
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        LOGGER.addAppender(appender);
        return appender;
    }
}
