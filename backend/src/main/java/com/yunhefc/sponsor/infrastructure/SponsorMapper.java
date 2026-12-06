package com.yunhefc.sponsor.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.sponsor.domain.Sponsor;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 赞助商 Mapper（SPA-01~07）。
 */
@Mapper
public interface SponsorMapper extends BaseMapper<Sponsor> {

    @Select("""
            SELECT id, team_id, name, tier, logo_object_key, description, sort_order,
                   created_by, updated_by, created_at, updated_at, is_deleted
            FROM sponsor
            WHERE id = #{id} AND team_id = #{teamId} AND is_deleted = 0
            FOR UPDATE
            """)
    Sponsor selectByIdForUpdate(@Param("id") Long id, @Param("teamId") Long teamId);

    /** 同等级行锁：上移/下移、创建取序号与改等级共用，保证组内顺序串行。 */
    @Select("""
            SELECT id, team_id, name, tier, logo_object_key, description, sort_order,
                   created_by, updated_by, created_at, updated_at, is_deleted
            FROM sponsor
            WHERE team_id = #{teamId} AND tier = #{tier} AND is_deleted = 0
            ORDER BY sort_order, id
            FOR UPDATE
            """)
    List<Sponsor> selectTierForUpdate(@Param("teamId") Long teamId, @Param("tier") int tier);

    @Select("""
            SELECT COALESCE(MAX(sort_order) + 1, 0)
            FROM sponsor
            WHERE team_id = #{teamId} AND tier = #{tier} AND is_deleted = 0
            """)
    int nextSortOrder(@Param("teamId") Long teamId, @Param("tier") int tier);

    @Select("""
            SELECT COUNT(*)
            FROM sponsor
            WHERE team_id = #{teamId} AND logo_object_key = #{logoObjectKey}
              AND is_deleted = 0 AND id <> #{excludeId}
            """)
    int countBoundLogo(@Param("teamId") Long teamId,
                       @Param("logoObjectKey") String logoObjectKey,
                       @Param("excludeId") Long excludeId);
}
