package com.yunhefc.contracts.security;

/**
 * 按用户立即失效其全部已签发 C 端与 B 端会话（P-233 票 07）。
 * 只作用于目标用户，不影响其他用户。
 * <p>
 * 调用约束：Redis 写入立即生效、不随数据库事务回滚，调用方应在所有校验与写操作完成后调用；
 * 若同一请求还要建立新会话（如 AUTH-03/AUTH-21），必须在 {@code AuthSessionService.establish}
 * 之前调用，否则新会话会携带失效前的代数而被立即拒绝。
 */
public interface SessionRevocationPort {

    void revokeAll(Long userId);
}
