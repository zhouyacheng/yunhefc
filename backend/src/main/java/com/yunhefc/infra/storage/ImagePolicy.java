package com.yunhefc.infra.storage;

/**
 * 图片上传策略：对象键前缀、体积上限与超限文案由调用方决定，ImageStore 只消费。
 */
public record ImagePolicy(String prefix, long maxBytes, String tooLargeMessage) {

    /** prefix 必须是单段（非空、不含 /），否则 ImageStore 生成的键过不了自身 issuedTo/issuedUnder 判定。 */
    public ImagePolicy {
        if (prefix == null || prefix.isEmpty() || prefix.indexOf('/') >= 0) {
            throw new IllegalArgumentException("ImagePolicy.prefix 必须是非空且不含 / 的单段对象键前缀");
        }
    }
}
