package com.yunhefc.player.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.infra.storage.ImageStore;
import org.junit.jupiter.api.Test;

import java.util.Map;

class AvatarObjectKeyTest {

    /** 键布局判定走真实 seam（infra.storage.ImageStoreTest 另有穷举）——与 ActivityDomainTest 同口径。 */
    private static boolean issuedAvatarKey(String objectKey) {
        return ImageStore.issuedUnder(objectKey, "avatar");
    }

    @Test
    void returnsRawKeyWhenIssued() {
        assertThat(AvatarObjectKey.normalize("avatar/12/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg",
                AvatarObjectKeyTest::issuedAvatarKey))
                .isEqualTo("avatar/12/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg");
    }

    @Test
    void nullAndBlankMeanNoAvatar() {
        assertThat(AvatarObjectKey.normalize(null, AvatarObjectKeyTest::issuedAvatarKey)).isNull();
        assertThat(AvatarObjectKey.normalize("", AvatarObjectKeyTest::issuedAvatarKey)).isNull();
        assertThat(AvatarObjectKey.normalize("   ", AvatarObjectKeyTest::issuedAvatarKey)).isNull();
    }

    @Test
    void rejectsUnissuedValueWithoutTrimming() {
        // 首尾空白串不匹配原样键，也不做 trim 后放行。
        assertInvalid("  avatar/12/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.png  ");
        assertInvalid("https://oss.example/self.png");
    }

    private void assertInvalid(String value) {
        assertThatThrownBy(() -> AvatarObjectKey.normalize(value, AvatarObjectKeyTest::issuedAvatarKey))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VALIDATION_FAILED)
                .extracting(ex -> ((BusinessException) ex).data())
                .isEqualTo(Map.of("details", Map.of("avatarUrl", AvatarObjectKey.INVALID_MESSAGE)));
    }
}
