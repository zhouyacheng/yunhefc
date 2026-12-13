package com.yunhefc.auth.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunhefc.auth.domain.AppRole;
import com.yunhefc.auth.domain.AppUser;
import com.yunhefc.auth.domain.RoleCodes;
import com.yunhefc.auth.domain.UserStatus;
import com.yunhefc.auth.infrastructure.AppRoleMapper;
import com.yunhefc.auth.infrastructure.AppUserMapper;
import com.yunhefc.auth.infrastructure.UserRoleMapper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.PasswordPolicy;
import com.yunhefc.common.security.PhonePolicy;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.common.util.MaskUtils;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.player.application.PlayerProfileApplicationService;
import com.yunhefc.player.application.PlayerProfileDraft;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 注册建档例外（User + PlayerProfile + UserRole）：自助/邀请注册与管理员手动新建共用。
 */
@Service
@RequiredArgsConstructor
public class AccountProvisioner {

    private static final Logger log = LoggerFactory.getLogger(AccountProvisioner.class);

    private final AppUserMapper userMapper;
    private final AppRoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final PlayerProfileApplicationService playerProfileService;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public Provisioned provision(Long teamId, String phone, String rawPassword, UserStatus status,
                                 PlayerProfileDraft draft) {
        if (!PhonePolicy.matches(phone)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "手机号格式不正确");
        }
        if (!PasswordPolicy.isValid(rawPassword)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, PasswordPolicy.MESSAGE);
        }
        if (userMapper.selectCount(new LambdaQueryWrapper<AppUser>().eq(AppUser::getPhone, phone)) > 0) {
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }

        AppUser user = new AppUser();
        user.setPhone(phone);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setStatus(status);
        // 注册响应需要 createdAt；DB 默认值不会回填实体。
        user.setCreatedAt(ShanghaiTime.now());
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            log.warn("账号手机号唯一键冲突, phone={}", MaskUtils.maskPhone(phone));
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }

        PlayerSnapshot player = playerProfileService.createProfile(teamId, user.getId(), draft);
        String roleCode = draft.type() == PlayerType.PLAYER ? RoleCodes.PLAYER : RoleCodes.GUEST;
        AppRole role = roleMapper.selectOne(new LambdaQueryWrapper<AppRole>()
                .eq(AppRole::getTeamId, teamId)
                .eq(AppRole::getCode, roleCode));
        if (role == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, roleCode + " 角色未初始化");
        }
        userRoleMapper.upsert(user.getId(), role.getId());
        return new Provisioned(user, player, roleCode);
    }

    public record Provisioned(AppUser user, PlayerSnapshot player, String roleCode) {
    }
}
