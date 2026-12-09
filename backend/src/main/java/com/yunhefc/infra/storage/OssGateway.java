package com.yunhefc.infra.storage;

import com.yunhefc.common.time.ShanghaiTime;

/**
 * 私有 OSS 访问端口；domain 与 controller 不接触 OSS SDK。
 */
public interface OssGateway {

    /** 常规读出的默认签名 URL 有效期（分钟）。 */
    int DEFAULT_SIGNED_URL_TTL_MINUTES = 15;

    void putObject(String objectKey, byte[] content, String contentType);

    /**
     * 生成 15 分钟签名 URL；用于上传预览、投票选项图等短期读。
     * 页面展示图片（头像、活动/相册、赞助）应使用 {@link ImageUrlSigner} 的长期签名。
     */
    default String signedUrl(String objectKey) {
        return signedUrl(objectKey, null);
    }

    /**
     * 生成带图片处理参数的 15 分钟签名 URL；{@code process} 为空时等同 {@link #signedUrl(String)}。
     * 仅用于短期读；页面展示图片请使用 {@link ImageUrlSigner#signLongLived(String, String)}。
     */
    default String signedUrl(String objectKey, String process) {
        return signedUrlWithOptions(objectKey, new SignedUrlOptions(
                process, ShanghaiTime.now().plusMinutes(DEFAULT_SIGNED_URL_TTL_MINUTES), null));
    }

    /**
     * 生成指定过期时间与响应缓存头的签名 URL。
     * 相同入参必须生成完全相同的 URL，头像依赖这一点跨请求复用客户端缓存。
     */
    String signedUrlWithOptions(String objectKey, SignedUrlOptions options);

    boolean exists(String objectKey);

    byte[] getObject(String objectKey);

    void deleteObject(String objectKey);
}
