package com.yunhefc.infra.storage;

import com.yunhefc.common.time.ShanghaiTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 图片读响应组装时现签 OSS URL；签名结果只用于响应，不落库、不写入审计快照。
 * 头像、活动/相册与赞助图片共用按自然月轮换的长期签名 URL 与响应缓存头，读响应可在客户端复用；
 * 上传预览与投票选项图等短期读仍走 {@link OssGateway#signedUrl(String)} 的 15 分钟签名。
 */
@Component
@RequiredArgsConstructor
public class ImageUrlSigner {

    /** 头像展示面最大 72px，256px 覆盖 @3x；只缩放不转码，避免小程序 WebP/透明底兼容问题。 */
    public static final String AVATAR_PROCESS = "image/resize,m_lfit,w_256/quality,q_80";
    /** 14 天，小于「月初 + 2 个月」的最短剩余有效期（约 28–29 天）。 */
    private static final int CACHE_TTL_DAYS = 14;
    private static final long CACHE_MAX_AGE_SECONDS = CACHE_TTL_DAYS * 24L * 60 * 60;
    public static final String CACHE_CONTROL =
            "private, max-age=" + CACHE_MAX_AGE_SECONDS + ", immutable";

    private final OssGateway ossGateway;

    /** 头像读 URL：缩略图 + 长期签名 + 响应缓存头。 */
    public String signAvatar(String objectKey) {
        return signLongLived(objectKey, AVATAR_PROCESS);
    }

    /** 图片读 URL（无图片处理参数）：长期签名 + 响应缓存头。 */
    public String signLongLived(String objectKey) {
        return signLongLived(objectKey, null);
    }

    /** 带图片处理参数的图片读 URL；{@code process} 为空时等同 {@link #signLongLived(String)}。 */
    public String signLongLived(String objectKey, String process) {
        if (objectKey == null || objectKey.isBlank()) {
            return null;
        }
        return ossGateway.signedUrlWithOptions(objectKey,
                new SignedUrlOptions(process, expiryFor(ShanghaiTime.now()), CACHE_CONTROL));
    }

    /** 批量长期签名，保持入参顺序；入参中的空对象键保留为 {@code null}。 */
    public List<String> signAllLongLived(Collection<String> objectKeys) {
        return objectKeys.stream().map(this::signLongLived).toList();
    }

    /** 同一自然月内返回同一过期时间，保证签名 URL 跨请求完全一致。 */
    static LocalDateTime expiryFor(LocalDateTime now) {
        return now.toLocalDate()
                .withDayOfMonth(1).plusMonths(2)
                .atStartOfDay();
    }
}
