package com.yunhefc.player.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.yunhefc.common.security.PhonePolicy;
import com.yunhefc.player.domain.JerseyNumber;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

public final class PlayerDtos {

    static final String SKILL_MESSAGE = "星级必须为 1.00–5.00，最多两位小数";

    private PlayerDtos() {
    }

    public record PlayerAdminQuery(
            String name,
            String region,
            Integer type,
            Boolean admin,
            Integer status,
            Integer position,
            Integer skillLevel,
            String sort,
            long page,
            long pageSize) {
    }

    public record PlayerAdminView(
            Long id,
            String name,
            Integer jersey,
            Integer position,
            String positionLabel,
            Integer secondaryPosition,
            String secondaryPositionLabel,
            Integer thirdPosition,
            String thirdPositionLabel,
            String region,
            String remark,
            String avatarUrl,
            BigDecimal skill,
            Integer type,
            String typeLabel,
            Long userId,
            String phoneMasked,
            Integer status,
            String statusLabel,
            boolean admin,
            Set<String> roles,
            LocalDateTime createdAt,
            boolean wechatBound) {
    }

    public record PlayerConvertRequest(
            @Min(JerseyNumber.MIN) @Max(JerseyNumber.MAX) Integer jersey) {
    }

    public record PlayerDemoteRequest(
            @NotBlank @Size(max = 200) String reason) {
    }

    public record AvatarUploadView(
            String objectKey,
            String signedUrl) {
    }

    public record PlayerDisableRequest(
            @NotBlank @Size(max = 200) String reason) {
    }

    public record PlayerCreateRequest(
            @NotBlank @Pattern(regexp = PhonePolicy.REGEX, message = "手机号格式不正确") String phone,
            @NotBlank @Size(min = 8, max = 64, message = "密码需为 8–64 位") String password,
            @NotNull @Min(0) @Max(1) Integer type,
            @NotBlank @Size(max = 32) String name,
            @Min(JerseyNumber.MIN) @Max(JerseyNumber.MAX) Integer jersey,
            @Size(max = 64) String region,
            @Size(max = 200) String remark,
            @NotNull @Min(0) @Max(3) Integer position,
            @Min(0) @Max(3) Integer secondaryPosition,
            @Min(0) @Max(3) Integer thirdPosition,
            @DecimalMin(value = "1.00", message = SKILL_MESSAGE)
            @DecimalMax(value = "5.00", message = SKILL_MESSAGE)
            BigDecimal skill) {
    }

    public record PlayerRestoreRequest(
            @Min(0) @Max(1) Integer type,
            String password,
            @NotBlank @Size(max = 200) String reason,
            @NotBlank @Size(max = 32) String name,
            @Min(JerseyNumber.MIN) @Max(JerseyNumber.MAX) Integer jersey,
            @Size(max = 64) String region,
            @Size(max = 200) String remark,
            @NotNull @Min(0) @Max(3) Integer position,
            @Min(0) @Max(3) Integer secondaryPosition,
            @Min(0) @Max(3) Integer thirdPosition,
            @DecimalMin(value = "1.00", message = SKILL_MESSAGE)
            @DecimalMax(value = "5.00", message = SKILL_MESSAGE)
            BigDecimal skill) {
    }

    public record PlayerUpdateRequest(
            @Size(max = 32) String name,
            PatchJersey jersey,
            @Size(max = 64) String region,
            @Min(0) @Max(3) Integer position,
            PatchPosition secondaryPosition,
            PatchPosition thirdPosition,
            @DecimalMin(value = "1.00", message = SKILL_MESSAGE)
            @DecimalMax(value = "5.00", message = SKILL_MESSAGE)
            BigDecimal skill,
            @Size(max = 200) String remark,
            @Size(max = 512) String avatarUrl) {
    }

    public record PlayerView(
            Long id,
            String name,
            Integer jersey,
            Integer type,
            String typeLabel,
            Integer position,
            String positionLabel,
            Integer secondaryPosition,
            String secondaryPositionLabel,
            Integer thirdPosition,
            String thirdPositionLabel,
            String region,
            String remark,
            String avatarUrl,
            BigDecimal skill) {

        public static PlayerView from(PlayerAdminView view) {
            return new PlayerView(
                    view.id(),
                    view.name(),
                    view.jersey(),
                    view.type(),
                    view.typeLabel(),
                    view.position(),
                    view.positionLabel(),
                    view.secondaryPosition(),
                    view.secondaryPositionLabel(),
                    view.thirdPosition(),
                    view.thirdPositionLabel(),
                    view.region(),
                    view.remark(),
                    view.avatarUrl(),
                    view.skill());
        }
    }

    /**
     * 自助资料仅允许姓名、地区、备注、第一/第二/第三位置与头像；其余字段由 {@link JsonAnySetter} 收集后拒绝。
     */
    @Getter
    @Setter
    public static class PlayerSelfUpdateRequest {

        @Size(max = 32)
        private String name;

        @Size(max = 64)
        private String region;

        @Size(max = 200)
        private String remark;

        @Min(0)
        @Max(3)
        private Integer position;

        private PatchPosition secondaryPosition;

        private PatchPosition thirdPosition;

        @Size(max = 512)
        private String avatarUrl;

        @JsonIgnore
        private final Set<String> unknownFields = new LinkedHashSet<>();

        @JsonAnySetter
        void addUnknownField(String field, JsonNode value) {
            if (!field.endsWith("Label") && !field.endsWith("Labels")) {
                unknownFields.add(field);
            }
        }
    }
}
