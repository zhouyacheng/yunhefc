package com.yunhefc.player.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.player.domain.Player;
import com.yunhefc.player.domain.PlayerPositions;
import com.yunhefc.player.infrastructure.PlayerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 注册建档与转正编排中供 auth 调用的球员档案写入口。
 */
@Service
@RequiredArgsConstructor
public class PlayerProfileApplicationService {

    private static final BigDecimal DEFAULT_SKILL = new BigDecimal("3.00");

    private final PlayerMapper playerMapper;

    /**
     * 注册与管理员手动新建共用的建档入口；球员字段校验与位置层级由球员域统一执行。
     */
    @Transactional
    public PlayerSnapshot createProfile(Long teamId, Long userId, PlayerProfileDraft draft) {
        ResolvedProfile profile = resolveProfile(draft);
        Player player = new Player();
        player.setTeamId(teamId);
        player.setUserId(userId);
        applyProfile(player, draft.type(), draft.position(), draft.jersey(), profile);
        try {
            playerMapper.insert(player);
        } catch (DuplicateKeyException ex) {
            throw PlayerWriteConflict.translate(ex, teamId, userId);
        }
        return PlayerReadAdapter.toSnapshot(player);
    }

    /**
     * 注销后重新入队：复用原球员行，按本次入队输入重置档案并清空头像（P-233）。
     */
    @Transactional
    public PlayerSnapshot reactivateProfile(Long teamId, Long userId, PlayerProfileDraft draft) {
        ResolvedProfile profile = resolveProfile(draft);
        Player player = PlayerReadAdapter.findEntityByUserId(playerMapper, userId);
        if (player == null || !player.getTeamId().equals(teamId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "球员档案不存在");
        }
        LambdaUpdateWrapper<Player> update = new LambdaUpdateWrapper<Player>()
                .eq(Player::getId, player.getId())
                .set(Player::getName, profile.name())
                .set(Player::getType, draft.type())
                .set(Player::getPosition, draft.position())
                .set(Player::getJersey, draft.jersey())
                .set(Player::getSecondaryPosition, profile.positions().secondary())
                .set(Player::getThirdPosition, profile.positions().third())
                .set(Player::getRegion, profile.region())
                .set(Player::getRemark, profile.remark())
                .set(Player::getAvatarUrl, null)
                .set(Player::getSkill, profile.skill());
        try {
            playerMapper.update(null, update);
        } catch (DuplicateKeyException ex) {
            throw PlayerWriteConflict.translate(ex, teamId, userId);
        }
        return PlayerReadAdapter.toSnapshot(playerMapper.selectById(player.getId()));
    }

    private ResolvedProfile resolveProfile(PlayerProfileDraft draft) {
        String name = normalizeRequired(draft.name(), "姓名");
        String region = normalize(draft.region());
        String remark = normalize(draft.remark());
        BigDecimal skill = draft.skill() == null ? DEFAULT_SKILL : draft.skill();
        validateSkillScale(skill);
        PlayerPositions.Resolved positions = PlayerPositions.resolve(draft.position(),
                PlayerPositions.OptionalPosition.of(draft.secondaryPosition()),
                PlayerPositions.OptionalPosition.of(draft.thirdPosition()), null, null);
        return new ResolvedProfile(name, region, remark, skill, positions);
    }

    private static void applyProfile(Player player, PlayerType type, Position position, Integer jersey,
                                     ResolvedProfile profile) {
        player.setName(profile.name());
        player.setType(type);
        player.setPosition(position);
        player.setJersey(jersey);
        player.setSecondaryPosition(profile.positions().secondary());
        player.setThirdPosition(profile.positions().third());
        player.setRegion(profile.region());
        player.setRemark(profile.remark());
        player.setSkill(profile.skill());
    }

    private record ResolvedProfile(String name, String region, String remark, BigDecimal skill,
                                   PlayerPositions.Resolved positions) {
    }

    public void promoteToFormal(Long userId) {
        Player player = PlayerReadAdapter.findEntityByUserId(playerMapper, userId);
        if (player == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "球员档案不存在");
        }
        if (player.getType() == PlayerType.PLAYER) {
            return;
        }
        promote(player, null);
    }

    /**
     * PLR-08 转正：锁定球员行后更新类型与可选号码；已正式返回空，由调用方保持幂等。
     */
    @Transactional
    public Optional<PlayerSnapshot> convertToFormal(Long teamId, Long playerId, Integer jersey) {
        Player player = playerMapper.selectOne(new LambdaQueryWrapper<Player>()
                .eq(Player::getId, playerId)
                .eq(Player::getTeamId, teamId)
                .last("FOR UPDATE"));
        if (player == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "球员档案不存在");
        }
        if (player.getType() == PlayerType.PLAYER) {
            return Optional.empty();
        }
        promote(player, jersey);
        return Optional.of(PlayerReadAdapter.toSnapshot(player));
    }

    private String normalizeRequired(String value, String field) {
        String normalized = normalize(value);
        if (normalized == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, field + "不能为空");
        }
        return normalized;
    }

    private String normalize(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isBlank() ? null : stripped;
    }

    private void validateSkillScale(BigDecimal skill) {
        if (skill.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "星级最多两位小数");
        }
    }

    private void promote(Player player, Integer jersey) {
        try {
            playerMapper.update(null, new LambdaUpdateWrapper<Player>()
                    .eq(Player::getId, player.getId())
                    .eq(Player::getType, PlayerType.GUEST)
                    .set(Player::getType, PlayerType.PLAYER)
                    .set(jersey != null, Player::getJersey, jersey));
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.DUPLICATE_JERSEY);
        }
        player.setType(PlayerType.PLAYER);
        if (jersey != null) {
            player.setJersey(jersey);
        }
    }
}
