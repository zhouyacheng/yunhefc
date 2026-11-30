package com.yunhefc.vote.application;

import com.yunhefc.common.optimisticlock.VersionedWrite;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.vote.domain.Vote;
import com.yunhefc.vote.domain.VoteOption;
import com.yunhefc.vote.domain.VoteRules;
import com.yunhefc.vote.dto.VoteDtos.BallotRequest;
import com.yunhefc.vote.dto.VoteDtos.BallotWithdrawResult;
import com.yunhefc.vote.dto.VoteDtos.VoteDetail;
import com.yunhefc.vote.infrastructure.VoteMapper;
import com.yunhefc.vote.infrastructure.VoteSelectionMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * C 端投票/改票/撤票（VOT-03/04）：目标状态幂等、无 Idempotency-Key；
 * 投票与行锁串行截止自动终态，终态或已过 deadline 一律 40921（05 §3.19）。
 */
@Service
@RequiredArgsConstructor
public class VoteBallotApplicationService {

    private static final Logger log = LoggerFactory.getLogger(VoteBallotApplicationService.class);
    private static final VersionedWrite<Vote> VOTES = VersionedWrite.of("投票", Vote::getVersion);

    private final VoteMapper voteMapper;
    private final VoteSelectionMapper selectionMapper;
    private final VoteQueryService queryService;

    @Transactional
    public VoteDetail ballot(Long voteId, BallotRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        Vote vote = lockOpenVote(principal, voteId);
        List<VoteOption> options = queryService.optionsByVote(voteId);
        Set<Long> owned = options.stream().map(VoteOption::getId).collect(Collectors.toSet());
        List<Long> targets = VoteRules.requireBallotOptionIds(
                request.optionIds(), vote.getMaxChoices(), owned);
        replaceBallot(voteId, principal.userId(), targets);
        log.info("vote ballot cast, voteId={}, userId={}, optionCount={}",
                voteId, principal.userId(), targets.size());
        return queryService.detailOf(vote, principal);
    }

    @Transactional
    public BallotWithdrawResult withdraw(Long voteId) {
        AuthPrincipal principal = CurrentUser.principal();
        lockOpenVote(principal, voteId);
        selectionMapper.deactivateExcluding(voteId, principal.userId(), List.of());
        log.info("vote ballot withdrawn, voteId={}, userId={}", voteId, principal.userId());
        return new BallotWithdrawResult(true);
    }

    /**
     * 行锁 + 读侧兜底：锁定行使投票/撤票与自动终态任务、管理端编辑互斥；
     * 已过 deadline 但任务未落库时同样拒绝（40921）。
     */
    private Vote lockOpenVote(AuthPrincipal principal, Long voteId) {
        Vote vote = voteMapper.selectByIdForUpdate(voteId, principal.teamId());
        if (vote == null) {
            throw VOTES.notFound();
        }
        LocalDateTime now = ShanghaiTime.now();
        VoteRules.requireOpen(vote, now);
        return vote;
    }

    /** 整批替换：目标行插入或翻位恢复，不在目标集的行置伪删除（04 §5.39）。 */
    private void replaceBallot(Long voteId, Long userId, List<Long> targets) {
        selectionMapper.upsertSelections(voteId, userId, targets);
        selectionMapper.deactivateExcluding(voteId, userId, targets);
    }
}
