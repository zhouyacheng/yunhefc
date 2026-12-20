package com.yunhefc.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yunhefc.common.api.PresenceTrackedRequest;
import com.yunhefc.message.domain.MessageRules;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 公共消息接口对象（05 §3.23 MSC-01~05）。
 */
public final class MessageDtos {

    private MessageDtos() {
    }

    public record MessagePublic(
            Long id,
            String title,
            String content,
            LocalDateTime publishedAt) {
    }

    public record MessagePublicList(List<MessagePublic> items) {
    }

    public record MessageAdminSummary(
            Long id,
            String title,
            String content,
            int status,
            String statusLabel,
            LocalDateTime publishedAt,
            Long createdBy,
            String createdByName,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    public record MessageDeleteResult(boolean deleted) {
    }

    public record MessageCreateRequest(
            @NotBlank @Size(max = MessageRules.TITLE_MAX) String title,
            @NotBlank @Size(max = MessageRules.CONTENT_MAX) String content,
            @NotNull Integer status) {

        public MessageCreateRequest {
            title = title == null ? null : title.strip();
            content = content == null ? null : content.strip();
        }
    }

    /**
     * MSC-04 部分更新：缺省字段不修改；显式 null 由规则层拒绝；发布/下架通过 status 提交。
     */
    @Getter
    @Setter
    public static class MessageUpdateRequest extends PresenceTrackedRequest {

        @Size(max = MessageRules.TITLE_MAX)
        private String title;

        @Size(max = MessageRules.CONTENT_MAX)
        private String content;

        private Integer status;

        @JsonProperty("title")
        public void setTitle(String title) {
            markPresent("title");
            this.title = title == null ? null : title.strip();
        }

        @JsonProperty("content")
        public void setContent(String content) {
            markPresent("content");
            this.content = content == null ? null : content.strip();
        }

        @JsonProperty("status")
        public void setStatus(Integer status) {
            markPresent("status");
            this.status = status;
        }

        @JsonIgnore
        public boolean hasTitle() {
            return getPresentFields().contains("title");
        }

        @JsonIgnore
        public boolean hasContent() {
            return getPresentFields().contains("content");
        }

        @JsonIgnore
        public boolean hasStatus() {
            return getPresentFields().contains("status");
        }
    }
}
