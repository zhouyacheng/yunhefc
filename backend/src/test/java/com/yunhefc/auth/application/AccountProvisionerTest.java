package com.yunhefc.auth.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yunhefc.auth.domain.AppUser;
import com.yunhefc.auth.domain.UserStatus;
import com.yunhefc.auth.infrastructure.AppRoleMapper;
import com.yunhefc.auth.infrastructure.AppUserMapper;
import com.yunhefc.auth.infrastructure.UserRoleMapper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.player.application.PlayerProfileApplicationService;
import com.yunhefc.player.application.PlayerProfileDraft;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AccountProvisionerTest {

    @Mock
    private AppUserMapper userMapper;
    @Mock
    private AppRoleMapper roleMapper;
    @Mock
    private UserRoleMapper userRoleMapper;
    @Mock
    private PlayerProfileApplicationService playerProfileService;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AccountProvisioner accountProvisioner;

    @Test
    void mapsDuplicatePhoneToConflict() {
        PlayerProfileDraft draft = new PlayerProfileDraft(
                "球员", PlayerType.GUEST, Position.of(0), null, null, null, null, null, null);
        when(passwordEncoder.encode("Passw0rd!")).thenReturn("hash");
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(userMapper.insert(any(AppUser.class)))
                .thenThrow(new DuplicateKeyException(
                        "Duplicate entry '13900000001' for key 'app_user.uk_user_phone'"));

        assertThatThrownBy(() -> accountProvisioner.provision(
                1L, "13900000001", "Passw0rd!", UserStatus.PENDING, draft))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PHONE_EXISTS);
    }
}
