package com.yunhefc.registration.application;

import com.yunhefc.attendance.application.AttendanceApplicationService;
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
    private final AttendanceApplicationService attendanceApplicationService;
    private final AuditRecorder auditRecorder;

    /**
     * REG-07：移除有效报名并留痕；移除 CONFIRMED 时同池最早候补递补，结果如实返回；
     * 同事务软删除该球员本场考勤（无记录忽略，结果记入审计 attendanceRemoved）。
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
        boolean attendanceRemoved = attendanceApplicationService
                .softDeleteByMatchAndPlayer(registration.getMatchId(), registration.getPlayerId());
        RemovalOutcome outcome = new RemovalOutcome(promotedPlayerId.orElse(null), attendanceRemoved);
        auditRecorder.recordCurrent("REGISTRATION_REMOVE", "REGISTRATION", registrationId,
                RegistrationAuditSnapshot.of(registration).toMap(),
                RegistrationAuditSnapshot.removed(registration, principal.userId(), now, outcome)
                        .toMap());
        log.info("registration removed, registrationId={}, matchId={}, playerId={}, "
                        + "promotedPlayerId={}, attendanceRemoved={}",
                registrationId, registration.getMatchId(), registration.getPlayerId(),
                promotedPlayerId.orElse(null), attendanceRemoved);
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
                null, RegistrationAuditSnapshot.of(registration).toMap());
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

    private record RegistrationAuditSnapshot(
            Registration registration,
            int statusCode,
            LocalDateTime cancelledAt,
            Long cancelledBy,
            Long promotedPlayerId,
            boolean attendanceRemoved) {

        static RegistrationAuditSnapshot of(Registration registration) {
            return new RegistrationAuditSnapshot(registration, registration.getStatus().code(),
                    null, null, null, false);
        }

        static RegistrationAuditSnapshot removed(Registration registration, Long removedBy,
                                                 LocalDateTime now, RemovalOutcome outcome) {
            return new RegistrationAuditSnapshot(registration, RegistrationStatus.REMOVED.code(),
                    now, removedBy, outcome.promotedPlayerId(), outcome.attendanceRemoved());
        }

        Map<String, Object> toMap() {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("playerId", registration.getPlayerId());
            values.put("type", registration.getType().code());
            values.put("status", statusCode);
            values.put("registeredAt", registration.getRegisteredAt());
            if (cancelledAt != null) {
                values.put("cancelledAt", cancelledAt);
                values.put("cancelledBy", cancelledBy);
                values.put("promotedPlayerId", promotedPlayerId);
                values.put("promoted", promotedPlayerId != null);
                values.put("attendanceRemoved", attendanceRemoved);
            }
            return values;
        }
    }

    private record RemovalOutcome(Long promotedPlayerId, boolean attendanceRemoved) {
    }
}
