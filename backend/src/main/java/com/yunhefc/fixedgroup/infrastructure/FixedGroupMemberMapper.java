package com.yunhefc.fixedgroup.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;
import org.apache.ibatis.annotations.Mapper;

/**
 * 季度固定小组成员 Mapper。
 */
@Mapper
public interface FixedGroupMemberMapper extends BaseMapper<FixedGroupMember> {
}
