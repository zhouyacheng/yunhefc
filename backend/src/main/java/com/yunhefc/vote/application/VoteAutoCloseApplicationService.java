package com.yunhefc.vote.application;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.vote.domain.VoteStatus;
import com.yunhefc.vote.infrastructure.VoteMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 截止自动终态：到达 deadline_at 的进行中投票条件更新置已结束（仿比赛自动锁定，04 §5.37）。
 * 无通知；单条条件更新语句天然幂等，重复执行命中 0 行。
 */
@Service
@RequiredArgsConstructor
public class VoteAutoCloseApplicationService {

    private static final Logger log = LoggerFactory.getLogger(VoteAutoCloseApplicationService.class);

    private final VoteMapper voteMapper;

    /**
     * @return 本次实际结束的投票数；重复执行返回 0。
     */
    @Transactional
    public int closeExpired() {
        LocalDateTime now = ShanghaiTime.now();
        int closed = voteMapper.closeExpired(
                VoteStatus.ONGOING.code(), VoteStatus.FINISHED.code(), now);
        if (closed > 0) {
            log.debug("Closed expired votes, count={}", closed);
        }
        return closed;
    }
}
