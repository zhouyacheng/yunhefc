package com.yunhefc.contracts.security;

/**
 * 按用户立即失效其全部已签发 C 端与 B 端会话（P-233 票 07）。
 * 只作用于目标用户，不影响其他用户；调用方需在账号/角色变更提交前调用。
 */
public interface SessionRevocationPort {

    void revokeAll(Long userId);
}
