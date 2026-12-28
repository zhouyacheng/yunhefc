package com.yunhefc.player.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.yunhefc.contracts.player.PlayerPublicSnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerRosterSnapshot;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.common.util.LikePattern;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.player.domain.Player;
import com.yunhefc.player.infrastructure.PlayerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class PlayerReadAdapter implements PlayerReadPort {

    private static final int ACTIVE = 1;

    private final PlayerMapper playerMapper;
    private final UserAccountReadPort userAccountReadPort;

    @Override
    public Optional<PlayerSnapshot> findById(Long playerId) {
        return Optional.ofNullable(playerMapper.selectById(playerId)).map(PlayerReadAdapter::toSnapshot);
    }

    @Override
    public Optional<PlayerSnapshot> findByUserId(Long userId) {
        return Optional.ofNullable(findEntityByUserId(playerMapper, userId)).map(PlayerReadAdapter::toSnapshot);
    }

    @Override
    public List<PlayerSnapshot> findByIds(Long teamId, Collection<Long> playerIds) {
        if (playerIds == null || playerIds.isEmpty()) {
            return List.of();
        }
        return playerMapper.selectList(new LambdaQueryWrapper<Player>()
                        .eq(Player::getTeamId, teamId)
                        .in(Player::getId, playerIds))
                .stream()
                .map(PlayerReadAdapter::toSnapshot)
                .toList();
    }

    @Override
    public List<PlayerSnapshot> findByUserIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        return playerMapper.selectList(new LambdaQueryWrapper<Player>()
                        .in(Player::getUserId, userIds))
                .stream()
                .map(PlayerReadAdapter::toSnapshot)
                .toList();
    }

    @Override
    public Map<Long, String> findNamesByUserIds(Long teamId, Collection<Long> userIds) {
        if (userIds == null) {
            return Collections.emptyMap();
        }
        Set<Long> ids = userIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> names = new LinkedHashMap<>();
        for (Player player : playerMapper.selectList(new LambdaQueryWrapper<Player>()
                .select(Player::getUserId, Player::getName)
                .eq(Player::getTeamId, teamId)
                .in(Player::getUserId, ids))) {
            String name = player.getName();
            if (name != null && !name.isBlank()) {
                names.putIfAbsent(player.getUserId(), name);
            }
        }
        return names;
    }

    @Override
    public List<Long> findUserIdsByNameContaining(Long teamId, String keyword) {
        return findPlayersByNameContaining(teamId, keyword, Player::getUserId).stream()
                .map(Player::getUserId)
                .distinct()
                .toList();
    }

    @Override
    public List<Long> findIdsByNameContaining(Long teamId, String keyword) {
        return findPlayersByNameContaining(teamId, keyword, Player::getId).stream()
                .map(Player::getId)
                .distinct()
                .toList();
    }

    private List<Player> findPlayersByNameContaining(Long teamId, String keyword,
                                                     SFunction<Player, ?> column) {
        return playerMapper.selectList(new LambdaQueryWrapper<Player>()
                .select(column)
                .eq(Player::getTeamId, teamId)
                .like(Player::getName, LikePattern.escape(keyword)));
    }

    @Override
    public List<PlayerPublicSnapshot> findPublicRoster(Long teamId) {
        List<Player> players = playerMapper.selectList(new LambdaQueryWrapper<Player>()
                .eq(Player::getTeamId, teamId)
                .eq(Player::getType, PlayerType.PLAYER));
        if (players.isEmpty()) {
            return List.of();
        }
        Set<Long> activeUserIds = userAccountReadPort.findUserIds(ACTIVE, null);
        return players.stream()
                .filter(player -> activeUserIds.contains(player.getUserId()))
                .map(this::toPublicSnapshot)
                .toList();
    }

    @Override
    public List<PlayerRosterSnapshot> findActiveRoster(Long teamId) {
        List<Player> players = playerMapper.selectList(new LambdaQueryWrapper<Player>()
                .eq(Player::getTeamId, teamId)
                .eq(Player::getType, PlayerType.PLAYER));
        if (players.isEmpty()) {
            return List.of();
        }
        Set<Long> activeUserIds = userAccountReadPort.findUserIds(ACTIVE, null);
        return players.stream()
                .filter(player -> activeUserIds.contains(player.getUserId()))
                .map(player -> new PlayerRosterSnapshot(
                        player.getId(),
                        player.getSkill(),
                        player.getPosition().code(),
                        Position.codeOrNull(player.getSecondaryPosition()),
                        Position.codeOrNull(player.getThirdPosition()),
                        player.getCreatedAt()))
                .toList();
    }

    /** 口径同 findPublicRoster；只计数不构造快照（VOT 应投聚合）。 */
    @Override
    public int countActiveFormal(Long teamId) {
        return countActiveByType(teamId, PlayerType.PLAYER);
    }

    @Override
    public int countActiveGuests(Long teamId) {
        return countActiveByType(teamId, PlayerType.GUEST);
    }

    private int countActiveByType(Long teamId, PlayerType type) {
        List<Long> userIds = playerMapper.selectList(new LambdaQueryWrapper<Player>()
                        .select(Player::getUserId)
                        .eq(Player::getTeamId, teamId)
                        .eq(Player::getType, type))
                .stream()
                .map(Player::getUserId)
                .toList();
        if (userIds.isEmpty()) {
            return 0;
        }
        Set<Long> activeUserIds = userAccountReadPort.findUserIds(ACTIVE, null);
        return (int) userIds.stream().filter(activeUserIds::contains).count();
    }

    static Player findEntityByUserId(PlayerMapper playerMapper, Long userId) {
        return playerMapper.selectOne(new LambdaQueryWrapper<Player>()
                .eq(Player::getUserId, userId)
                .last("LIMIT 1"));
    }

    static PlayerSnapshot toSnapshot(Player player) {
        return new PlayerSnapshot(
                player.getId(),
                player.getTeamId(),
                player.getUserId(),
                player.getName(),
                player.getJersey(),
                player.getType().code(),
                player.getPosition().code(),
                player.getSkill(),
                player.getAvatarUrl(),
                Position.codeOrNull(player.getSecondaryPosition()),
                Position.codeOrNull(player.getThirdPosition()),
                player.getRemark());
    }

    private PlayerPublicSnapshot toPublicSnapshot(Player player) {
        return new PlayerPublicSnapshot(
                player.getId(),
                player.getName(),
                player.getJersey(),
                player.getPosition().code(),
                Position.codeOrNull(player.getSecondaryPosition()),
                Position.codeOrNull(player.getThirdPosition()),
                player.getRegion(),
                player.getRemark(),
                player.getAvatarUrl(),
                player.getSkill(),
                player.getType().code());
    }
}
