package com.yunhefc.vote.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.vote.domain.VoteSelection;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface VoteSelectionMapper extends BaseMapper<VoteSelection> {

    /**
     * 整批替换（插入或恢复行复用）：UK(vote_id,option_id,user_id) 冲突时把伪删除行翻回有效。
     */
    int upsertSelections(@Param("voteId") Long voteId, @Param("userId") Long userId,
                         @Param("optionIds") Collection<Long> optionIds);

    /**
     * 整批替换的第二步：不在目标集的行置伪删除；optionIds 为空等价撤票。
     */
    int deactivateExcluding(@Param("voteId") Long voteId, @Param("userId") Long userId,
                            @Param("optionIds") Collection<Long> optionIds);

    /** 批量票数聚合（无 N+1）：按 (vote_id, option_id) 分组的有效行数。 */
    List<VoteOptionTallyRow> selectTally(@Param("voteIds") Collection<Long> voteIds);

    /** 批量已投聚合：有效行按 user_id 去重计数（04 §5.39）。 */
    List<VoteVotedCountRow> selectVotedCounts(@Param("voteIds") Collection<Long> voteIds);

    /** 列表「本人是否已投」批量判定。 */
    List<Long> selectBallotedVoteIds(@Param("userId") Long userId,
                                     @Param("voteIds") Collection<Long> voteIds);

    /** 列表 ballotState 派生用：本人留下过任何选票行（含伪删除）的投票 ID 集合。 */
    List<Long> selectAnyBallotedVoteIds(@Param("userId") Long userId,
                                        @Param("voteIds") Collection<Long> voteIds);

    List<Long> selectActiveOptionIds(@Param("voteId") Long voteId, @Param("userId") Long userId);

    /** VOT-11 实名明细分页：按投票人去重聚合，默认最近投票时间倒序。 */
    Page<VoteBallotAggregateRow> selectBallotAggregates(Page<VoteBallotAggregateRow> page,
                                                        @Param("voteId") Long voteId);
}
