package com.yunhefc.auth.infrastructure;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.auth.domain.AppRole;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AppRoleMapper extends BaseMapper<AppRole> {

    default AppRole findByTeamAndCode(Long teamId, String code) {
        return selectOne(new LambdaQueryWrapper<AppRole>()
                .eq(AppRole::getTeamId, teamId)
                .eq(AppRole::getCode, code));
    }
}
