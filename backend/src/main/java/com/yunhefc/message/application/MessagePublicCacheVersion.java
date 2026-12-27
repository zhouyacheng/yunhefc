package com.yunhefc.message.application;

/**
 * C 端公共消息缓存版本标识：球队与当前版本令牌。
 */
public record MessagePublicCacheVersion(Long teamId, String token) {
}
