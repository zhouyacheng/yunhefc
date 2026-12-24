package com.yunhefc.auth.dto;

import com.yunhefc.contracts.activity.ActivityInviteSnapshot;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record SmsCodeRequest(
            @NotBlank String phone,
            @NotBlank String purpose) {
    }

    public record RegisterRequest(
            @NotBlank String phone,
            @NotBlank String code,
            @NotBlank String password,
            @NotBlank @Size(max = 32) String name,
            @NotNull Integer position,
            String inviteToken) {
    }

    public record LoginRequest(
            @NotBlank String phone,
            @NotBlank String password) {
    }

    public record ResetPasswordRequest(
            @NotBlank String phone,
            @NotBlank String code,
            @NotBlank String newPassword) {
    }

    public record UserView(
            Long id,
            String name,
            String phoneMasked,
            Integer status,
            String statusLabel,
            Set<String> roles,
            LocalDateTime createdAt,
            boolean wechatBound) {
    }

    public record PlayerView(
            Long id,
            String name,
            Integer jersey,
            Integer type,
            String typeLabel,
            Integer position,
            String positionLabel,
            BigDecimal skill,
            String remark,
            String avatarUrl) {
    }

    public record AuthResult(UserView user, PlayerView player, Set<String> permissions) {
    }

    public record AuthResponse(UserView user, PlayerView player, Set<String> permissions, String csrfToken) {
    }

    public record RegisterResult(UserView user, PlayerView player) {
    }

    public record SessionResponse(UserView user, PlayerView player, String csrfToken) {
    }

    public record BLoginResponse(UserView user, Set<String> permissions, String csrfToken) {
    }

    public record AdminTicketResponse(String ticket, long expiresIn) {
    }

    public record AdminTicketExchangeRequest(
            @NotBlank @Size(max = 128) String ticket) {
    }

    public record MeView(
            UserView user,
            PlayerView player,
            Set<String> roles,
            Set<String> permissions,
            int unreadCount) {
    }

    public record BMeView(
            UserView user,
            Set<String> permissions,
            List<String> sections) {
    }

    public record UserSummary(
            Long id,
            String name,
            String phoneMasked,
            Integer status,
            String statusLabel,
            Set<String> roles,
            Integer type,
            String typeLabel) {
    }

    public record PhoneUpdateRequest(@NotBlank String phone) {
    }

    public record InviteCreateRequest(
            @NotNull Integer type,
            Long matchId,
            Integer expiresInDays,
            Integer maxUses) {
    }

    public record MatchInviteCreateRequest(Integer expiresInDays, Integer maxUses) {
    }

    public record ActivityInviteCreateRequest(
            @Min(1) @Max(30) Integer expiresInDays) {
    }

    public record TeamView(Long id, String name, String shortName) {
    }

    /** 活动邀请关联活动摘要（API DTO）；仅 INV-01 在活动软删除后仍返回展示摘要供失效票根使用。 */
    public record InviteActivitySummary(
            Long id,
            String title,
            Integer type,
            String typeLabel,
            LocalDateTime startAt,
            LocalDateTime endAt,
            LocalDateTime signupDeadline,
            int capacity,
            int signupCount,
            String location,
            Integer status,
            String statusLabel) {

        public static InviteActivitySummary from(ActivityInviteSnapshot activity) {
            return new InviteActivitySummary(
                    activity.id(), activity.title(), activity.type(), activity.typeLabel(),
                    activity.startAt(), activity.endAt(), activity.signupDeadline(),
                    activity.capacity(), activity.signupCount(), activity.location(),
                    activity.status(), activity.statusLabel());
        }
    }

    /** 邀请关联比赛的摘要子集，与 match 域 MatchSummary 区分，避免同名类型漂移。 */
    public record InviteMatchSummary(
            Long id,
            String title,
            String season,
            Integer seasonMatchNo,
            Integer totalMatchNo,
            LocalDateTime startAt,
            LocalDateTime endAt,
            String venue,
            Integer status,
            String homeTeamName,
            String awayTeamName) {
    }

    public record InviteView(
            Long id,
            Integer type,
            String typeLabel,
            TeamView team,
            Long matchId,
            InviteMatchSummary match,
            Long activityId,
            InviteActivitySummary activity,
            UserSummary inviter,
            LocalDateTime expiresAt,
            Integer maxUses,
            Integer usedCount,
            Integer remainingUses,
            Integer status,
            String statusLabel,
            boolean exhausted,
            LocalDateTime createdAt) {
    }

    public record InviteCreatedView(String inviteUrl, LocalDateTime expiresAt) {
    }

    /**
     * INV-03/INV-07 专用：token 供小程序拼接分享路径，与 inviteUrl 同源，只返回一次。
     * 与 InviteCreatedView 仅差 token；INV-05 不应向 B 端暴露 token，故独立。命名沿用 AuthDtos 的 *View 约定。
     */
    public record InviteTokenCreatedView(String inviteUrl, String token, LocalDateTime expiresAt) {
    }
}
