package com.yunhefc.vote.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yunhefc.common.api.PresenceTrackedRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class VoteDtos {

    private VoteDtos() {
    }

    /** VOT-01 列表卡：不含 description 与 options 明细（05 §4）。 */
    /** VOT-01 C 端筛选（P-178）：状态与时间条件与 scope 取交集。 */
    public record VoteListQuery(
            Integer scope,
            Integer status,
            String month,
            String startDate,
            String endDate) {
    }

    public record VoteSummary(
            Long id,
            String title,
            int status,
            String statusLabel,
            LocalDateTime deadlineAt,
            int maxChoices,
            int optionCount,
            int votedCount,
            int eligibleCount,
            boolean closed,
            boolean balloted,
            int ballotState,
            String ballotStateLabel,
            LocalDateTime createdAt) {
    }

    /** VOT-05 行选项（P-177）：B14 改文字按 id 全量回传 VOT-07 的取数源；不含票数与 share。 */
    public record VoteAdminOptionView(Long id, String label, String imageUrl) {
    }

    /** VOT-05 B 端列表：另附创建人、乐观锁版本与改文字取数源（description/options，P-177）。 */
    public record VoteAdminSummary(
            Long id,
            String title,
            String description,
            int status,
            String statusLabel,
            LocalDateTime deadlineAt,
            int maxChoices,
            int optionCount,
            int votedCount,
            int eligibleCount,
            boolean closed,
            Long createdBy,
            String createdByName,
            LocalDateTime createdAt,
            int version,
            List<VoteAdminOptionView> options) {
    }

    public record VoteOptionView(
            Long id,
            String label,
            String imageUrl,
            int votes,
            BigDecimal share) {
    }

    /** VOT-02/06/07/08/09 详情：分级可见，不含投票人身份（VOT-11 除外）。 */
    public record VoteDetail(
            Long id,
            String title,
            String description,
            int status,
            String statusLabel,
            LocalDateTime deadlineAt,
            int maxChoices,
            int optionCount,
            int votedCount,
            int eligibleCount,
            boolean closed,
            List<Long> myChoiceOptionIds,
            List<VoteOptionView> options,
            int version,
            LocalDateTime createdAt) {
    }

    /** VOT-11 实名明细行；注销账号姓名返回「已注销」。 */
    public record VoteBallotRow(
            Long userId,
            String userName,
            Integer jersey,
            List<Long> choiceOptionIds,
            List<String> choiceLabels,
            LocalDateTime lastVotedAt) {
    }

    public record BallotRequest(@NotEmpty List<Long> optionIds) {
    }

    public record BallotWithdrawResult(boolean withdrawn) {
    }

    public record VoteDeleteResult(boolean deleted) {
    }

    public record VoteImageView(String objectKey, String signedUrl) {
    }

    public record VoteOptionInput(
            @NotBlank @Size(max = 64) String label,
            String imageObjectKey) {

        /** 先去除首尾空白再进入 @Size 校验，与 05 VOT-06 口径一致。 */
        public VoteOptionInput {
            label = label == null ? null : label.strip();
        }
    }

    public record VoteCreateRequest(
            @NotBlank @Size(max = 64) String title,
            @Size(max = 500) String description,
            @NotNull LocalDateTime deadlineAt,
            @NotNull Integer maxChoices,
            @NotEmpty @Valid List<VoteOptionInput> options) {

        public VoteCreateRequest {
            title = title == null ? null : title.strip();
            description = description == null ? null : description.strip();
        }
    }

    public record VoteOptionLabel(@NotNull @Positive Long id, @NotBlank @Size(max = 64) String label) {

        public VoteOptionLabel {
            label = label == null ? null : label.strip();
        }
    }

    /**
     * VOT-07 文字修正：title/description 省略视为不修改；options 按 id 全量给出、只改 label，
     * 增删/漏项返回 40001（05 §3.19）。
     */
    @Getter
    @Setter
    public static class VoteTextUpdateRequest extends PresenceTrackedRequest {

        @Size(max = 64)
        private String title;

        @Size(max = 500)
        private String description;

        @NotEmpty
        @Valid
        private List<VoteOptionLabel> options;

        @NotNull
        private Integer version;

        @JsonProperty("title")
        public void setTitle(String title) {
            markPresent("title");
            this.title = title == null ? null : title.strip();
        }

        @JsonProperty("description")
        public void setDescription(String description) {
            markPresent("description");
            this.description = description == null ? null : description.strip();
        }

        @JsonProperty("options")
        public void setOptions(List<VoteOptionLabel> options) {
            markPresent("options");
            this.options = options;
        }

        @JsonProperty("version")
        public void setVersion(Integer version) {
            markPresent("version");
            this.version = version;
        }

        @JsonIgnore
        public boolean hasTitle() {
            return getPresentFields().contains("title");
        }

        @JsonIgnore
        public boolean hasDescription() {
            return getPresentFields().contains("description");
        }
    }

    public record VoteDeadlineRequest(@NotNull LocalDateTime deadlineAt, @NotNull Integer version) {
    }

    public record VoteCancelRequest(@NotNull Integer version) {
    }

    public record VoteDeleteRequest(@NotNull Integer version) {
    }
}
