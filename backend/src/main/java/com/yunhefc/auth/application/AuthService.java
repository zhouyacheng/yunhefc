package com.yunhefc.auth.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.auth.domain.AppUser;
import com.yunhefc.auth.domain.InviteLink;
import com.yunhefc.auth.domain.InviteType;
import com.yunhefc.auth.domain.UserStatus;
import com.yunhefc.auth.dto.AuthDtos.AuthResult;
import com.yunhefc.auth.dto.AuthDtos.LoginRequest;
import com.yunhefc.auth.dto.AuthDtos.MeView;
import com.yunhefc.auth.dto.AuthDtos.PlayerView;
import com.yunhefc.auth.dto.AuthDtos.RegisterRequest;
import com.yunhefc.auth.dto.AuthDtos.RegisterResult;
import com.yunhefc.auth.dto.AuthDtos.ResetPasswordRequest;
import com.yunhefc.auth.dto.AuthDtos.UserSummary;
import com.yunhefc.auth.dto.AuthDtos.UserView;
import com.yunhefc.auth.infrastructure.AppUserMapper;
import com.yunhefc.auth.infrastructure.PrincipalMapper;
import com.yunhefc.auth.infrastructure.PrincipalRow;
import com.yunhefc.auth.infrastructure.UserRoleMapper;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.security.BackendPermissions;
import com.yunhefc.common.security.PasswordPolicy;
import com.yunhefc.common.security.PhonePolicy;
import com.yunhefc.common.security.FixedGroupPermissions;
import com.yunhefc.common.security.MessagePermissions;
import com.yunhefc.common.security.SponsorPermissions;
import com.yunhefc.common.security.StatsPermissions;
import com.yunhefc.common.security.VotePermissions;
import com.yunhefc.common.util.LikePattern;
import com.yunhefc.common.util.MaskUtils;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.notification.NotificationReadPort;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.security.SessionRevocationPort;
import com.yunhefc.contracts.security.UserAccessPort;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.infra.storage.ImageUrlSigner;
import com.yunhefc.player.application.PlayerProfileDraft;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AuthService implements UserAccessPort {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    // 未知账号也执行一次 BCrypt 比较，避免通过响应时延枚举已注册手机号
    private static final String DUMMY_PASSWORD_HASH =
            "$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG";

    private final AppUserMapper userMapper;
    private final PrincipalMapper principalMapper;
    private final UserRoleMapper userRoleMapper;
    private final TeamReadPort teamReadPort;
    private final PlayerReadPort playerReadPort;
    private final AccountProvisioner accountProvisioner;
    private final NotificationReadPort notificationReadPort;
    private final SmsCodeService smsCodeService;
    private final LoginAttemptService loginAttemptService;
    private final InviteService inviteService;
    private final PasswordEncoder passwordEncoder;
    private final AuditRecorder auditRecorder;
    private final UserViewAssembler userViewAssembler;
    private final ImageUrlSigner imageUrlSigner;
    private final SessionRevocationPort sessionRevocationPort;

    public int sendSms(String phone, String purpose) {
        validatePhone(phone);
        return smsCodeService.send(phone, purpose);
    }

    @Transactional
    public RegisterResult register(RegisterRequest request) {
        validatePhone(request.phone());
        validatePassword(request.password());
        if (request.position() == null || request.position() < 0 || request.position() > 3) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "位置必须为 0–3");
        }
        InviteLink invite = request.inviteToken() == null || request.inviteToken().isBlank()
                ? null
                : inviteService.findUsableForRegistration(request.inviteToken());
        boolean teamInvite = invite != null && invite.getType() == InviteType.TEAM;

        smsCodeService.verify(request.phone(), "REGISTER", request.code());

        Long teamId = teamReadPort.currentTeamId();
        PlayerType type = teamInvite ? PlayerType.PLAYER : PlayerType.GUEST;
        String channel = invite == null
                ? AccountProvisioner.CHANNEL_SELF_REGISTER
                : invite.getType() == InviteType.TEAM
                        ? AccountProvisioner.CHANNEL_TEAM_INVITE
                        : AccountProvisioner.CHANNEL_MATCH_INVITE;
        AccountProvisioner.Provisioned provisioned = accountProvisioner.provision(
                new AccountProvisioner.ProvisionCommand(teamId, request.phone(), request.password(),
                        null, teamInvite ? UserStatus.ACTIVE : UserStatus.PENDING,
                        new PlayerProfileDraft(request.name(), type, Position.of(request.position()),
                                null, null, null, null, null, null),
                        channel));
        AppUser user = provisioned.user();
        PlayerSnapshot player = provisioned.player();
        userMapper.updateLastLoginAt(user.getId(), ShanghaiTime.now());
        user.setLastLoginAt(ShanghaiTime.now());
        if (invite != null) {
            inviteService.consume(invite, user.getId());
        }
        auditRecorder.record(teamId, user.getId(), request.name(), "ACCOUNT_REGISTER", "USER",
                user.getId(), null, java.util.Map.of(
                        "status", user.getStatus().code(), "role", provisioned.roleCode()));
        if (provisioned.reactivated()) {
            AccountProvisioner.Reactivation reactivation = provisioned.reactivation();
            auditRecorder.record(teamId, user.getId(), request.name(),
                    AccountProvisioner.AUDIT_ACCOUNT_REACTIVATE, "USER",
                    user.getId(), reactivation.beforeSnapshot(), reactivation.afterSnapshot());
            // 提交后再失效注销前旧会话：回滚不误伤；afterCommit 在控制器建立新会话前执行
            AfterCommit.run(() -> sessionRevocationPort.revokeAll(user.getId()));
        }
        loginAttemptService.clear(request.phone());
        return new RegisterResult(userView(user), playerView(player));
    }

    public AuthResult login(LoginRequest request, boolean backend) {
        validatePhone(request.phone());
        loginAttemptService.check(request.phone());
        AppUser user = userMapper.selectOne(new LambdaQueryWrapper<AppUser>().eq(AppUser::getPhone, request.phone()));
        if (user == null || user.getPasswordHash() == null) {
            passwordEncoder.matches(request.password(), DUMMY_PASSWORD_HASH);
            loginAttemptService.recordFailure(request.phone());
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            loginAttemptService.recordFailure(request.phone());
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        loginAttemptService.clear(request.phone());

        Set<String> permissions = permissions(user.getId());
        if (backend) {
            requireBackendEligible(user, permissions);
        }
        userMapper.updateLastLoginAt(user.getId(), ShanghaiTime.now());
        return new AuthResult(userView(user), player(user.getId()), permissions);
    }

    /** 供 C→B 票据交接复用：账号可进入后台且具备任一后台权限。 */
    public AuthResult requireBackendEligible(Long userId) {
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        Set<String> permissions = permissions(userId);
        requireBackendEligible(user, permissions);
        return new AuthResult(userView(user), player(userId), permissions);
    }

    private void requireBackendEligible(AppUser user, Set<String> permissions) {
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        if (user.getStatus() == UserStatus.PENDING) {
            throw new BusinessException(ErrorCode.ACCOUNT_PENDING);
        }
        Set<String> roles = new LinkedHashSet<>(userRoleMapper.findRoleCodes(user.getId()));
        if (!BackendPermissions.hasBackendPermission(roles, permissions)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "账号没有后台权限");
        }
    }

    public MeView me(Long userId) {
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        return new MeView(
                userView(user),
                player(userId),
                new LinkedHashSet<>(userRoleMapper.findRoleCodes(userId)),
                permissions(userId),
                notificationReadPort.countUnread(userId));
    }

    public AuthResult meResult(Long userId) {
        MeView me = me(userId);
        return new AuthResult(me.user(), me.player(), me.permissions());
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        validatePhone(request.phone());
        validatePassword(request.newPassword());
        smsCodeService.verify(request.phone(), "RESET", request.code());
        AppUser user = userMapper.selectOne(new LambdaQueryWrapper<AppUser>().eq(AppUser::getPhone, request.phone()));
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        String passwordHash = passwordEncoder.encode(request.newPassword());
        userMapper.updatePasswordHash(user.getId(), passwordHash);
        loginAttemptService.clear(request.phone());
        PlayerSnapshot player = playerByUserId(user.getId());
        auditRecorder.record(player == null ? null : player.teamId(), user.getId(),
                player == null ? UserViewAssembler.maskPhone(user.getPhone()) : player.name(),
                "PASSWORD_RESET", "USER", user.getId(), null, null);
    }

    public PageResponse<UserSummary> listUsers(Integer status, String keyword, long page, long pageSize) {
        Integer statusCode = validStatus(status);
        String search = normalizeKeyword(keyword);
        Set<Long> nameUserIds = search == null ? Set.of()
                : new LinkedHashSet<>(playerReadPort.findUserIdsByNameContaining(
                        teamReadPort.currentTeamId(), search));
        LambdaQueryWrapper<AppUser> wrapper = new LambdaQueryWrapper<AppUser>()
                .eq(statusCode != null, AppUser::getStatus, statusCode)
                .and(search != null, query -> {
                    query.like(AppUser::getPhone, LikePattern.escape(search));
                    if (!nameUserIds.isEmpty()) {
                        query.or().in(AppUser::getId, nameUserIds);
                    }
                })
                .orderByAsc(AppUser::getId);
        Page<AppUser> result = userMapper.selectPage(new Page<>(page, pageSize), wrapper);
        Map<Long, UserSummary> summaries = userViewAssembler.toSummaries(result.getRecords());
        List<UserSummary> items = result.getRecords().stream()
                .map(user -> summaries.get(user.getId()))
                .toList();
        return PageResponse.of(items, result.getTotal(), page, pageSize);
    }

    @Transactional
    public UserView changePhone(Long userId, String phone) {
        validatePhone(phone);
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        Long count = userMapper.selectCount(new LambdaQueryWrapper<AppUser>()
                .eq(AppUser::getPhone, phone)
                .ne(AppUser::getId, userId));
        if (count > 0) {
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }
        String before = user.getPhone();
        user.setPhone(phone);
        try {
            userMapper.updatePhone(userId, phone);
        } catch (DuplicateKeyException ex) {
            log.warn("换绑手机号唯一键冲突, phone={}", MaskUtils.maskPhone(phone));
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }
        loginAttemptService.clear(phone);
        // 快照存原文，脱敏在读取层统一完成（05 §3.11）。
        auditRecorder.recordCurrent("PHONE_CHANGE", "USER", userId,
                java.util.Map.of("phone", before),
                java.util.Map.of("phone", phone));
        return userView(user);
    }

    @Transactional
    public void unbindWechat(Long userId) {
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        String before = user.getMpOpenid();
        userMapper.clearMpOpenid(userId);
        auditRecorder.recordCurrent("WECHAT_UNBIND", "USER", userId,
                java.util.Map.of("openid", before == null ? "" : "***"), null);
    }

    @Override
    public Optional<AuthPrincipal> load(Long userId) {
        PrincipalRow row = principalMapper.find(userId);
        if (row == null) {
            return Optional.empty();
        }
        PlayerSnapshot player = playerReadPort.findByUserId(userId).orElse(null);
        return Optional.of(new AuthPrincipal(
                row.getId(),
                row.getPhone(),
                row.getStatus(),
                player == null ? teamReadPort.currentTeamId() : player.teamId(),
                player == null ? UserViewAssembler.maskPhone(row.getPhone()) : player.name(),
                splitCodes(row.getRoles()),
                splitCodes(row.getPermissions())));
    }

    private static Set<String> splitCodes(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        return new LinkedHashSet<>(List.of(value.split(",")));
    }

    public List<String> sections(Set<String> roles, Set<String> permissions) {
        if (BackendPermissions.isGuest(roles)) {
            return List.of();
        }
        List<String> sections = new ArrayList<>();
        addSection(sections, permissions, "matches", "match:view:any");
        addSection(sections, permissions, "registrations", "attendance:view:any");
        addSection(sections, permissions, "events", "event:edit:any");
        addSection(sections, permissions, "lineup", "lineup:view:any");
        addSection(sections, permissions, "grouping", "grouping:view:any");
        addSection(sections, permissions, "players", "player:view:any");
        addSection(sections, permissions, "roles", "role:view:any");
        addSection(sections, permissions, "settings", "settings:view:any");
        addSection(sections, permissions, "jobs", "job:manage:any");
        addSection(sections, permissions, "audit", "audit:view:any");
        addSection(sections, permissions, "invites", "invite:manage:any");
        addSection(sections, permissions, "activities", "activity:manage:any");
        addSection(sections, permissions, "ledger", "ledger:view:any");
        addSection(sections, permissions, "votes", VotePermissions.MANAGE_ANY);
        addSection(sections, permissions, "sponsors", SponsorPermissions.MANAGE_ANY);
        addSection(sections, permissions, "fixedgroups", FixedGroupPermissions.MANAGE_ANY);
        addSection(sections, permissions, "messages", MessagePermissions.MANAGE_ANY);
        addSection(sections, permissions, "statsimports", StatsPermissions.MANAGE_ANY);
        return sections;
    }

    private void addSection(List<String> sections, Set<String> permissions, String section, String permission) {
        if (permissions.contains(permission)) {
            sections.add(section);
        }
    }

    private Set<String> permissions(Long userId) {
        return new LinkedHashSet<>(userRoleMapper.findPermissionCodes(userId));
    }

    private PlayerView player(Long userId) {
        PlayerSnapshot player = playerByUserId(userId);
        return player == null ? null : playerView(player);
    }

    private PlayerSnapshot playerByUserId(Long userId) {
        return playerReadPort.findByUserId(userId).orElse(null);
    }

    private UserView userView(AppUser user) {
        return userViewAssembler.toView(user);
    }

    private PlayerView playerView(PlayerSnapshot player) {
        return new PlayerView(
                player.id(),
                player.name(),
                player.jersey(),
                player.type(),
                PlayerType.of(player.type()).label(),
                player.position(),
                Position.of(player.position()).label(),
                player.skill(),
                player.remark(),
                imageUrlSigner.signAvatar(player.avatarUrl()));
    }

    private Integer validStatus(Integer status) {
        if (status == null) {
            return null;
        }
        try {
            return UserStatus.of(status).code();
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "账号状态不合法");
        }
    }

    private String normalizeKeyword(String keyword) {
        if (keyword == null) {
            return null;
        }
        String value = keyword.strip();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > 64) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "关键字长度不能超过 64");
        }
        return value;
    }

    private void validatePhone(String phone) {
        if (!PhonePolicy.matches(phone)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "手机号格式不正确");
        }
    }

    private void validatePassword(String password) {
        if (!PasswordPolicy.isValid(password)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, PasswordPolicy.MESSAGE);
        }
    }
}
