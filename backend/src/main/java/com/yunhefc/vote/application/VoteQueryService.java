package com.yunhefc.vote.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.common.api.PageQuery;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.optimisticlock.VersionedWrite;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.common.util.DateRanges;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.contracts.security.UserAccountSnapshot;
import com.yunhefc.contracts.security.UserAccountStatusCodes;
import com.yunhefc.infra.storage.OssGateway;
import com.yunhefc.vote.domain.Vote;
import com.yunhefc.vote.domain.VoteOption;
import com.yunhefc.vote.domain.BallotState;
import com.yunhefc.vote.domain.VoteRules;
import com.yunhefc.vote.domain.VoteStatus;
import com.yunhefc.vote.dto.VoteDtos.VoteAdminOptionView;
import com.yunhefc.vote.dto.VoteDtos.VoteAdminSummary;
import com.yunhefc.vote.dto.VoteDtos.VoteBallotRow;
import com.yunhefc.vote.dto.VoteDtos.VoteDetail;
import com.yunhefc.vote.dto.VoteDtos.VoteListQuery;
import com.yunhefc.vote.dto.VoteDtos.VoteOptionView;
import com.yunhefc.vote.dto.VoteDtos.VoteSummary;
import com.yunhefc.vote.infrastructure.VoteBallotAggregateRow;
import com.yunhefc.vote.infrastructure.VoteMapper;
import com.yunhefc.vote.infrastructure.VoteOptionMapper;
import com.yunhefc.vote.infrastructure.VoteOptionTallyRow;
import com.yunhefc.vote.infrastructure.VoteSelectionMapper;
import com.yunhefc.vote.infrastructure.VoteVotedCountRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 投票读侧（VOT-01/02/05/11）：票数/已投/应投实时聚合、批量 SQL 无 N+1（05 §3.19、04 §5.39）。
 * 读侧按 deadline_at 兜底派生 closed，定时任务未落库时展示与可投性一致。
 */
@Service
@RequiredArgsConstructor
public class VoteQueryService {

    private static final VersionedWrite<Vote> VOTES = VersionedWrite.of("投票", Vote::getVersion);

    private final VoteMapper voteMapper;
    private final VoteOptionMapper optionMapper;
    private final VoteSelectionMapper selectionMapper;
    private final OssGateway ossGateway;
    private final PlayerReadPort playerReadPort;
    private final UserAccountReadPort userAccountReadPort;

    @Transactional(readOnly = true)
    public PageResponse<VoteSummary> list(VoteListQuery query, long page, long pageSize) {
        VoteRules.requireScope(query.scope());
        VoteRules.requireStatusFilter(query.status());
        PageQuery pageQuery = PageQuery.of(page, pageSize);
        AuthPrincipal principal = CurrentUser.principal();
        LocalDateTime now = ShanghaiTime.now();
        Page<Vote> result = voteMapper.selectPage(
                new Page<>(pageQuery.page(), pageQuery.pageSize()),
                pageWrapper(principal.teamId(), query, now));
        List<Vote> votes = result.getRecords();
        if (votes.isEmpty()) {
            return PageResponse.of(List.of(), result.getTotal(), pageQuery.page(), pageQuery.pageSize());
        }
        Aggregation agg = aggregate(votes, false, principal);
        List<Long> ids = voteIds(votes);
        Set<Long> balloted = new HashSet<>(selectionMapper.selectBallotedVoteIds(
                principal.userId(), ids));
        Set<Long> everBalloted = new HashSet<>(selectionMapper.selectAnyBallotedVoteIds(
                principal.userId(), ids));
        List<VoteSummary> items = votes.stream()
                .map(vote -> {
                    BallotState state = ballotState(balloted, everBalloted, vote.getId());
                    return new VoteSummary(
                            vote.getId(),
                            vote.getTitle(),
                            vote.getStatus().code(),
                            vote.getStatus().label(),
                            vote.getDeadlineAt(),
                            vote.getMaxChoices(),
                            agg.optionsByVote.getOrDefault(vote.getId(), List.of()).size(),
                            agg.votedByVote.getOrDefault(vote.getId(), 0),
                            agg.eligible,
                            VoteRules.isClosed(vote, now),
                            state == BallotState.VOTED,
                            state.code(),
                            state.label(),
                            vote.getCreatedAt());
                })
                .toList();
        return PageResponse.of(items, result.getTotal(), pageQuery.page(), pageQuery.pageSize());
    }

    @Transactional(readOnly = true)
    public VoteDetail detail(Long voteId) {
        AuthPrincipal principal = CurrentUser.principal();
        return detailOf(requireVote(principal.teamId(), voteId), principal);
    }

    /** 详情装配复用：写接口在事务内传入已锁定的投票行与主体，不隐式再读会话。 */
    public VoteDetail detailOf(Vote vote, AuthPrincipal actor) {
        LocalDateTime now = ShanghaiTime.now();
        Aggregation agg = aggregate(List.of(vote), true, actor);
        List<VoteOption> options = agg.optionsByVote.getOrDefault(vote.getId(), List.of());
        Map<Long, Integer> votesByOption = agg.tallyByVote
                .getOrDefault(vote.getId(), Map.of());
        int votedCount = agg.votedByVote.getOrDefault(vote.getId(), 0);
        List<VoteOptionView> optionViews = options.stream()
                .map(option -> new VoteOptionView(
                        option.getId(),
                        option.getLabel(),
                        option.getImageObjectKey() == null
                                ? null : ossGateway.signedUrl(option.getImageObjectKey()),
                        votesByOption.getOrDefault(option.getId(), 0),
                        share(votesByOption.getOrDefault(option.getId(), 0), votedCount)))
                .toList();
        Set<Long> mine = agg.myChoices.getOrDefault(vote.getId(), Set.of());
        return new VoteDetail(
                vote.getId(),
                vote.getTitle(),
                vote.getDescription(),
                vote.getStatus().code(),
                vote.getStatus().label(),
                vote.getDeadlineAt(),
                vote.getMaxChoices(),
                options.size(),
                votedCount,
                agg.eligible,
                VoteRules.isClosed(vote, now),
                options.stream().map(VoteOption::getId).filter(mine::contains).toList(),
                optionViews,
                vote.getVersion(),
                vote.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public PageResponse<VoteAdminSummary> adminList(Integer status, long page, long pageSize) {
        VoteRules.requireStatusFilter(status);
        PageQuery pageQuery = PageQuery.of(page, pageSize);
        AuthPrincipal principal = CurrentUser.principal();
        LambdaQueryWrapper<Vote> wrapper = new LambdaQueryWrapper<Vote>()
                .eq(Vote::getTeamId, principal.teamId())
                .eq(status != null, Vote::getStatus, status == null ? null : VoteStatus.of(status))
                .orderByDesc(Vote::getCreatedAt)
                .orderByDesc(Vote::getId);
        Page<Vote> result = voteMapper.selectPage(
                new Page<>(pageQuery.page(), pageQuery.pageSize()), wrapper);
        List<Vote> votes = result.getRecords();
        if (votes.isEmpty()) {
            return PageResponse.of(List.of(), result.getTotal(), pageQuery.page(), pageQuery.pageSize());
        }
        LocalDateTime now = ShanghaiTime.now();
        Aggregation agg = aggregate(votes, false, principal);
        Map<Long, String> names = playerNames(votes.stream().map(Vote::getCreatedBy).collect(Collectors.toSet()));
        List<VoteAdminSummary> items = votes.stream()
                .map(vote -> {
                    List<VoteOption> options = agg.optionsByVote.getOrDefault(vote.getId(), List.of());
                    return new VoteAdminSummary(
                            vote.getId(),
                            vote.getTitle(),
                            vote.getDescription(),
                            vote.getStatus().code(),
                            vote.getStatus().label(),
                            vote.getDeadlineAt(),
                            vote.getMaxChoices(),
                            options.size(),
                            agg.votedByVote.getOrDefault(vote.getId(), 0),
                            agg.eligible,
                            VoteRules.isClosed(vote, now),
                            vote.getCreatedBy(),
                            names.get(vote.getCreatedBy()),
                            vote.getCreatedAt(),
                            vote.getVersion(),
                            options.stream()
                                    .map(option -> new VoteAdminOptionView(
                                            option.getId(),
                                            option.getLabel(),
                                            option.getImageObjectKey() == null
                                                    ? null : ossGateway.signedUrl(option.getImageObjectKey())))
                                    .toList());
                })
                .toList();
        return PageResponse.of(items, result.getTotal(), pageQuery.page(), pageQuery.pageSize());
    }

    /**
     * VOT-11 实名明细：任意状态可查；注销账号姓名返回「已注销」（04 §6）。
     */
    @Transactional(readOnly = true)
    public PageResponse<VoteBallotRow> ballots(Long voteId, long page, long pageSize) {
        PageQuery pageQuery = PageQuery.of(page, pageSize);
        AuthPrincipal principal = CurrentUser.principal();
        requireVote(principal.teamId(), voteId);
        Page<VoteBallotAggregateRow> result = selectionMapper.selectBallotAggregates(
                new Page<>(pageQuery.page(), pageQuery.pageSize()), voteId);
        List<VoteBallotAggregateRow> rows = result.getRecords();
        if (rows.isEmpty()) {
            return PageResponse.of(List.of(), result.getTotal(), pageQuery.page(), pageQuery.pageSize());
        }
        Map<Long, VoteOption> options = optionsByVote(voteId).stream()
                .collect(Collectors.toMap(VoteOption::getId, Function.identity()));
        Set<Long> userIds = rows.stream().map(VoteBallotAggregateRow::getUserId)
                .collect(Collectors.toSet());
        Map<Long, PlayerSnapshot> players = playerReadPort.findByUserIds(userIds).stream()
                .collect(Collectors.toMap(PlayerSnapshot::userId, Function.identity(), (left, right) -> left));
        Map<Long, UserAccountSnapshot> accounts = userAccountReadPort.findByIds(userIds);
        List<VoteBallotRow> items = rows.stream()
                .map(row -> toBallotRow(row, options, players.get(row.getUserId()),
                        accounts.get(row.getUserId())))
                .toList();
        return PageResponse.of(items, result.getTotal(), pageQuery.page(), pageQuery.pageSize());
    }

    public Vote requireVote(Long teamId, Long voteId) {
        Vote vote = voteMapper.selectOne(new LambdaQueryWrapper<Vote>()
                .eq(Vote::getId, voteId)
                .eq(Vote::getTeamId, teamId));
        if (vote == null) {
            throw VOTES.notFound();
        }
        return vote;
    }

    public List<VoteOption> optionsByVote(Long voteId) {
        return optionMapper.selectList(new LambdaQueryWrapper<VoteOption>()
                .eq(VoteOption::getVoteId, voteId)
                .orderByAsc(VoteOption::getSortNo)
                .orderByAsc(VoteOption::getId));
    }

    /** ballotState 派生（P-176）：有效行→已投；仅伪删除行→已撤；无行→未投。 */
    private static BallotState ballotState(Set<Long> balloted, Set<Long> everBalloted, Long voteId) {
        if (balloted.contains(voteId)) {
            return BallotState.VOTED;
        }
        return everBalloted.contains(voteId) ? BallotState.REVOKED : BallotState.NOT_VOTED;
    }

    private VoteBallotRow toBallotRow(VoteBallotAggregateRow row, Map<Long, VoteOption> options,
                                      PlayerSnapshot player, UserAccountSnapshot account) {
        List<Long> choiceIds = row.getOptionIds() == null || row.getOptionIds().isEmpty()
                ? List.of()
                : Arrays.stream(row.getOptionIds().split(",")).map(Long::valueOf).toList();
        List<String> labels = choiceIds.stream()
                .map(options::get)
                .filter(Objects::nonNull)
                .map(VoteOption::getLabel)
                .toList();
        boolean disabled = account != null && account.status() == UserAccountStatusCodes.DISABLED;
        String userName = disabled ? "已注销"
                : player != null ? player.name()
                : account != null ? account.phoneMasked() : null;
        return new VoteBallotRow(
                row.getUserId(),
                userName,
                disabled ? null : player == null ? null : player.jersey(),
                choiceIds,
                labels,
                row.getLastVotedAt());
    }

    private LambdaQueryWrapper<Vote> pageWrapper(Long teamId, VoteListQuery query, LocalDateTime now) {
        LambdaQueryWrapper<Vote> wrapper = new LambdaQueryWrapper<Vote>().eq(Vote::getTeamId, teamId);
        applyScopeFilter(wrapper, query.scope(), now);
        applyStatusFilter(wrapper, query.status(), now);
        applyDeadlineFilter(wrapper, query.month(), query.startDate(), query.endDate());
        if (query.scope() == 0) {
            wrapper.orderByAsc(Vote::getDeadlineAt).orderByAsc(Vote::getId);
        } else {
            wrapper.orderByDesc(Vote::getCreatedAt).orderByDesc(Vote::getId);
        }
        return wrapper;
    }

    /** scope：0-进行中（未过截止）；1-已结束含已取消，以及定时任务尚未落库但已过截止的进行中。 */
    private static void applyScopeFilter(LambdaQueryWrapper<Vote> wrapper, int scope,
                                         LocalDateTime now) {
        if (scope == 0) {
            wrapper.eq(Vote::getStatus, VoteStatus.ONGOING)
                    .gt(Vote::getDeadlineAt, now);
        } else if (scope == 1) {
            wrapper.and(nested -> nested
                    .ne(Vote::getStatus, VoteStatus.ONGOING)
                    .or(overdue -> overdue
                            .eq(Vote::getStatus, VoteStatus.ONGOING)
                            .le(Vote::getDeadlineAt, now)));
        }
    }

    /** P-178：状态按有效状态筛选，与 scope 取交集（读侧 closed 兜底同口径）。 */
    private static void applyStatusFilter(LambdaQueryWrapper<Vote> wrapper, Integer status,
                                          LocalDateTime now) {
        if (status == null) {
            return;
        }
        switch (VoteStatus.of(status)) {
            case ONGOING -> wrapper.eq(Vote::getStatus, VoteStatus.ONGOING)
                    .gt(Vote::getDeadlineAt, now);
            case CLOSED -> wrapper.and(nested -> nested
                    .eq(Vote::getStatus, VoteStatus.CLOSED)
                    .or(overdue -> overdue
                            .eq(Vote::getStatus, VoteStatus.ONGOING)
                            .le(Vote::getDeadlineAt, now)));
            case CANCELLED -> wrapper.eq(Vote::getStatus, VoteStatus.CANCELLED);
        }
    }

    /** P-178：月份与自定义时间按截止时间过滤；前端互斥，同时提供时按交集处理。 */
    private static void applyDeadlineFilter(LambdaQueryWrapper<Vote> wrapper, String month,
                                            String startDate, String endDate) {
        YearMonth monthRange = DateRanges.parseMonth(month);
        if (monthRange != null) {
            wrapper.ge(Vote::getDeadlineAt, monthRange.atDay(1).atStartOfDay())
                    .lt(Vote::getDeadlineAt, monthRange.plusMonths(1).atDay(1).atStartOfDay());
        }
        DateRanges.Range dateRange = DateRanges.parse(startDate, endDate);
        if (dateRange != null) {
            wrapper.ge(Vote::getDeadlineAt, dateRange.startAt())
                    .lt(Vote::getDeadlineAt, dateRange.endExclusiveAt());
        }
    }

    /**
     * 一页投票的批量聚合：选项、票数、已投与应投各一条 SQL；
     * 本人选票仅详情（withMyChoices）逐票读取，列表用 {@code selectBallotedVoteIds} 批量判定。
     */
    private Aggregation aggregate(List<Vote> votes, boolean withMyChoices, AuthPrincipal actor) {
        List<Long> ids = voteIds(votes);
        Aggregation agg = new Aggregation();
        for (VoteOption option : optionMapper.selectList(new LambdaQueryWrapper<VoteOption>()
                .in(VoteOption::getVoteId, ids)
                .orderByAsc(VoteOption::getVoteId)
                .orderByAsc(VoteOption::getSortNo)
                .orderByAsc(VoteOption::getId))) {
            agg.optionsByVote.computeIfAbsent(option.getVoteId(), k -> new ArrayList<>())
                    .add(option);
        }
        for (VoteOptionTallyRow row : selectionMapper.selectTally(ids)) {
            agg.tallyByVote.computeIfAbsent(row.getVoteId(), k -> new LinkedHashMap<>())
                    .put(row.getOptionId(), row.getVotes());
        }
        for (VoteVotedCountRow row : selectionMapper.selectVotedCounts(ids)) {
            agg.votedByVote.put(row.getVoteId(), row.getVotedCount());
        }
        if (withMyChoices) {
            for (Vote vote : votes) {
                agg.myChoices.put(vote.getId(), new HashSet<>(
                        selectionMapper.selectActiveOptionIds(vote.getId(), actor.userId())));
            }
        }
        agg.eligible = playerReadPort.countPublicRoster(actor.teamId());
        return agg;
    }

    private Map<Long, String> playerNames(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return playerReadPort.findByUserIds(userIds).stream()
                .collect(Collectors.toMap(PlayerSnapshot::userId, PlayerSnapshot::name,
                        (left, right) -> left));
    }

    private static List<Long> voteIds(List<Vote> votes) {
        return votes.stream().map(Vote::getId).toList();
    }

    private static BigDecimal share(int votes, int votedCount) {
        if (votedCount == 0) {
            return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(votes)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(votedCount), 1, RoundingMode.HALF_UP);
    }

    private static final class Aggregation {
        private final Map<Long, List<VoteOption>> optionsByVote = new LinkedHashMap<>();
        private final Map<Long, Map<Long, Integer>> tallyByVote = new LinkedHashMap<>();
        private final Map<Long, Integer> votedByVote = new LinkedHashMap<>();
        private final Map<Long, Set<Long>> myChoices = new LinkedHashMap<>();
        private int eligible;
    }
}
