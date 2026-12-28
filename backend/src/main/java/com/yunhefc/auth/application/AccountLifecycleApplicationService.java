package com.yunhefc.auth.application;

import com.yunhefc.auth.domain.AppRole;
import com.yunhefc.auth.domain.AppUser;
import com.yunhefc.auth.domain.RoleCodes;
import com.yunhefc.auth.domain.UserStatus;
import com.yunhefc.auth.infrastructure.AppRoleMapper;
import com.yunhefc.auth.infrastructure.AppUserMapper;
import com.yunhefc.auth.infrastructure.RolePermissionMapper;
import com.yunhefc.auth.infrastructure.TeamMapper;
import com.yunhefc.auth.infrastructure.UserRoleMapper;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.security.PasswordPolicy;
import com.yunhefc.contracts.activity.ActivitySignupLifecyclePort;
import com.yunhefc.contracts.messaging.AccountApprovedEvent;
import com.yunhefc.contracts.messaging.AccountDisabledEvent;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.RoleChangedEvent;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.registration.RegistrationLifecyclePort;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.security.SessionRevocationPort;
import com.yunhefc.infra.outbox.OutboxService;
import com.yunhefc.player.application.PlayerAdminApplicationService;
import com.yunhefc.player.application.PlayerProfileApplicationService;
import com.yunhefc.player.application.PlayerProfileDraft;
import com.yunhefc.player.dto.PlayerDtos.PlayerAdminView;
import com.yunhefc.player.dto.PlayerDtos.PlayerCreateRequest;
import com.yunhefc.player.dto.PlayerDtos.PlayerRestoreRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 账号生命周期编排：建档沿用「注册建档」例外（User + PlayerProfile + UserRole，
 * 含自助/邀请注册与管理员手动新建）；审核、转正、转外挂、注销、恢复按 P-05/P-258 例外编排账号、
 * 球员、角色与报名（转外挂与恢复不涉及报名）。其他业务域不得复制这些事务边界。
 */
@Service
@RequiredArgsConstructor
public class AccountLifecycleApplicationService {

    private static final String TARGET_PLAYER = "PLAYER";
    private static final String TARGET_USER = "USER";
    private static final String AUDIT_PLAYER_CREATE = "PLAYER_CREATE";
    private static final String AUDIT_PLAYER_DEMOTE = "PLAYER_DEMOTE";
    private static final String AUDIT_USER_RESTORE = "USER_RESTORE";

    private final AppUserMapper userMapper;
    private final AppRoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final RolePermissionMapper rolePermissionMapper;
    private final TeamMapper teamMapper;
    private final PlayerReadPort playerReadPort;
    private final PlayerAdminApplicationService playerAdminService;
    private final PlayerProfileApplicationService playerProfileService;
    private final RegistrationLifecyclePort registrationLifecyclePort;
    private final ActivitySignupLifecyclePort activitySignupLifecyclePort;
    private final AuditRecorder auditRecorder;
    private final OutboxService outboxService;
    private final AccountProvisioner accountProvisioner;
    private final SessionRevocationPort sessionRevocationPort;
    private final PasswordEncoder passwordEncoder;

    /**
     * PLR-11：管理员手动添加球员。同一事务内创建账号、球员档案与默认角色；创建即 ACTIVE、免审核。
     */
    @Transactional
    public PlayerAdminView create(PlayerCreateRequest request) {
        AuthPrincipal actor = CurrentUser.principal();
        Long teamId = actor.teamId();
        PlayerType type = playerType(request.type());
        PlayerProfileDraft draft = new PlayerProfileDraft(
                request.name(), type, parsePosition(request.position(), "第一位置"),
                request.jersey(), parsePosition(request.secondaryPosition(), "第二位置"),
                parsePosition(request.thirdPosition(), "第三位置"),
                request.region(), request.remark(), request.skill());
        AccountProvisioner.Provisioned provisioned = accountProvisioner.provision(
                new AccountProvisioner.ProvisionCommand(teamId, request.phone().strip(),
                        request.password(), null, UserStatus.ACTIVE, draft,
                        AccountProvisioner.CHANNEL_ADMIN_CREATE));
        PlayerSnapshot player = provisioned.player();

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", UserStatus.ACTIVE.code());
        after.put("type", type.code());
        after.put("role", provisioned.roleCode());
        after.put("name", player.name());
        after.put("jersey", request.jersey());
        auditRecorder.recordCurrent(AUDIT_PLAYER_CREATE, TARGET_PLAYER, player.id(), null, after);
        if (provisioned.reactivated()) {
            AccountProvisioner.Reactivation reactivation = provisioned.reactivation();
            auditRecorder.recordCurrent(AccountProvisioner.AUDIT_ACCOUNT_REACTIVATE, "USER",
                    provisioned.user().getId(),
                    reactivation.beforeSnapshot(), reactivation.afterSnapshot());
            AfterCommit.run(() -> sessionRevocationPort.revokeAll(provisioned.user().getId()));
        }
        return playerAdminService.adminView(teamId, player.id());
    }

    /**
     * 仅 PENDING 可审核；ACTIVE 幂等返回，不重复写审计与通知；DISABLED 不可恢复。
     */
    @Transactional
    public PlayerAdminView approve(Long playerId) {
        AuthPrincipal actor = CurrentUser.principal();
        PlayerSnapshot player = requirePlayer(actor.teamId(), playerId);
        // 行锁串行化并发审核，保证审计与通知只写一次
        AppUser user = UserRowLock.lock(userMapper, player.userId());
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "已注销账号不能审核");
        }
        if (user.getStatus() == UserStatus.PENDING) {
            userMapper.updateStatus(user.getId(), UserStatus.ACTIVE.code());
            auditRecorder.recordCurrent("USER_APPROVE", "USER", user.getId(),
                    Map.of("status", UserStatus.PENDING.code()),
                    Map.of("status", UserStatus.ACTIVE.code()));
            outboxService.append(actor.teamId(), "USER", user.getId(), EventTypes.ACCOUNT_APPROVED,
                    new AccountApprovedEvent(user.getId(), actor.userId()));
        }
        return playerAdminService.adminView(actor.teamId(), playerId);
    }

    /**
     * PLR-08：仅 ACTIVE 外挂可转正；已正式时幂等返回。球员类型、角色与审计同事务落地。
     */
    @Transactional
    public PlayerAdminView convert(Long playerId, Integer jersey) {
        AuthPrincipal actor = CurrentUser.principal();
        PlayerSnapshot player = requirePlayer(actor.teamId(), playerId);
        if (player.type() == PlayerType.PLAYER.code()) {
            return playerAdminService.adminView(actor.teamId(), playerId);
        }
        // 行锁串行化账号状态变更，避免与注销交错
        AppUser user = UserRowLock.lock(userMapper, player.userId());
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "仅正常状态的账号可转正");
        }
        Map<String, Object> before = snapshot(player, userRoleMapper.findRoleCodes(user.getId()));
        Optional<PlayerSnapshot> converted =
                playerProfileService.convertToFormal(actor.teamId(), playerId, jersey);
        if (converted.isEmpty()) {
            return playerAdminService.adminView(actor.teamId(), playerId);
        }
        replaceGuestWithPlayer(actor.teamId(), user.getId());
        List<String> roles = userRoleMapper.findRoleCodes(user.getId());
        Map<String, Object> after = snapshot(converted.get(), roles);
        auditRecorder.recordCurrent("PLAYER_CONVERT", "PLAYER", playerId, before, after);
        outboxService.append(actor.teamId(), TARGET_USER, user.getId(), EventTypes.ROLE_CHANGED,
                new RoleChangedEvent(user.getId(), roles, actor.userId()));
        return playerAdminService.adminView(actor.teamId(), playerId);
    }

    /**
     * PLR-13：仅 ACTIVE 正式球员可转外挂；已是外挂时幂等返回。角色、审计与通知同事务落地。
     */
    @Transactional
    public PlayerAdminView demote(Long playerId, String reason) {
        AuthPrincipal actor = CurrentUser.principal();
        PlayerSnapshot player = requirePlayer(actor.teamId(), playerId);
        if (player.type() == PlayerType.GUEST.code()) {
            return playerAdminService.adminView(actor.teamId(), playerId);
        }
        // 行锁串行化账号状态变更，避免与注销/转正交错
        AppUser user = UserRowLock.lock(userMapper, player.userId());
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "仅正常状态的账号可转为外挂");
        }
        List<String> previousRoles = userRoleMapper.findRoleCodes(user.getId());
        // 冻结业务规则（非权限校验）：外挂与正式互斥且管理员必须叠加正式，故持 ADMIN 角色时须先经 B08 移除
        if (previousRoles.contains(RoleCodes.ADMIN)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "请先在 B08 移除管理员角色");
        }
        Map<String, Object> before = snapshot(player, previousRoles);
        Optional<PlayerSnapshot> demoted = playerProfileService.demoteToGuest(actor.teamId(), playerId);
        if (demoted.isEmpty()) {
            return playerAdminService.adminView(actor.teamId(), playerId);
        }
        replacePlayerWithGuest(actor.teamId(), user.getId());
        List<String> roles = userRoleMapper.findRoleCodes(user.getId());
        Map<String, Object> after = snapshot(demoted.get(), roles);
        after.put("reason", reason.strip());
        auditRecorder.recordCurrent(AUDIT_PLAYER_DEMOTE, TARGET_PLAYER, playerId, before, after);
        outboxService.append(actor.teamId(), TARGET_USER, user.getId(), EventTypes.ROLE_CHANGED,
                new RoleChangedEvent(user.getId(), roles, actor.userId()));
        return playerAdminService.adminView(actor.teamId(), playerId);
    }

    /**
     * PLR-09：注销后不可直接登录，但可经再次入队或 PLR-12 恢复复活（P-233）；已注销幂等返回。
     * 最后管理员保护与角色变更共用球队行锁。
     */
    @Transactional
    public PlayerAdminView disable(Long playerId, String reason) {
        AuthPrincipal actor = CurrentUser.principal();
        PlayerSnapshot player = requirePlayer(actor.teamId(), playerId);
        // 串行化最后管理员校验：并发注销/降权各自看到对方的旧状态会同时通过
        if (teamMapper.lockTeamId() == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "球队未初始化");
        }
        // 行锁串行化账号状态变更，避免与审核/转正交错
        AppUser user = UserRowLock.lock(userMapper, player.userId());
        if (user.getStatus() == UserStatus.DISABLED) {
            return playerAdminService.adminView(actor.teamId(), playerId);
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "仅正常状态的账号可注销");
        }
        if (rolePermissionMapper.countActiveUsersWithRoleManageExcluding(user.getId()) == 0) {
            throw new BusinessException(ErrorCode.LAST_ADMIN_PROTECTED);
        }

        userMapper.updateStatus(user.getId(), UserStatus.DISABLED.code());
        // 注销即解除微信绑定（P-233）：旧微信不再命中该账号，复活后需重新绑定。
        userMapper.clearMpOpenid(user.getId());
        registrationLifecyclePort.cancelActiveForDisabledPlayer(
                actor.teamId(), playerId, actor.userId());
        activitySignupLifecyclePort.cancelActiveForDisabledPlayer(
                actor.teamId(), playerId, actor.userId());

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", UserStatus.DISABLED.code());
        after.put("reason", reason.strip());
        auditRecorder.recordCurrent("USER_DISABLE", "USER", user.getId(),
                Map.of("status", user.getStatus().code()), after);
        outboxService.append(actor.teamId(), "USER", user.getId(), EventTypes.ACCOUNT_DISABLED,
                new AccountDisabledEvent(user.getId(), actor.userId()));
        return playerAdminService.adminView(actor.teamId(), playerId);
    }

    /**
     * PLR-12：仅已注销账号可恢复（P-233）。复用原账号与原球员档案，按请求重置档案与角色，
     * 清空头像与 mp_openid，写 USER_RESTORE 审计，不发通知；提交后失效旧会话。
     */
    @Transactional
    public PlayerAdminView restore(Long playerId, PlayerRestoreRequest request) {
        AuthPrincipal actor = CurrentUser.principal();
        Long teamId = actor.teamId();
        PlayerSnapshot initialPlayer = requirePlayer(teamId, playerId);
        // 与注销/角色编排同序：先锁球队行，再锁 app_user 行
        if (teamMapper.lockTeamId() == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "球队未初始化");
        }
        AppUser user = UserRowLock.lock(userMapper, initialPlayer.userId());
        if (user.getStatus() != UserStatus.DISABLED) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "仅已注销账号可恢复");
        }
        // 锁内重读档案，默认类型与审计前值与当前档案一致
        PlayerSnapshot player = requirePlayer(teamId, playerId);
        PlayerType previousType = PlayerType.of(player.type());
        PlayerType targetType = request.type() == null ? previousType : playerType(request.type());
        String passwordHash = restorePasswordHash(user, request.password());
        PlayerProfileDraft draft = new PlayerProfileDraft(
                request.name(), targetType, parsePosition(request.position(), "第一位置"),
                request.jersey(), parsePosition(request.secondaryPosition(), "第二位置"),
                parsePosition(request.thirdPosition(), "第三位置"),
                request.region(), request.remark(), request.skill());
        List<String> previousRoles = userRoleMapper.findRoleCodes(user.getId());

        userMapper.reactivate(user.getId(), UserStatus.ACTIVE.code(), passwordHash, null);
        userRoleMapper.removeAll(user.getId());
        playerProfileService.reactivateProfile(teamId, user.getId(), draft);
        String roleCode = grantDefaultRole(teamId, user.getId(), targetType);

        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", UserStatus.DISABLED.code());
        before.put("type", previousType.code());
        before.put("roles", previousRoles);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", UserStatus.ACTIVE.code());
        after.put("type", targetType.code());
        after.put("role", roleCode);
        after.put("roles", List.of(roleCode));
        after.put("clearedRoles", previousRoles);
        after.put("reason", request.reason().strip());
        auditRecorder.recordCurrent(AUDIT_USER_RESTORE, "USER", user.getId(), before, after);
        AfterCommit.run(() -> sessionRevocationPort.revokeAll(user.getId()));
        return playerAdminService.adminView(teamId, playerId);
    }

    private String restorePasswordHash(AppUser user, String password) {
        if (password == null || password.isEmpty()) {
            return user.getPasswordHash();
        }
        if (!PasswordPolicy.isValid(password)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, PasswordPolicy.MESSAGE);
        }
        return passwordEncoder.encode(password);
    }

    private PlayerSnapshot requirePlayer(Long teamId, Long playerId) {
        return playerReadPort.findById(playerId)
                .filter(snapshot -> Objects.equals(snapshot.teamId(), teamId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "球员档案不存在"));
    }

    private void replaceGuestWithPlayer(Long teamId, Long userId) {
        replaceDefaultRole(teamId, userId, RoleCodes.GUEST, RoleCodes.PLAYER);
    }

    private void replacePlayerWithGuest(Long teamId, Long userId) {
        replaceDefaultRole(teamId, userId, RoleCodes.PLAYER, RoleCodes.GUEST);
    }

    /** 只替换类型对应的默认角色，保留自定义角色。 */
    private void replaceDefaultRole(Long teamId, Long userId, String fromCode, String toCode) {
        AppRole fromRole = role(teamId, fromCode);
        if (fromRole != null) {
            userRoleMapper.remove(userId, fromRole.getId());
        }
        AppRole toRole = role(teamId, toCode);
        if (toRole == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, toCode + " 角色未初始化");
        }
        userRoleMapper.upsert(userId, toRole.getId());
    }

    private AppRole role(Long teamId, String code) {
        return roleMapper.findByTeamAndCode(teamId, code);
    }

    private String grantDefaultRole(Long teamId, Long userId, PlayerType type) {
        String roleCode = type == PlayerType.PLAYER ? RoleCodes.PLAYER : RoleCodes.GUEST;
        AppRole role = role(teamId, roleCode);
        if (role == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, roleCode + " 角色未初始化");
        }
        userRoleMapper.upsert(userId, role.getId());
        return roleCode;
    }

    private PlayerType playerType(Integer code) {
        if (code == null || (code != PlayerType.GUEST.code() && code != PlayerType.PLAYER.code())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "球员类型必须为 0 或 1");
        }
        return PlayerType.of(code);
    }

    private Position parsePosition(Integer code, String field) {
        if (code == null) {
            return null;
        }
        try {
            return Position.of(code);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, field + "必须为 0–3");
        }
    }

    private Map<String, Object> snapshot(PlayerSnapshot player, List<String> roles) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("type", player.type());
        values.put("jersey", player.jersey());
        values.put("roles", roles);
        return values;
    }
}
