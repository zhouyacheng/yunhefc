package com.yunhefc.registration.application;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.registration.domain.Registration;
import com.yunhefc.registration.domain.RegistrationPolicy;
import com.yunhefc.registration.domain.RegistrationStatus;
import com.yunhefc.registration.domain.RegistrationType;
import com.yunhefc.registration.infrastructure.RegistrationMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 报名分池判定与写入；自助报名与管理员补录共用，调用方负责前置资格与重复校验。
 */
@Component
@RequiredArgsConstructor
class RegistrationWriter {

    private static final Logger log = LoggerFactory.getLogger(RegistrationWriter.class);

    private final RegistrationMapper registrationMapper;

    Registration create(MatchSnapshot match, Long playerId, RegistrationType type,
                        LocalDateTime registeredAt) {
        int confirmed = registrationMapper.countByTypeAndStatus(
                match.id(), type.code(), RegistrationStatus.CONFIRMED.code());
        int waitlist = registrationMapper.countByTypeAndStatus(
                match.id(), RegistrationType.PLAYER.code(), RegistrationStatus.WAITLISTED.code());
        RegistrationStatus status = RegistrationPolicy.decide(type, confirmed, waitlist,
                match.capacity(), match.guestCapacity(), match.waitlistCapacity());

        Registration registration = new Registration();
        registration.setMatchId(match.id());
        registration.setPlayerId(playerId);
        registration.setType(type);
        registration.setStatus(status);
        registration.setRegisteredAt(registeredAt);
        try {
            registrationMapper.insert(registration);
        } catch (DuplicateKeyException ex) {
            log.debug("registration unique key conflict, matchId={}, playerId={}",
                    match.id(), playerId, ex);
            return tryReviveSoftDeleted(registration)
                    .orElseThrow(() -> new BusinessException(
                            ErrorCode.DUPLICATE_ACTIVE_REGISTRATION));
        }
        return registration;
    }

    /**
     * 比赛删除级联伪删除的报名仍占用唯一键，重新报名时复活原行并沿用原 id。
     * 命中返回复活后的报名；未命中返回 empty，由调用方按重复处理。
     */
    private Optional<Registration> tryReviveSoftDeleted(Registration registration) {
        Registration blocking = registrationMapper.selectActiveIncludingDeletedForUpdate(
                registration.getMatchId(), registration.getPlayerId());
        if (blocking == null || !blocking.isSoftDeleted()) {
            return Optional.empty();
        }
        blocking.reviveOnReRegister(registration.getType(), registration.getStatus(),
                registration.getRegisteredAt());
        if (registrationMapper.markRevived(blocking) == 0) {
            return Optional.empty();
        }
        log.info("registration revived from soft-deleted row, registrationId={}, matchId={}, "
                        + "playerId={}, status={}",
                blocking.getId(), blocking.getMatchId(), blocking.getPlayerId(),
                blocking.getStatus().code());
        return Optional.of(blocking);
    }
}
