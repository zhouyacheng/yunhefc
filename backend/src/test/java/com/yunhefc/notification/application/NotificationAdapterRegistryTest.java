package com.yunhefc.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.yunhefc.contracts.activity.ActivitySignupReadPort;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.notification.adapter.AccountApprovedAdapter;
import com.yunhefc.notification.adapter.AccountDisabledAdapter;
import com.yunhefc.notification.adapter.ActivityCancelledAdapter;
import com.yunhefc.notification.adapter.ActivityCreatedAdapter;
import com.yunhefc.notification.adapter.ContentReportedAdapter;
import com.yunhefc.notification.adapter.MatchCancelledAdapter;
import com.yunhefc.notification.adapter.MatchPostponedAdapter;
import com.yunhefc.notification.adapter.NotificationAdapter;
import com.yunhefc.notification.adapter.NotificationEvent;
import com.yunhefc.notification.adapter.RegistrationConfirmedAdapter;
import com.yunhefc.notification.adapter.RoleChangedAdapter;
import com.yunhefc.notification.adapter.VoteCancelledAdapter;
import com.yunhefc.notification.adapter.VoteCreatedAdapter;
import com.yunhefc.notification.adapter.WaitlistPromotedAdapter;
import com.yunhefc.notification.domain.Notification;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class NotificationAdapterRegistryTest {

    @Test
    void routesEveryNotificationEventTypeToItsAdapter() {
        NotificationAdapterRegistry registry = validatedRegistry(allAdapters());

        assertThat(EventTypes.NOTIFICATION_EVENTS).isNotEmpty();
        for (String eventType : EventTypes.NOTIFICATION_EVENTS) {
            assertThat(registry.require(eventType).eventType()).isEqualTo(eventType);
        }
    }

    @Test
    void failsFastWhenNotificationEventHasNoAdapter() {
        List<NotificationAdapter<?>> adapters = new ArrayList<>(allAdapters());
        adapters.removeIf(adapter -> EventTypes.VOTE_CANCELLED.equals(adapter.eventType()));

        NotificationAdapterRegistry registry = new NotificationAdapterRegistry(adapters);
        assertThatThrownBy(registry::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EventTypes.VOTE_CANCELLED);
    }

    @Test
    void failsFastOnDuplicateAdapterForSameEventType() {
        List<NotificationAdapter<?>> adapters = new ArrayList<>(allAdapters());
        adapters.add(new VoteCreatedAdapter(mock(UserAccountReadPort.class)));

        NotificationAdapterRegistry registry = new NotificationAdapterRegistry(adapters);
        assertThatThrownBy(registry::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EventTypes.VOTE_CREATED);
    }

    @Test
    void failsFastOnAdapterOutsideNotificationEvents() {
        List<NotificationAdapter<?>> adapters = new ArrayList<>(allAdapters());
        adapters.add(new NotificationAdapter<Void>() {
            @Override
            public String eventType() {
                return EventTypes.AUDIT_RECORDED;
            }

            @Override
            protected Class<Void> payloadType() {
                return Void.class;
            }

            @Override
            protected List<Long> recipients(NotificationEvent event, Void payload) {
                return List.of();
            }

            @Override
            protected Notification build(NotificationEvent event, Void payload, Long userId) {
                throw new UnsupportedOperationException();
            }
        });

        NotificationAdapterRegistry registry = new NotificationAdapterRegistry(adapters);
        assertThatThrownBy(registry::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EventTypes.AUDIT_RECORDED);
    }

    @Test
    void requireRejectsEventTypeWithoutAdapter() {
        NotificationAdapterRegistry registry = validatedRegistry(allAdapters());

        assertThatThrownBy(() -> registry.require(EventTypes.AUDIT_RECORDED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(EventTypes.AUDIT_RECORDED);
    }

    private static NotificationAdapterRegistry validatedRegistry(
            List<NotificationAdapter<?>> adapters) {
        NotificationAdapterRegistry registry = new NotificationAdapterRegistry(adapters);
        registry.validate();
        return registry;
    }

    private static List<NotificationAdapter<?>> allAdapters() {
        UserAccountReadPort accounts = mock(UserAccountReadPort.class);
        return List.of(
                new RegistrationConfirmedAdapter(),
                new WaitlistPromotedAdapter(),
                new MatchPostponedAdapter(mock(RegistrationReadPort.class)),
                new MatchCancelledAdapter(mock(RegistrationReadPort.class)),
                new ActivityCreatedAdapter(accounts),
                new ActivityCancelledAdapter(mock(ActivitySignupReadPort.class)),
                new ContentReportedAdapter(accounts),
                new VoteCreatedAdapter(accounts),
                new VoteCancelledAdapter(accounts),
                new AccountApprovedAdapter(),
                new AccountDisabledAdapter(),
                new RoleChangedAdapter());
    }
}
