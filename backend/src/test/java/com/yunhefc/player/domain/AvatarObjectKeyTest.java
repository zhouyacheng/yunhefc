package com.yunhefc.player.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.Predicate;

class AvatarObjectKeyTest {

    /** 布局判定由调用方注入（真实实现在 infra.storage.ImageStore，穷举用例见其测试）；此处钉住 normalize 契约。 */
    private static final Predicate<String> ISSUED = key -> key.startsWith("avatar/");

    @Test
    void returnsRawKeyWhenIssued() {
        assertThat(AvatarObjectKey.normalize("avatar/12/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg", ISSUED))
                .isEqualTo("avatar/12/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.jpg");
    }

    @Test
    void nullAndBlankMeanNoAvatar() {
        assertThat(AvatarObjectKey.normalize(null, ISSUED)).isNull();
        assertThat(AvatarObjectKey.normalize("", ISSUED)).isNull();
        assertThat(AvatarObjectKey.normalize("   ", ISSUED)).isNull();
    }

    @Test
    void rejectsUnissuedValueWithoutTrimming() {
        // 首尾空白串不匹配原样键，也不做 trim 后放行。
        assertInvalid("  avatar/12/01J9ZQ8K3M4N5P6Q7R8S9T0VWX.png  ");
        assertInvalid("https://oss.example/self.png");
    }

    private void assertInvalid(String value) {
        assertThatThrownBy(() -> AvatarObjectKey.normalize(value, ISSUED))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.VALIDATION_FAILED)
                .extracting(ex -> ((BusinessException) ex).data())
                .isEqualTo(Map.of("details", Map.of("avatarUrl", AvatarObjectKey.INVALID_MESSAGE)));
    }
}
