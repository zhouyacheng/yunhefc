package com.yunhefc.vote.domain;

import com.yunhefc.common.enums.CodedEnum;

/**
 * 本人投票状态（VOT-01 列表卡三态，02 §5.16、P-176）：由本人选票行派生——
 * 有有效行为已投；仅伪删除行为已撤；无行为未投。改票不留史不影响派生（04 §5.39）。
 */
public enum BallotState implements CodedEnum {

    NOT_VOTED(0),
    VOTED(1),
    REVOKED(2);

    private final int code;

    BallotState(int code) {
        this.code = code;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String label() {
        return name();
    }
}
