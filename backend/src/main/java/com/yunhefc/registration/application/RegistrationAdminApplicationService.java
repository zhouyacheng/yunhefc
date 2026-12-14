package com.yunhefc.registration.application;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.player.PlayerAccountEligibility;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.contracts.match.MatchRegistrationContextPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.registration.domain.Registration;
import com.yunhefc.registration.domain.RegistrationStatus;
import com.yunhefc.registration.domain.RegistrationType;
import com.yunhefc.registration.dto.RegistrationDtos.RegistrationCreateRequest;
import com.yunhefc.registration.dto.RegistrationDtos.RegistrationView;
import com.yunhefc.registration.dto.RegistrationDtos.RemovalResult;
import com.yunhefc.registration.infrastructure.RegistrationMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class RegistrationAdminApplicationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationAdminApplicationService.class);

    private final RegistrationMapper registrationMapper;
    private final MatchRegistrationContextPort matchRegistrationContextPort;
    private final RegistrationCancellationService registrationCancellationService;
    private final RegistrationWriter registrationWriter;
    private final PlayerAccountEligibility playerEligibility;
    private final AuditRecorder auditRecorder;

    /**
     * REG-07：移除有效报名并留痕；移除 CONFIRMED 时同池最早候补递补，结果如实返回。
     * 先读报名取得比赛，再锁 team_match 行后复核，锁序与报名/取消一致。
     */
    @Transactional
    public RemovalResult remove(Long registrationId) {
        AuthPrincipal principal = CurrentUser.principal();
        Registration located = registrationMapper.selectById(registrationId);
        if (located == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "报名不存在");
        }
        // 跨队报名在锁比赛时一并拒绝；锁后以当前读复核，避免事务快照返回锁前旧状态。
        MatchSnapshot match = matchRegistrationContextPort
                .lockForRegistration(located.getMatchId(), principal.teamId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "报名不存在"));

        Registration registration = registrationMapper.selectByIdForUpdate(registrationId);
        if (registration == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "报名不存在");
        }
        requireRemovable(registration, match);

        LocalDateTime now = ShanghaiTime.now();
        Optional<Long> promotedPlayerId = registrationCancellationService
                .removeAndPromote(registration, principal.userId(), now, match);
        auditRecorder.recordCurrent("REGISTRATION_REMOVE", "REGISTRATION", registrationId,
                registrationSnapshot(registration),
                auditAfter(registration, principal.userId(), now, promotedPlayerId.orElse(null)));
        log.info("registration removed, registrationId={}, matchId={}, playerId={}, promotedPlayerId={}",
                registrationId, registration.getMatchId(), registration.getPlayerId(),
                promotedPlayerId.orElse(null));
        return new RemovalResult(true, promotedPlayerId.orElse(null), promotedPlayerId.isPresent());
    }

    /**
     * REG-08：管理员补录本队正式且账号 ACTIVE 的球员。仅比赛状态 0/1/2 可补录，
     * 不校验报名截止与开赛时间；按正式池名额确认/候补；不发通知，写审计。
     */
    @Transactional
    public RegistrationView add(Long matchId, RegistrationCreateRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        MatchSnapshot match = matchRegistrationContextPort
                .lockForRegistration(matchId, principal.teamId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "比赛不存在"));
        requireAddable(match);

        PlayerSnapshot player = playerEligibility.requireFormalActivePlayer(
                principal.teamId(), request.playerId());
        if (registrationMapper.countActiveRegistration(matchId, player.id()) > 0) {
            throw new BusinessException(ErrorCode.DUPLICATE_ACTIVE_REGISTRATION);
        }

        Registration registration = registrationWriter.create(match, player.id(),
                RegistrationType.PLAYER, ShanghaiTime.now());
        RegistrationStatus status = registration.getStatus();
        auditRecorder.recordCurrent("REGISTRATION_ADD", "REGISTRATION", registration.getId(),
                null, registrationSnapshot(registration));
        log.info("registration added by admin, registrationId={}, matchId={}, playerId={}, status={}",
                registration.getId(), matchId, player.id(), status.code());
        return RegistrationView.of(registration);
    }

    private void requireAddable(MatchSnapshot match) {
        if (!match.adminRegistrationOpen()) {
            throw new BusinessException(ErrorCode.MATCH_STATE_CONFLICT, "比赛当前不可补录报名");
        }
    }

    private void requireRemovable(Registration registration, MatchSnapshot match) {
        if (registration.getStatus() == RegistrationStatus.CANCELLED
                || registration.getStatus() == RegistrationStatus.REMOVED) {
            throw new BusinessException(ErrorCode.MATCH_STATE_CONFLICT, "报名已是终态");
        }
        if (!match.removalOpen()) {
            throw new BusinessException(ErrorCode.MATCH_STATE_CONFLICT, "比赛已结束或已取消");
        }
    }

    private static Map<String, Object> registrationSnapshot(Registration registration) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("playerId", registration.getPlayerId());
        values.put("type", registration.getType().code());
        values.put("status", registration.getStatus().code());
        values.put("registeredAt", registration.getRegisteredAt());
        return values;
    }

    private static Map<String, Object> auditAfter(Registration registration, Long removedBy,
                                                  LocalDateTime now, Long promotedPlayerId) {
        Map<String, Object> values = registrationSnapshot(registration);
        values.put("status", RegistrationStatus.REMOVED.code());
        values.put("cancelledAt", now);
        values.put("cancelledBy", removedBy);
        values.put("promotedPlayerId", promotedPlayerId);
        values.put("promoted", promotedPlayerId != null);
        return values;
    }
}
