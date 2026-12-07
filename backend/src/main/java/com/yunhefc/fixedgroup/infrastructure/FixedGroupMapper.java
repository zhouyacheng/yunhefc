package com.yunhefc.fixedgroup.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.fixedgroup.domain.FixedGroup;
import org.apache.ibatis.annotations.Mapper;

/**
 * 季度固定组 Mapper。
 */
@Mapper
public interface FixedGroupMapper extends BaseMapper<FixedGroup> {
}
