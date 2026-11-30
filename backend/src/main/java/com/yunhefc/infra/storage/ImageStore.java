package com.yunhefc.infra.storage;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.util.Ulid;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 图片上传 module：读取、体积、格式嗅探、对象键、OSS 写入与签名收在 implementation；
 * 调用方只提供 ImagePolicy、owner 用户 ID 与后续领域动作。
 */
@Component
@RequiredArgsConstructor
public class ImageStore {

    private static final Logger log = LoggerFactory.getLogger(ImageStore.class);

    /** 对象键布局 {prefix}/{ownerUserId}/{ULID}.{ext}（04 §5.38）；与 objectKey() 生成同源，键布局只在本 module 定义。
     * prefix 段只做「非空且不含 /」的宽松切分，正确性由与入参 prefix 的精确比较保证，不另加字符集约束
     * （该约束由 ImagePolicy 构造器钉住）。 */
    private static final Pattern KEY_LAYOUT =
            Pattern.compile("^([^/]+)/(\\d+)/[0-9A-HJKMNP-TV-Z]{26}\\.(jpg|png|webp)$");

    private final OssGateway ossGateway;
    private final ObjectRemoval objectRemoval;

    /** 该对象键是否由本 module 签发给指定 owner；用于写入口替代逐域的反向正则。 */
    public static boolean issuedTo(String objectKey, String prefix, long ownerUserId) {
        return matchesLayout(objectKey, prefix, ownerUserId);
    }

    /** 同上，前缀取上传 policy（签发与判定共用同一 ImagePolicy 即不漂移）。 */
    public static boolean issuedTo(String objectKey, ImagePolicy policy, long ownerUserId) {
        return issuedTo(objectKey, policy.prefix(), ownerUserId);
    }

    /** 该对象键是否由本 module 在指定前缀下签发（不校验 owner）。 */
    public static boolean issuedUnder(String objectKey, String prefix) {
        return matchesLayout(objectKey, prefix, null);
    }

    /** 同上，前缀取上传 policy。 */
    public static boolean issuedUnder(String objectKey, ImagePolicy policy) {
        return issuedUnder(objectKey, policy.prefix());
    }

    private static boolean matchesLayout(String objectKey, String prefix, Long ownerUserId) {
        if (objectKey == null) {
            return false;
        }
        Matcher matcher = KEY_LAYOUT.matcher(objectKey);
        return matcher.matches() && matcher.group(1).equals(prefix)
                && (ownerUserId == null || Long.toString(ownerUserId).equals(matcher.group(2)));
    }

    private static String objectKey(String prefix, long ownerUserId, String extension) {
        return prefix + "/" + ownerUserId + "/" + Ulid.generate() + "." + extension;
    }

    public StoredImage store(MultipartFile file, ImagePolicy policy, long ownerUserId) {
        byte[] content = read(file);
        if (content.length > policy.maxBytes()) {
            throw ImageSniffer.invalidFile(policy.tooLargeMessage());
        }
        ImageSniffer.Format format = ImageSniffer.sniff(content);
        String objectKey = objectKey(policy.prefix(), ownerUserId, format.extension());
        try {
            ossGateway.putObject(objectKey, content, format.contentType());
        } catch (RuntimeException ex) {
            log.warn("image upload failed, prefix={}, objectKey={}", policy.prefix(), objectKey, ex);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
        return new StoredImage(objectKey, ossGateway.signedUrl(objectKey), objectRemoval);
    }

    private byte[] read(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ImageSniffer.invalidFile(ImageSniffer.EMPTY_MESSAGE);
        }
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw ImageSniffer.invalidFile(ImageSniffer.CORRUPT_MESSAGE);
        }
    }
}
