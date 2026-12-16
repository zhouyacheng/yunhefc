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
import com.yunhefc.contracts.player.PlayerReadPort;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 注册建档例外（User + PlayerProfile + UserRole）：自助/邀请注册、管理员手动新建与小程序绑定手机号共用。
 * 手机号命中已注销账号时原地复活原账号与原球员档案并保留历史（P-233）。
 */
@Service
@RequiredArgsConstructor
public class AccountProvisioner {

    private static final Logger log = LoggerFactory.getLogger(AccountProvisioner.class);
    private static final String PHONE_UNIQUE_KEY = "uk_user_phone";

    public static final String AUDIT_ACCOUNT_REACTIVATE = "ACCOUNT_REACTIVATE";

    public static final String CHANNEL_SELF_REGISTER = "SELF_REGISTER";
    public static final String CHANNEL_TEAM_INVITE = "TEAM_INVITE";
    public static final String CHANNEL_MATCH_INVITE = "MATCH_INVITE";
    public static final String CHANNEL_MINI_BIND = "MINI_BIND";
    public static final String CHANNEL_ADMIN_CREATE = "ADMIN_CREATE";

    private final AppUserMapper userMapper;
    private final AppRoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final PlayerProfileApplicationService playerProfileService;
    private final PlayerReadPort playerReadPort;
    private final PasswordEncoder passwordEncoder;

    /**
     * @param rawPassword 为 null 时仅用于小程序绑定新手机号（无密码，写入微信 openid）
     * @param mpOpenid    小程序绑定当前微信时写入；其他渠道为 null
     * @param channel     复活时写入 ACCOUNT_REACTIVATE 审计的渠道标识
     */
    @Transactional
    public Provisioned provision(Long teamId, String phone, String rawPassword, String mpOpenid,
                                 UserStatus status, PlayerProfileDraft draft, String channel) {
        if (!PhonePolicy.matches(phone)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "手机号格式不正确");
        }
        if (rawPassword != null) {
            if (!PasswordPolicy.isValid(rawPassword)) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, PasswordPolicy.MESSAGE);
            }
        } else if (mpOpenid == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, PasswordPolicy.MESSAGE);
        }
        AppUser existing = userMapper.selectOne(new LambdaQueryWrapper<AppUser>()
                .eq(AppUser::getPhone, phone));
        if (existing != null) {
            if (existing.getStatus() != UserStatus.DISABLED) {
                throw new BusinessException(ErrorCode.PHONE_EXISTS);
            }
            AppUser locked = lockUser(existing.getId());
            if (locked.getStatus() != UserStatus.DISABLED) {
                throw new BusinessException(ErrorCode.PHONE_EXISTS);
            }
            return reactivate(teamId, locked, rawPassword, mpOpenid, status, draft, channel);
        }

        AppUser user = new AppUser();
        user.setPhone(phone);
        user.setPasswordHash(rawPassword == null ? null : passwordEncoder.encode(rawPassword));
        user.setMpOpenid(mpOpenid);
        user.setStatus(status);
        // 注册响应需要 createdAt；DB 默认值不会回填实体。
        user.setCreatedAt(ShanghaiTime.now());
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            // 唯一键异常原文含手机号或 openid，不记录也不挂入 cause
            if (mpOpenid != null && !isPhoneConflict(ex)) {
                log.warn("小程序绑定记录唯一键冲突, phone={}", MaskUtils.maskPhone(phone));
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "该微信已绑定其他账号");
            }
            log.warn("账号手机号唯一键冲突, phone={}", MaskUtils.maskPhone(phone));
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }

        PlayerSnapshot player = playerProfileService.createProfile(teamId, user.getId(), draft);
        String roleCode = grantDefaultRole(teamId, user.getId(), draft.type());
        return new Provisioned(user, player, roleCode, null);
    }

    private Provisioned reactivate(Long teamId, AppUser user, String rawPassword, String mpOpenid,
                                   UserStatus status, PlayerProfileDraft draft, String channel) {
        PlayerSnapshot previousPlayer = playerReadPort.findByUserId(user.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "球员档案不存在"));
        List<String> previousRoles = userRoleMapper.findRoleCodes(user.getId());
        String passwordHash = rawPassword == null ? null : passwordEncoder.encode(rawPassword);
        try {
            if (userMapper.reactivate(user.getId(), status.code(), passwordHash, mpOpenid) == 0) {
                throw new BusinessException(ErrorCode.PHONE_EXISTS);
            }
        } catch (DuplicateKeyException ex) {
            // 唯一键异常原文含 openid，不记录也不挂入 cause
            if (mpOpenid != null && !isPhoneConflict(ex)) {
                log.warn("小程序绑定记录唯一键冲突, phone={}", MaskUtils.maskPhone(user.getPhone()));
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "该微信已绑定其他账号");
            }
            log.warn("账号手机号唯一键冲突, phone={}", MaskUtils.maskPhone(user.getPhone()));
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }
        user.setStatus(status);
        user.setPasswordHash(passwordHash);
        user.setMpOpenid(mpOpenid);
        userRoleMapper.removeAll(user.getId());
        PlayerSnapshot player = playerProfileService.reactivateProfile(teamId, user.getId(), draft);
        String roleCode = grantDefaultRole(teamId, user.getId(), draft.type());
        Reactivation reactivation = new Reactivation(channel, UserStatus.DISABLED, previousRoles,
                PlayerType.of(previousPlayer.type()), status, roleCode, draft.type());
        return new Provisioned(user, player, roleCode, reactivation);
    }

    private String grantDefaultRole(Long teamId, Long userId, PlayerType type) {
        String roleCode = type == PlayerType.PLAYER ? RoleCodes.PLAYER : RoleCodes.GUEST;
        AppRole role = roleMapper.selectOne(new LambdaQueryWrapper<AppRole>()
                .eq(AppRole::getTeamId, teamId)
                .eq(AppRole::getCode, roleCode));
        if (role == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, roleCode + " 角色未初始化");
        }
        userRoleMapper.upsert(userId, role.getId());
        return roleCode;
    }

    private AppUser lockUser(Long userId) {
        AppUser user = userMapper.selectOne(new LambdaQueryWrapper<AppUser>()
                .eq(AppUser::getId, userId)
                .last("FOR UPDATE"));
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        return user;
    }

    private static boolean isPhoneConflict(DuplicateKeyException ex) {
        String cause = ex.getMostSpecificCause().getMessage();
        return cause != null && cause.contains(PHONE_UNIQUE_KEY);
    }

    public record Provisioned(AppUser user, PlayerSnapshot player, String roleCode,
                              Reactivation reactivation) {
        public boolean reactivated() {
            return reactivation != null;
        }
    }

    /** 复活审计快照：复活前状态/角色/类型与重授后的状态/角色/类型。 */
    public record Reactivation(String channel, UserStatus previousStatus, List<String> previousRoles,
                               PlayerType previousType, UserStatus status, String roleCode,
                               PlayerType type) {

        public Map<String, Object> beforeSnapshot() {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("status", previousStatus.code());
            values.put("type", previousType.code());
            values.put("roles", previousRoles);
            return values;
        }

        public Map<String, Object> afterSnapshot() {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("channel", channel);
            values.put("status", status.code());
            values.put("type", type.code());
            values.put("role", roleCode);
            values.put("roles", List.of(roleCode));
            values.put("clearedRoles", previousRoles);
            return values;
        }
    }
}
