package com.yunhefc.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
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
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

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
    private PlayerReadPort playerReadPort;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AccountProvisioner accountProvisioner;

    @Test
    void mapsDuplicatePhoneToConflict() {
        PlayerProfileDraft draft = guestDraft();
        when(passwordEncoder.encode("Passw0rd!")).thenReturn("hash");
        when(userMapper.selectOne(any())).thenReturn(null);
        when(userMapper.insert(any(AppUser.class)))
                .thenThrow(new DuplicateKeyException(
                        "Duplicate entry '13900000001' for key 'app_user.uk_user_phone'"));

        assertThatThrownBy(() -> accountProvisioner.provision(command(
                "13900000001", "Passw0rd!", null, UserStatus.PENDING, draft,
                AccountProvisioner.CHANNEL_SELF_REGISTER)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PHONE_EXISTS);
    }

    @Test
    void existingPendingOrActivePhoneStillConflicts() {
        for (UserStatus status : List.of(UserStatus.PENDING, UserStatus.ACTIVE)) {
            AppUser existing = user(7L, "13900000001", status);
            when(userMapper.selectOne(any())).thenReturn(existing);

            assertThatThrownBy(() -> accountProvisioner.provision(command(
                    "13900000001", "Passw0rd!", null, UserStatus.PENDING, guestDraft(),
                    AccountProvisioner.CHANNEL_SELF_REGISTER)))
                    .isInstanceOf(BusinessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PHONE_EXISTS);

            verify(userMapper, never()).reactivate(any(), anyInt(), any(), any());
            verify(userRoleMapper, never()).removeAll(any());
        }
    }

    @Test
    void miniBindCreatesPendingGuestWithoutPasswordAndBindsOpenid() {
        PlayerProfileDraft draft = guestDraft();
        AppRole guestRole = new AppRole();
        guestRole.setId(9L);
        when(userMapper.selectOne(any())).thenReturn(null);
        when(roleMapper.findByTeamAndCode(1L, RoleCodes.GUEST)).thenReturn(guestRole);

        AccountProvisioner.Provisioned provisioned = accountProvisioner.provision(command(
                "13900000001", null, "openid-1", UserStatus.PENDING, draft,
                AccountProvisioner.CHANNEL_MINI_BIND));

        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userMapper).insert(captor.capture());
        AppUser inserted = captor.getValue();
        assertThat(inserted.getPhone()).isEqualTo("13900000001");
        assertThat(inserted.getPasswordHash()).isNull();
        assertThat(inserted.getMpOpenid()).isEqualTo("openid-1");
        assertThat(inserted.getStatus()).isEqualTo(UserStatus.PENDING);
        verify(userRoleMapper).upsert(any(), eq(9L));
        assertThat(provisioned.roleCode()).isEqualTo(RoleCodes.GUEST);
        assertThat(provisioned.reactivated()).isFalse();
    }

    @Test
    void miniBindMapsNonPhoneDuplicateKeyToWechatConflict() {
        when(userMapper.selectOne(any())).thenReturn(null);
        when(userMapper.insert(any(AppUser.class)))
                .thenThrow(new DuplicateKeyException(
                        "Duplicate entry 'openid-1' for key 'app_user.uk_user_mp_openid'"));

        assertThatThrownBy(() -> accountProvisioner.provision(command(
                "13900000001", null, "openid-1", UserStatus.PENDING, guestDraft(),
                AccountProvisioner.CHANNEL_MINI_BIND)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.BUSINESS_RULE_VIOLATION)
                .hasMessage("该微信已绑定其他账号");
    }

    @Test
    void reactivatesDisabledAccountWithResetProfileRolesAndPassword() {
        AppUser disabled = user(5L, "13900000001", UserStatus.DISABLED);
        AppRole guestRole = new AppRole();
        guestRole.setId(9L);
        PlayerSnapshot previousPlayer = PlayerSnapshot.withoutPositionsAndRemark(
                11L, 1L, 5L, "旧球员", 808, PlayerType.GUEST.code(), 1, new BigDecimal("4.50"), "old-avatar");
        PlayerSnapshot resetPlayer = PlayerSnapshot.withoutPositionsAndRemark(
                11L, 1L, 5L, "新球员", null, PlayerType.GUEST.code(), 2, new BigDecimal("3.00"), null);
        when(userMapper.selectOne(any())).thenReturn(disabled);
        when(userMapper.lockById(5L)).thenReturn(disabled);
        when(playerReadPort.findByUserId(5L)).thenReturn(Optional.of(previousPlayer));
        when(userRoleMapper.findRoleCodes(5L)).thenReturn(List.of("ADMIN", "PLAYER"));
        when(passwordEncoder.encode("Passw0rd!")).thenReturn("new-hash");
        when(userMapper.reactivate(5L, UserStatus.PENDING.code(), "new-hash", null)).thenReturn(1);
        when(roleMapper.findByTeamAndCode(1L, RoleCodes.GUEST)).thenReturn(guestRole);
        when(playerProfileService.reactivateProfile(eq(1L), eq(5L), any(PlayerProfileDraft.class)))
                .thenReturn(resetPlayer);

        AccountProvisioner.Provisioned provisioned = accountProvisioner.provision(command(
                "13900000001", "Passw0rd!", null, UserStatus.PENDING, guestDraft(),
                AccountProvisioner.CHANNEL_SELF_REGISTER));

        assertThat(provisioned.reactivated()).isTrue();
        assertThat(provisioned.roleCode()).isEqualTo(RoleCodes.GUEST);
        assertThat(provisioned.player().id()).isEqualTo(11L);
        assertThat(provisioned.user().getStatus()).isEqualTo(UserStatus.PENDING);
        assertThat(provisioned.user().getPasswordHash()).isEqualTo("new-hash");
        assertThat(provisioned.user().getMpOpenid()).isNull();
        verify(userRoleMapper).removeAll(5L);
        verify(userRoleMapper).upsert(5L, 9L);
        verify(playerProfileService).reactivateProfile(eq(1L), eq(5L), any(PlayerProfileDraft.class));

        AccountProvisioner.Reactivation reactivation = provisioned.reactivation();
        assertThat(reactivation.channel()).isEqualTo(AccountProvisioner.CHANNEL_SELF_REGISTER);
        assertThat(reactivation.previousStatus()).isEqualTo(UserStatus.DISABLED);
        assertThat(reactivation.previousRoles()).containsExactly("ADMIN", "PLAYER");
        assertThat(reactivation.previousType()).isEqualTo(PlayerType.GUEST);
        assertThat(reactivation.status()).isEqualTo(UserStatus.PENDING);
        assertThat(reactivation.roleCode()).isEqualTo(RoleCodes.GUEST);
        assertThat(reactivation.type()).isEqualTo(PlayerType.GUEST);
        assertThat(reactivation.beforeSnapshot())
                .containsEntry("status", 2)
                .containsEntry("type", 0)
                .containsEntry("roles", List.of("ADMIN", "PLAYER"));
        assertThat(reactivation.afterSnapshot())
                .containsEntry("channel", AccountProvisioner.CHANNEL_SELF_REGISTER)
                .containsEntry("status", 0)
                .containsEntry("type", 0)
                .containsEntry("role", RoleCodes.GUEST)
                .containsEntry("roles", List.of(RoleCodes.GUEST))
                .containsEntry("clearedRoles", List.of("ADMIN", "PLAYER"));
    }

    @Test
    void miniBindReactivationClearsPasswordAndBindsCurrentOpenid() {
        AppUser disabled = user(5L, "13900000001", UserStatus.DISABLED);
        AppRole guestRole = new AppRole();
        guestRole.setId(9L);
        PlayerSnapshot previousPlayer = PlayerSnapshot.withoutPositionsAndRemark(
                11L, 1L, 5L, "旧球员", null, PlayerType.GUEST.code(), 1, new BigDecimal("4.50"), "old-avatar");
        PlayerSnapshot resetPlayer = PlayerSnapshot.withoutPositionsAndRemark(
                11L, 1L, 5L, "新球员", null, PlayerType.GUEST.code(), 2, new BigDecimal("3.00"), null);
        when(userMapper.selectOne(any())).thenReturn(disabled);
        when(userMapper.lockById(5L)).thenReturn(disabled);
        when(playerReadPort.findByUserId(5L)).thenReturn(Optional.of(previousPlayer));
        when(userRoleMapper.findRoleCodes(5L)).thenReturn(List.of("ADMIN"));
        when(userMapper.reactivate(5L, UserStatus.PENDING.code(), null, "openid-new")).thenReturn(1);
        when(roleMapper.findByTeamAndCode(1L, RoleCodes.GUEST)).thenReturn(guestRole);
        when(playerProfileService.reactivateProfile(eq(1L), eq(5L), any(PlayerProfileDraft.class)))
                .thenReturn(resetPlayer);

        AccountProvisioner.Provisioned provisioned = accountProvisioner.provision(command(
                "13900000001", null, "openid-new", UserStatus.PENDING, guestDraft(),
                AccountProvisioner.CHANNEL_MINI_BIND));

        assertThat(provisioned.reactivated()).isTrue();
        assertThat(provisioned.user().getPasswordHash()).isNull();
        assertThat(provisioned.user().getMpOpenid()).isEqualTo("openid-new");
        assertThat(provisioned.reactivation().channel()).isEqualTo(AccountProvisioner.CHANNEL_MINI_BIND);
        verify(passwordEncoder, never()).encode(any());
        verify(userRoleMapper).removeAll(5L);
        verify(userRoleMapper).upsert(5L, 9L);
    }

    @Test
    void reactivationMapsDuplicateOpenidToWechatConflict() {
        AppUser disabled = user(5L, "13900000001", UserStatus.DISABLED);
        PlayerSnapshot previousPlayer = PlayerSnapshot.withoutPositionsAndRemark(
                11L, 1L, 5L, "旧球员", null, PlayerType.GUEST.code(), 1, new BigDecimal("3.00"), null);
        when(userMapper.selectOne(any())).thenReturn(disabled);
        when(userMapper.lockById(5L)).thenReturn(disabled);
        when(playerReadPort.findByUserId(5L)).thenReturn(Optional.of(previousPlayer));
        when(userRoleMapper.findRoleCodes(5L)).thenReturn(List.of("GUEST"));
        when(userMapper.reactivate(5L, UserStatus.PENDING.code(), null, "openid-x"))
                .thenThrow(new DuplicateKeyException(
                        "Duplicate entry 'openid-x' for key 'app_user.uk_user_mp_openid'"));

        assertThatThrownBy(() -> accountProvisioner.provision(command(
                "13900000001", null, "openid-x", UserStatus.PENDING, guestDraft(),
                AccountProvisioner.CHANNEL_MINI_BIND)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.BUSINESS_RULE_VIOLATION)
                .hasMessage("该微信已绑定其他账号");

        verify(userRoleMapper, never()).removeAll(any());
        verify(playerProfileService, never()).reactivateProfile(any(), any(), any());
    }

    private static AppUser user(Long id, String phone, UserStatus status) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setPhone(phone);
        user.setStatus(status);
        return user;
    }

    private static AccountProvisioner.ProvisionCommand command(
            String phone, String rawPassword, String mpOpenid, UserStatus status,
            PlayerProfileDraft draft, String channel) {
        return new AccountProvisioner.ProvisionCommand(
                1L, phone, rawPassword, mpOpenid, status, draft, channel);
    }

    private static PlayerProfileDraft guestDraft() {
        return new PlayerProfileDraft(
                "小程序球员", PlayerType.GUEST, Position.of(2), null, null, null, null, null, null);
    }
}
