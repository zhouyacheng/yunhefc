package com.yunhefc.contracts.fixedgroup;

import java.util.List;
import java.util.Map;

/**
 * 比赛分组的侧别固定组映射端口（`match_grouping_fixed_group`，P-191）。
 *
 * <p>B06 生成仍由 M08 在单场事务内落球员级 A/B；本端口只负责侧别组映射的读写与清理。
 * side 取 0-A / 1-B。
 */
public interface FixedGroupMatchPort {

    /**
     * 某个分组的侧别固定组；无映射返回空 Map。
     */
    Map<Integer, List<FixedGroupRef>> findSides(Long teamId, Long groupingId);

    /**
     * 覆盖写入侧别映射：先物理删除该分组旧行，再批量插入。空列表的侧别不产生行。
     */
    void replaceSides(Long teamId, Long groupingId, Map<Integer, List<Long>> groupIdsBySide);

    /**
     * 物理删除某个分组的侧别映射；分组清除或比赛删除时调用。
     */
    void deleteSides(Long groupingId);
}
