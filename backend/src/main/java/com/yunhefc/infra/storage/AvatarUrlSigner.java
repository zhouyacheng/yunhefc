package com.yunhefc.infra.storage;

import com.yunhefc.common.time.ShanghaiTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 头像读响应组装时现签 OSS URL；签名结果只用于响应，不落库、不写入审计快照。
 * 头像专用：缩略图 + 按自然月轮换的长期签名 URL + 响应缓存头，读响应可在客户端复用。
 */
@Component
@RequiredArgsConstructor
public class AvatarUrlSigner {

    /** 头像展示面最大 72px，256px 覆盖 @3x；只缩放不转码，避免小程序 WebP/透明底兼容问题。 */
    public static final String READ_PROCESS = "image/resize,m_lfit,w_256/quality,q_80";
    /** 14 天，小于「月初 + 2 个月」的最短剩余有效期（约 28–29 天）。 */
    private static final int CACHE_TTL_DAYS = 14;
    private static final long CACHE_MAX_AGE_SECONDS = CACHE_TTL_DAYS * 24L * 60 * 60;
    public static final String CACHE_CONTROL =
            "private, max-age=" + CACHE_MAX_AGE_SECONDS + ", immutable";

    private final OssGateway ossGateway;

    public String sign(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return null;
        }
        return ossGateway.signedUrlWithOptions(objectKey,
                new SignedUrlOptions(READ_PROCESS, expiryFor(ShanghaiTime.now()), CACHE_CONTROL));
    }

    /** 同一自然月内返回同一过期时间，保证签名 URL 跨请求完全一致。 */
    static LocalDateTime expiryFor(LocalDateTime now) {
        return now.toLocalDate()
                .withDayOfMonth(1).plusMonths(2)
                .atStartOfDay();
    }
}
