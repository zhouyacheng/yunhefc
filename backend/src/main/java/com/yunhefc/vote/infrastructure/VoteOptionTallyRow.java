package com.yunhefc.vote.infrastructure;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class VoteOptionTallyRow {

    private Long voteId;
    private Long optionId;
    private Integer votes;
}
