package com.yunhefc.infra.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

class ImageStoreTest {

    private static final long MAX_BYTES = 5_242_880L;
    private static final ImagePolicy POLICY =
            new ImagePolicy("avatar", MAX_BYTES, "图片不能超过 5MB");
    private static final String ULID = "01J9ZQ8K3M4N5P6Q7R8S9T0VWX";
    private static final byte[] JPEG = {
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01, 0x02, (byte) 0xFF, (byte) 0xD9};

    private final InMemoryOssGateway ossGateway = new InMemoryOssGateway();
    private final ObjectRemoval objectRemoval = new ObjectRemoval(ossGateway);
    private final ImageStore imageStore = new ImageStore(ossGateway, objectRemoval);

    @Test
    void storesImageWithPolicyPrefixAndSignedUrl() {
        StoredImage stored = imageStore.store(file(JPEG), POLICY, 9L);

        assertThat(ImageStore.issuedTo(stored.objectKey(), "avatar", 9L)).isTrue();
        assertThat(stored.signedUrl()).isEqualTo("mock://oss/" + stored.objectKey());
        assertThat(ossGateway.exists(stored.objectKey())).isTrue();
        assertThat(ossGateway.contentType(stored.objectKey())).isEqualTo("image/jpeg");
    }

    @Test
    void issuedToAcceptsOnlyKeysOfThisLayoutForThatOwner() {
        assertThat(ImageStore.issuedTo("vote/7/" + ULID + ".jpg", "vote", 7L)).isTrue();
        assertThat(ImageStore.issuedTo("vote/7/" + ULID + ".png", "vote", 7L)).isTrue();
        assertThat(ImageStore.issuedTo("vote/7/" + ULID + ".webp", "vote", 7L)).isTrue();

        // 他人对象键、非法前缀、非法扩展名、非法 ULID、空值。
        assertThat(ImageStore.issuedTo("vote/7/" + ULID + ".jpg", "vote", 8L)).isFalse();
        assertThat(ImageStore.issuedTo("content/7/" + ULID + ".jpg", "vote", 7L)).isFalse();
        assertThat(ImageStore.issuedTo("vote/7/" + ULID + ".GIF", "vote", 7L)).isFalse();
        assertThat(ImageStore.issuedTo("vote/7/not-ulid-here.jpg", "vote", 7L)).isFalse();
        assertThat(ImageStore.issuedTo("vote/7/" + ULID.toLowerCase() + ".jpg", "vote", 7L)).isFalse();
        assertThat(ImageStore.issuedTo("vote/07/" + ULID + ".jpg", "vote", 7L)).isFalse();
        assertThat(ImageStore.issuedTo(null, "vote", 7L)).isFalse();
    }

    @Test
    void policyOverloadsUseThePolicyPrefix() {
        assertThat(ImageStore.issuedTo("vote/7/" + ULID + ".jpg", new ImagePolicy("vote", MAX_BYTES, "x"), 7L)).isTrue();
        assertThat(ImageStore.issuedUnder("activity/9/" + ULID + ".webp",
                new ImagePolicy("activity", MAX_BYTES, "x"))).isTrue();
        assertThat(ImageStore.issuedTo("avatar/7/" + ULID + ".jpg", new ImagePolicy("vote", MAX_BYTES, "x"), 7L)).isFalse();
    }

    /** prefix 单段约束在构造处钉住：否则生成的键过不了自身 issuedTo/issuedUnder（键布局生成与判定必须同源）。 */
    @Test
    void policyPrefixMustBeASingleNonBlankSegment() {
        assertThatThrownBy(() -> new ImagePolicy(null, MAX_BYTES, "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ImagePolicy("", MAX_BYTES, "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ImagePolicy("vote/2026", MAX_BYTES, "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void issuedUnderIgnoresOwner() {
        assertThat(ImageStore.issuedUnder("avatar/12/" + ULID + ".png", "avatar")).isTrue();
        assertThat(ImageStore.issuedUnder("avatar/123/" + ULID + ".webp", "avatar")).isTrue();

        assertThat(ImageStore.issuedUnder("https://oss.example/self.png", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder(ULID + ".png", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/abc/" + ULID + ".png", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/12/" + ULID.substring(0, 25) + ".png", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/12/" + ULID + "X.png", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/../" + ULID + ".png", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/12/01J9ZQ8K3M4N5P6Q7R8S9T0VWI.png", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/12/" + ULID + ".png?x=1", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/12/" + ULID + ".jpeg", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/12/" + ULID + ".PNG", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("  avatar/12/" + ULID + ".png  ", "avatar")).isFalse();
        assertThat(ImageStore.issuedUnder("avatar/12/" + ULID + ".jpg", "activity")).isFalse();
        assertThat(ImageStore.issuedUnder(null, "avatar")).isFalse();
    }

    @Test
    void rejectsEmptyFile() {
        assertInvalid(() -> imageStore.store(file(new byte[0]), POLICY, 9L), "文件不能为空");
    }

    @Test
    void rejectsCorruptAndUnsupportedImages() {
        byte[] truncated = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00, 0x00};
        assertInvalid(() -> imageStore.store(file(truncated), POLICY, 9L), "文件内容损坏");

        assertThatThrownBy(() -> imageStore.store(
                file("not an image".getBytes(StandardCharsets.US_ASCII)), POLICY, 9L))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void rejectsUnreadableMultipartFile() throws Exception {
        MultipartFile unreadable = mock(MultipartFile.class);
        when(unreadable.isEmpty()).thenReturn(false);
        when(unreadable.getBytes()).thenThrow(new IOException("read failed"));

        assertInvalid(() -> imageStore.store(unreadable, POLICY, 9L), "文件内容损坏");
    }

    @Test
    void enforcesPolicySizeBoundary() {
        ImagePolicy exact = new ImagePolicy("avatar", JPEG.length, "图片不能超过 5MB");
        assertThatCode(() -> imageStore.store(file(JPEG), exact, 9L)).doesNotThrowAnyException();

        ImagePolicy tooSmall = new ImagePolicy("avatar", JPEG.length - 1, "图片不能超过 5MB");
        assertInvalid(() -> imageStore.store(file(JPEG), tooSmall, 9L), "图片不能超过 5MB");

        ImagePolicy photo = new ImagePolicy("content", JPEG.length - 1, "照片不能超过 5MB");
        assertInvalid(() -> imageStore.store(file(JPEG), photo, 9L), "照片不能超过 5MB");
    }

    @Test
    void enforcesRealFiveMiBPolicyBoundary() {
        ImagePolicy policy = new ImagePolicy("avatar", MAX_BYTES, "图片不能超过 5MB");

        assertThatCode(() -> imageStore.store(file(jpegOfSize((int) MAX_BYTES)), policy, 9L))
                .doesNotThrowAnyException();
        assertInvalid(() -> imageStore.store(file(jpegOfSize((int) MAX_BYTES + 1)), policy, 9L),
                "图片不能超过 5MB");
    }

    @Test
    void mapsPutFailureToInternalError() {
        OssGateway failing = new InMemoryOssGateway() {
            @Override
            public void putObject(String objectKey, byte[] content, String contentType) {
                throw new IllegalStateException("oss unavailable");
            }
        };
        ImageStore failingStore = new ImageStore(failing, new ObjectRemoval(failing));

        assertThatThrownBy(() -> failingStore.store(file(JPEG), POLICY, 9L))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
    }

    @Test
    void discardRemovesObjectAndDegradesOnDeleteFailure() {
        StoredImage stored = imageStore.store(file(JPEG), POLICY, 9L);
        stored.discard();
        assertThat(ossGateway.exists(stored.objectKey())).isFalse();

        StoredImage failing = imageStore.store(file(JPEG), POLICY, 9L);
        ossGateway.failDeleteOn(failing.objectKey());
        Logger logger = (Logger) LoggerFactory.getLogger(ObjectRemoval.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatCode(failing::discard).doesNotThrowAnyException();
        } finally {
            logger.detachAppender(appender);
        }
        assertThat(appender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains(failing.objectKey());
        });
    }

    private MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "image.jpg", "image/jpeg", content);
    }

    private byte[] jpegOfSize(int size) {
        byte[] content = new byte[size];
        content[0] = (byte) 0xFF;
        content[1] = (byte) 0xD8;
        content[2] = (byte) 0xFF;
        content[content.length - 2] = (byte) 0xFF;
        content[content.length - 1] = (byte) 0xD9;
        return content;
    }

    private void assertInvalid(Runnable action, String message) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(ex.data()).isEqualTo(
                            Map.of("details", Map.of("file", message)));
                });
    }
}
