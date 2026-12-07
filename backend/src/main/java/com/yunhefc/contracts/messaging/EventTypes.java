package com.yunhefc.contracts.messaging;

import java.util.Set;

public final class EventTypes {

    public static final String AUDIT_RECORDED = "AUDIT_RECORDED";
    public static final String ROLE_CHANGED = "ROLE_CHANGED";
    public static final String ACCOUNT_APPROVED = "ACCOUNT_APPROVED";
    public static final String ACCOUNT_DISABLED = "ACCOUNT_DISABLED";
    public static final String REGISTRATION_CONFIRMED = "REGISTRATION_CONFIRMED";
    public static final String WAITLIST_PROMOTED = "WAITLIST_PROMOTED";
    public static final String MATCH_POSTPONED = "MATCH_POSTPONED";
    public static final String MATCH_CANCELLED = "MATCH_CANCELLED";
    public static final String ACTIVITY_CREATED = "ACTIVITY_CREATED";
    public static final String ACTIVITY_CANCELLED = "ACTIVITY_CANCELLED";
    public static final String CONTENT_REPORTED = "CONTENT_REPORTED";
    public static final String VOTE_CREATED = "VOTE_CREATED";
    public static final String VOTE_CANCELLED = "VOTE_CANCELLED";
    public static final String FIXED_GROUP_PUBLISHED = "FIXED_GROUP_PUBLISHED";

    /**
     * 投递到通知通道并被站内信处理器处理的领域事件；新增类型时只维护此处。
     */
    public static final Set<String> NOTIFICATION_EVENTS = Set.of(
            ROLE_CHANGED, ACCOUNT_APPROVED, ACCOUNT_DISABLED,
            REGISTRATION_CONFIRMED, WAITLIST_PROMOTED,
            MATCH_POSTPONED, MATCH_CANCELLED,
            ACTIVITY_CREATED, ACTIVITY_CANCELLED, CONTENT_REPORTED,
            VOTE_CREATED, VOTE_CANCELLED, FIXED_GROUP_PUBLISHED);

    private EventTypes() {
    }
}
