package com.yunhefc.infra.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.common.time.ShanghaiTime;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

class AvatarUrlSignerTest {

    private final RecordingGateway gateway = new RecordingGateway();
    private final AvatarUrlSigner signer = new AvatarUrlSigner(gateway);

    @Test
    void blankObjectKeyYieldsNoUrl() {
        assertThat(signer.sign(null)).isNull();
        assertThat(signer.sign(" ")).isNull();
    }

    @Test
    void signsWithThumbnailProcessLongExpiryAndCacheControl() {
        String url = signer.sign("avatar/7/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg");

        assertThat(url).isEqualTo("signed");
        assertThat(gateway.objectKey).isEqualTo("avatar/7/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg");
        assertThat(gateway.process).isEqualTo(AvatarUrlSigner.READ_PROCESS);
        assertThat(gateway.cacheControl).isEqualTo(AvatarUrlSigner.CACHE_CONTROL);
        LocalDateTime now = ShanghaiTime.now();
        assertThat(gateway.expiresAt).isAfter(now.plusDays(27));
        assertThat(gateway.expiresAt).isBefore(now.plusDays(63));
    }

    @Test
    void expiryIsStableWithinCalendarMonthInShanghai() {
        LocalDateTime first = AvatarUrlSigner.expiryFor(LocalDateTime.of(2026, 12, 1, 0, 0));
        LocalDateTime last = AvatarUrlSigner.expiryFor(LocalDateTime.of(2026, 12, 31, 23, 59, 59));

        assertThat(last).isEqualTo(first);
        assertThat(first).isEqualTo(LocalDateTime.of(2027, 2, 1, 0, 0));
    }

    @Test
    void expiryMovesAtShanghaiMonthBoundary() {
        LocalDateTime december = AvatarUrlSigner.expiryFor(LocalDateTime.of(2026, 12, 31, 23, 59, 59));
        LocalDateTime january = AvatarUrlSigner.expiryFor(LocalDateTime.of(2027, 1, 1, 0, 0));

        assertThat(december).isEqualTo(LocalDateTime.of(2027, 2, 1, 0, 0));
        assertThat(january).isEqualTo(LocalDateTime.of(2027, 3, 1, 0, 0));
    }

    private static final class RecordingGateway implements OssGateway {

        private String objectKey;
        private String process;
        private LocalDateTime expiresAt;
        private String cacheControl;

        @Override
        public void putObject(String objectKey, byte[] content, String contentType) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String signedUrlWithOptions(String objectKey, SignedUrlOptions options) {
            this.objectKey = objectKey;
            this.process = options.process();
            this.expiresAt = options.expiresAt();
            this.cacheControl = options.cacheControl();
            return "signed";
        }

        @Override
        public boolean exists(String objectKey) {
            throw new UnsupportedOperationException();
        }

        @Override
        public byte[] getObject(String objectKey) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteObject(String objectKey) {
            throw new UnsupportedOperationException();
        }
    }
}
