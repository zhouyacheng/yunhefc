package com.yunhefc.sponsor.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SponsorDomainTest {

    @Test
    void tierCodesAndLabelsFollow04() {
        assertThat(SponsorTier.PLATINUM.code()).isZero();
        assertThat(SponsorTier.GOLD.code()).isEqualTo(1);
        assertThat(SponsorTier.SPECIAL_SUPPORT.code()).isEqualTo(2);
        assertThat(SponsorTier.PLATINUM.label()).isEqualTo("PLATINUM");
        assertThat(SponsorTier.of(1)).isEqualTo(SponsorTier.GOLD);
        assertThatThrownBy(() -> SponsorTier.of(3)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nameIsTrimmedAndLimited() {
        assertThat(SponsorRules.requireName("  云河体育  ")).isEqualTo("云河体育");
        assertValidation(() -> SponsorRules.requireName("   "), "name");
        assertValidation(() -> SponsorRules.requireName("名".repeat(51)), "name");
        assertThat(SponsorRules.requireName("名".repeat(50))).hasSize(50);
    }

    @Test
    void descriptionIsNormalizedToEmptyStringAndLimited() {
        assertThat(SponsorRules.normalizeDescription(null)).isEmpty();
        assertThat(SponsorRules.normalizeDescription("  长期支持  ")).isEqualTo("长期支持");
        assertValidation(() -> SponsorRules.normalizeDescription("简".repeat(501)), "description");
        assertThat(SponsorRules.normalizeDescription("简".repeat(500))).hasSize(500);
    }

    @Test
    void tierAndDirectionAreWhitelisted() {
        assertThat(SponsorRules.requireTier(0)).isEqualTo(SponsorTier.PLATINUM);
        assertThat(SponsorRules.requireTier(2)).isEqualTo(SponsorTier.SPECIAL_SUPPORT);
        assertValidation(() -> SponsorRules.requireTier(null), "tier");
        assertValidation(() -> SponsorRules.requireTier(3), "tier");
        assertThat(SponsorRules.requireDirection("up")).isEqualTo("up");
        assertThat(SponsorRules.requireDirection("down")).isEqualTo("down");
        assertValidation(() -> SponsorRules.requireDirection("left"), "direction");
    }

    @Test
    void logoKeyMustBePresent() {
        assertValidation(() -> SponsorRules.requireLogoObjectKey(null), "logoObjectKey");
        assertValidation(() -> SponsorRules.requireLogoObjectKey("  "), "logoObjectKey");
        SponsorRules.requireLogoObjectKey("sponsor/1/x.jpg");
    }

    private void assertValidation(Runnable action, String field) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BusinessException.class, exception -> {
                    assertThat(exception.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(String.valueOf(exception.data())).contains(field);
                });
    }
}
