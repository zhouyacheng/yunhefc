package com.yunhefc.contracts.player;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface PlayerReadPort {

    Optional<PlayerSnapshot> findById(Long playerId);

    Optional<PlayerSnapshot> findByUserId(Long userId);

    /**
     * 按球队批量读取球员；不属于该球队或不存在的 ID 不返回。
     */
    List<PlayerSnapshot> findByIds(Long teamId, Collection<Long> playerIds);

    List<PlayerSnapshot> findByUserIds(Collection<Long> userIds);

    /**
     * 在指定球队内按用户 ID 批量读取球员档案姓名；空值/缺失的用户 ID 忽略。
     */
    Map<Long, String> findNamesByUserIds(Long teamId, Collection<Long> userIds);

    /**
     * 在指定球队内按用户 ID 读取球员档案姓名；空值或无档案返回空。
     */
    default Optional<String> findNameByUserId(Long teamId, Long userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(findNamesByUserIds(teamId, List.of(userId)).get(userId));
    }

    /**
     * 在指定球队内按姓名模糊匹配读取用户 ID；关键词按字面量匹配。
     */
    List<Long> findUserIdsByNameContaining(Long teamId, String keyword);

    /**
     * 在指定球队内按姓名模糊匹配读取球员 ID；关键词按字面量匹配。
     */
    List<Long> findIdsByNameContaining(Long teamId, String keyword);

    /**
     * 球队页公开名单：正式球员且账号 ACTIVE。
     */
    List<PlayerPublicSnapshot> findPublicRoster(Long teamId);

    /**
     * 公开名单计数（VOT 应投口径）：口径同 {@link #findPublicRoster}，不构造快照。
     */
    int countPublicRoster(Long teamId);

    /**
     * 季度固定小组的在册名单：正式且账号 ACTIVE；建档时间用于机动池动态补入（P-195）。
     */
    List<PlayerRosterSnapshot> findActiveRoster(Long teamId);
}
