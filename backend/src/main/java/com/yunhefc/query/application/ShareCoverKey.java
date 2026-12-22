package com.yunhefc.query.application;

/**
 * 分享封面资源标识：类型 + 资源 ID + 比例；suffix 同时用于缓存键与日志定位，避免格式漂移。
 */
public record ShareCoverKey(ShareCoverKind kind, Long resourceId, ShareCoverRatio ratio) {

    public String suffix() {
        return kind.code() + ":" + resourceId + ":" + ratio.code();
    }
}
