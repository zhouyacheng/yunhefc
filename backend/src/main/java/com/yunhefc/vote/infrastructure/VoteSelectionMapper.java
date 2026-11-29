package com.yunhefc.vote.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.vote.domain.VoteSelection;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface VoteSelectionMapper extends BaseMapper<VoteSelection> {
}
