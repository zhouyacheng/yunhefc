package com.yunhefc.infra.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.common.time.ShanghaiTime;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

class ImageUrlSignerTest {

    private final RecordingGateway gateway = new RecordingGateway();
    private final ImageUrlSigner signer = new ImageUrlSigner(gateway);

    @Test
    void blankObjectKeyYieldsNoUrl() {
        assertThat(signer.signLongLived(null)).isNull();
        assertThat(signer.signLongLived(" ")).isNull();
        assertThat(signer.signAvatar(null)).isNull();
        assertThat(signer.signAvatar(" ")).isNull();
    }

    @Test
    void signsAvatarWithThumbnailProcessLongExpiryAndCacheControl() {
        String url = signer.signAvatar("avatar/7/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg");

        assertThat(url).isEqualTo("signed");
        assertThat(gateway.objectKey).isEqualTo("avatar/7/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg");
        assertThat(gateway.process).isEqualTo(ImageUrlSigner.AVATAR_PROCESS);
        assertThat(gateway.cacheControl).isEqualTo(ImageUrlSigner.CACHE_CONTROL);
        LocalDateTime now = ShanghaiTime.now();
        assertThat(gateway.expiresAt).isAfter(now.plusDays(27));
        assertThat(gateway.expiresAt).isBefore(now.plusDays(63));
    }

    @Test
    void signsImageWithoutProcessUsingLongExpiryAndCacheControl() {
        String url = signer.signLongLived("activity/7/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg");

        assertThat(url).isEqualTo("signed");
        assertThat(gateway.process).isNull();
        assertThat(gateway.cacheControl).isEqualTo(ImageUrlSigner.CACHE_CONTROL);
        LocalDateTime now = ShanghaiTime.now();
        assertThat(gateway.expiresAt).isAfter(now.plusDays(27));
        assertThat(gateway.expiresAt).isBefore(now.plusDays(63));
    }

    @Test
    void signsImageWithProcessUsingLongExpiryAndCacheControl() {
        String url = signer.signLongLived("content/7/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg",
                "image/resize,m_lfit,w_480/quality,q_80");

        assertThat(url).isEqualTo("signed");
        assertThat(gateway.process).isEqualTo("image/resize,m_lfit,w_480/quality,q_80");
        assertThat(gateway.cacheControl).isEqualTo(ImageUrlSigner.CACHE_CONTROL);
    }

    @Test
    void signsAllLongLivedPreservingOrderAndBlankEntries() {
        List<String> urls = signer.signAllLongLived(List.of(
                "activity/7/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg",
                " ",
                "sponsor/7/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg"));

        assertThat(urls).hasSize(3);
        assertThat(urls.get(0)).isEqualTo("signed");
        assertThat(urls.get(1)).isNull();
        assertThat(urls.get(2)).isEqualTo("signed");
    }

    @Test
    void expiryIsStableWithinCalendarMonthInShanghai() {
        LocalDateTime first = ImageUrlSigner.expiryFor(LocalDateTime.of(2026, 12, 1, 0, 0));
        LocalDateTime last = ImageUrlSigner.expiryFor(LocalDateTime.of(2026, 12, 31, 23, 59, 59));

        assertThat(last).isEqualTo(first);
        assertThat(first).isEqualTo(LocalDateTime.of(2027, 2, 1, 0, 0));
    }

    @Test
    void expiryMovesAtShanghaiMonthBoundary() {
        LocalDateTime december = ImageUrlSigner.expiryFor(LocalDateTime.of(2026, 12, 31, 23, 59, 59));
        LocalDateTime january = ImageUrlSigner.expiryFor(LocalDateTime.of(2027, 1, 1, 0, 0));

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
