package com.yunhefc.infra.storage;

import java.time.LocalDateTime;

/**
 * 读出签名 URL 的参数：图片处理、过期时间（Asia/Shanghai 墙钟）与响应 Cache-Control。
 * {@code process}/{@code cacheControl} 可为空；过期时间必填。
 */
public record SignedUrlOptions(String process, LocalDateTime expiresAt, String cacheControl) {

    public SignedUrlOptions {
        if (expiresAt == null) {
            throw new IllegalArgumentException("expiresAt 不能为空");
        }
    }
}
