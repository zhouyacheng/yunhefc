package com.yunhefc.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yunhefc.auth.domain.AppRole;
import com.yunhefc.auth.domain.AppUser;
import com.yunhefc.auth.domain.RoleCodes;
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
import org.mockito.ArgumentCaptor;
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
        PlayerProfileDraft draft = guestDraft();
        when(passwordEncoder.encode("Passw0rd!")).thenReturn("hash");
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(userMapper.insert(any(AppUser.class)))
                .thenThrow(new DuplicateKeyException(
                        "Duplicate entry '13900000001' for key 'app_user.uk_user_phone'"));

        assertThatThrownBy(() -> accountProvisioner.provision(
                1L, "13900000001", "Passw0rd!", null, UserStatus.PENDING, draft))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PHONE_EXISTS);
    }

    @Test
    void miniBindCreatesPendingGuestWithoutPasswordAndBindsOpenid() {
        PlayerProfileDraft draft = guestDraft();
        AppRole guestRole = new AppRole();
        guestRole.setId(9L);
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(roleMapper.selectOne(any())).thenReturn(guestRole);

        AccountProvisioner.Provisioned provisioned = accountProvisioner.provision(
                1L, "13900000001", null, "openid-1", UserStatus.PENDING, draft);

        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userMapper).insert(captor.capture());
        AppUser inserted = captor.getValue();
        assertThat(inserted.getPhone()).isEqualTo("13900000001");
        assertThat(inserted.getPasswordHash()).isNull();
        assertThat(inserted.getMpOpenid()).isEqualTo("openid-1");
        assertThat(inserted.getStatus()).isEqualTo(UserStatus.PENDING);
        verify(userRoleMapper).upsert(any(), eq(9L));
        assertThat(provisioned.roleCode()).isEqualTo(RoleCodes.GUEST);
    }

    @Test
    void miniBindMapsNonPhoneDuplicateKeyToWechatConflict() {
        PlayerProfileDraft draft = guestDraft();
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(userMapper.insert(any(AppUser.class)))
                .thenThrow(new DuplicateKeyException(
                        "Duplicate entry 'openid-1' for key 'app_user.uk_user_mp_openid'"));

        assertThatThrownBy(() -> accountProvisioner.provision(
                1L, "13900000001", null, "openid-1", UserStatus.PENDING, draft))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.BUSINESS_RULE_VIOLATION)
                .hasMessage("该微信已绑定其他账号");
    }

    private static PlayerProfileDraft guestDraft() {
        return new PlayerProfileDraft(
                "小程序球员", PlayerType.GUEST, Position.of(2), null, null, null, null, null, null);
    }
}
