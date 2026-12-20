package com.yunhefc.sponsor.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yunhefc.common.api.PresenceTrackedRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 赞助接口对象（05 §3.20 SPA-01~07）。
 */
public final class SponsorDtos {

    private SponsorDtos() {
    }

    public record SponsorPublic(
            Long id,
            String name,
            int tier,
            String tierLabel,
            String logoUrl,
            String description) {
    }

    public record SponsorTierGroup(
            int tier,
            String tierLabel,
            List<SponsorPublic> items) {
    }

    public record SponsorPublicList(List<SponsorTierGroup> groups) {
    }

    public record SponsorAdminSummary(
            Long id,
            String name,
            int tier,
            String tierLabel,
            String logoUrl,
            String description,
            int sortOrder,
            Long createdBy,
            String createdByName,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    public record SponsorAdminList(List<SponsorAdminSummary> items) {
    }

    public record SponsorImageView(String objectKey, String signedUrl) {
    }

    public record SponsorDeleteResult(boolean deleted) {
    }

    public record SponsorCreateRequest(
            @NotBlank @Size(max = 50) String name,
            @NotNull Integer tier,
            @NotBlank @Size(max = 255) String logoObjectKey,
            @Size(max = 500) String description) {

        public SponsorCreateRequest {
            name = name == null ? null : name.strip();
            description = description == null ? null : description.strip();
        }
    }

    /**
     * SPA-04 部分更新：缺省字段不修改；description 显式 null/空串清空；name/tier/logoObjectKey 显式 null 拒绝。
     */
    @Getter
    @Setter
    public static class SponsorUpdateRequest extends PresenceTrackedRequest {

        @Size(max = 50)
        private String name;

        private Integer tier;

        @Size(max = 500)
        private String description;

        @Size(max = 255)
        private String logoObjectKey;

        @JsonProperty("name")
        public void setName(String name) {
            markPresent("name");
            this.name = name == null ? null : name.strip();
        }

        @JsonProperty("tier")
        public void setTier(Integer tier) {
            markPresent("tier");
            this.tier = tier;
        }

        @JsonProperty("description")
        public void setDescription(String description) {
            markPresent("description");
            this.description = description == null ? null : description.strip();
        }

        @JsonProperty("logoObjectKey")
        public void setLogoObjectKey(String logoObjectKey) {
            markPresent("logoObjectKey");
            this.logoObjectKey = logoObjectKey;
        }

        @JsonIgnore
        public boolean hasName() {
            return getPresentFields().contains("name");
        }

        @JsonIgnore
        public boolean hasTier() {
            return getPresentFields().contains("tier");
        }

        @JsonIgnore
        public boolean hasDescription() {
            return getPresentFields().contains("description");
        }

        @JsonIgnore
        public boolean hasLogoObjectKey() {
            return getPresentFields().contains("logoObjectKey");
        }
    }

    public record SponsorMoveRequest(@NotBlank String direction) {
    }
}
