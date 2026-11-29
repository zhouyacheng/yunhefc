package com.yunhefc.vote.infrastructure;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class VoteBallotAggregateRow {

    private Long userId;
    /** GROUP_CONCAT 的选项 ID 串（按 sort_no 升序）。 */
    private String optionIds;
    private LocalDateTime lastVotedAt;
}
