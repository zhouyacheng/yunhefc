package com.yunhefc.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

    @Test
    void acceptsEightToSixtyFourCharactersWithLettersAndDigits() {
        assertThat(PasswordPolicy.isValid("Passw0rd!")).isTrue();
        assertThat(PasswordPolicy.isValid("a".repeat(63) + "1")).isTrue();
    }

    @Test
    void rejectsOutOfRangeOrMissingLetterOrDigit() {
        assertThat(PasswordPolicy.isValid(null)).isFalse();
        assertThat(PasswordPolicy.isValid("a1")).isFalse();
        assertThat(PasswordPolicy.isValid("a".repeat(64) + "1")).isFalse();
        assertThat(PasswordPolicy.isValid("passwordonly")).isFalse();
        assertThat(PasswordPolicy.isValid("1234567890")).isFalse();
    }
}
