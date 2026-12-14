package com.yunhefc.registration.dto;

import com.yunhefc.registration.domain.Registration;
import com.yunhefc.registration.domain.RegistrationStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public final class RegistrationDtos {

    private RegistrationDtos() {
    }

    public record RegistrationView(
            Long id,
            Long playerId,
            Integer type,
            String typeLabel,
            Integer status,
            String statusLabel,
            LocalDateTime registeredAt,
            LocalDateTime cancelledAt,
            boolean active) {

        public static RegistrationView of(Registration registration) {
            return new RegistrationView(
                    registration.getId(),
                    registration.getPlayerId(),
                    registration.getType().code(),
                    registration.getType().label(),
                    registration.getStatus().code(),
                    registration.getStatus().label(),
                    registration.getRegisteredAt(),
                    registration.getCancelledAt(),
                    registration.getStatus() == RegistrationStatus.CONFIRMED
                            || registration.getStatus() == RegistrationStatus.WAITLISTED);
        }
    }

    /** REG-08：管理员为本队正式球员补录比赛报名。 */
    public record RegistrationCreateRequest(@NotNull @Min(1) Long playerId) {
    }

    public record RegistrationResponse(RegistrationView registration) {
    }

    /**
     * 取消结果；未触发递补时 promotedPlayerId 为 null。
     */
    public record CancellationResult(boolean cancelled, Long promotedPlayerId, boolean promoted) {
    }

    /**
     * 管理员移除结果；未触发递补时 promotedPlayerId 为 null。
     */
    public record RemovalResult(boolean removed, Long promotedPlayerId, boolean promoted) {
    }
}
