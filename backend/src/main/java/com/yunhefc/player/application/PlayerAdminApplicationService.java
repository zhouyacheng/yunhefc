package com.yunhefc.player.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.api.PageQuery;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.contracts.security.UserAccountSnapshot;
import com.yunhefc.contracts.security.UserAccountStatusCodes;
import com.yunhefc.infra.storage.ImageUrlSigner;
import com.yunhefc.infra.storage.ImageStore;
import com.yunhefc.player.domain.AvatarObjectKey;
import com.yunhefc.player.domain.JerseyNumber;
import com.yunhefc.player.domain.Player;
import com.yunhefc.player.domain.PlayerPositions;
import com.yunhefc.player.dto.PlayerDtos.PlayerAdminQuery;
import com.yunhefc.player.dto.PlayerDtos.PlayerAdminView;
import com.yunhefc.player.dto.PlayerDtos.PlayerUpdateRequest;
import com.yunhefc.player.dto.PatchJersey;
import com.yunhefc.player.infrastructure.PlayerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PlayerAdminApplicationService {

    private static final BigDecimal MIN_SKILL = new BigDecimal("1.00");
    private static final BigDecimal MAX_SKILL = new BigDecimal("5.00");
    private static final BigDecimal HALF_STAR = new BigDecimal("0.50");
    private static final int MAX_SKILL_LEVEL = 9;
    private static final String DEFAULT_SORT = "default";
    private static final int GROUP_PENDING = 0;
    private static final int GROUP_FORMAL = 1;
    private static final int GROUP_GUEST = 2;
    private static final int GROUP_INACTIVE = 3;
    private static final Comparator<Player> JERSEY_THEN_ID = Comparator
            .comparing(Player::getJersey, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Player::getId);
    private static final Set<String> SORT_FIELDS = Set.of(
            "jersey", "skill", "position", "region", "type", "status", "admin");

    private final PlayerMapper playerMapper;
    private final UserAccountReadPort userAccountReadPort;
    private final AuditRecorder auditRecorder;
    private final ImageUrlSigner imageUrlSigner;

    @Transactional(readOnly = true)
    public PageResponse<PlayerAdminView> list(PlayerAdminQuery query) {
        Long teamId = CurrentUser.principal().teamId();
        PageQuery page = PageQuery.of(query.page(), query.pageSize());
        String name = normalize(query.name());
        String region = normalize(query.region());
        validateLength(name, 32, "姓名");
        validateLength(region, 64, "地区");
        PlayerType type = playerType(query.type());
        Position position = position(query.position());
        validateStatus(query.status());
        validateSkillLevel(query.skillLevel());

        Set<Long> userIds = null;
        if (query.status() != null || query.admin() != null) {
            userIds = userAccountReadPort.findUserIds(query.status(), query.admin());
        }

        String sort = normalizeSort(query.sort());
        boolean accountSort = isAccountSort(sort);

        LambdaQueryWrapper<Player> wrapper = new LambdaQueryWrapper<Player>()
                .eq(Player::getTeamId, teamId)
                .like(name != null, Player::getName, name)
                .like(region != null, Player::getRegion, region)
                .eq(type != null, Player::getType, type)
                .eq(position != null, Player::getPosition, position)
                .in(userIds != null, Player::getUserId, userIds);
        applySkillLevel(wrapper, query.skillLevel());
        if (!accountSort) {
            applyDbSort(wrapper, sort);
        }
        if (userIds != null && userIds.isEmpty()) {
            return PageResponse.of(List.of(), 0, page.page(), page.pageSize());
        }
        if (accountSort) {
            return listByAccountSort(wrapper, sort, page);
        }

        Page<Player> result = playerMapper.selectPage(new Page<>(page.page(), page.pageSize()), wrapper);
        Map<Long, UserAccountSnapshot> accounts = userAccountReadPort.findByIds(
                result.getRecords().stream().map(Player::getUserId).toList());
        List<PlayerAdminView> items = result.getRecords().stream()
                .map(player -> toView(player, accounts.get(player.getUserId())))
                .toList();
        return PageResponse.of(items, result.getTotal(), page.page(), page.pageSize());
    }

    /**
     * 账号生命周期编排在审核事务内组装响应；teamId 由调用方传入，避免依赖调用方安全上下文。
     */
    @Transactional(readOnly = true)
    public PlayerAdminView adminView(Long teamId, Long playerId) {
        Player player = requirePlayer(teamId, playerId);
        return toView(player, userAccountReadPort.find(player.getUserId()).orElse(null));
    }

    @Transactional
    public PlayerAdminView update(Long playerId, PlayerUpdateRequest request) {
        Long teamId = CurrentUser.principal().teamId();
        Player player = requirePlayer(teamId, playerId);

        String name = normalizeName(request.name());
        boolean regionProvided = request.region() != null;
        String region = regionProvided ? normalize(request.region()) : null;
        boolean remarkProvided = request.remark() != null;
        String remark = remarkProvided ? normalize(request.remark()) : null;
        boolean avatarProvided = request.avatarUrl() != null;
        String avatarUrl = avatarProvided
                ? AvatarObjectKey.normalize(request.avatarUrl(), PlayerAdminApplicationService::issuedAvatarKey)
                : null;
        Position newPosition = position(request.position());
        Position effectivePosition = newPosition == null ? player.getPosition() : newPosition;
        PatchJersey jerseyPatch = request.jersey();
        boolean jerseyProvided = jerseyPatch != null;
        Integer jersey = jerseyProvided ? jerseyPatch.value() : null;
        JerseyNumber.validate(jersey);
        validateSkill(request.skill());

        PlayerPositions.OptionalPosition secondary = request.secondaryPosition() == null
                ? PlayerPositions.OptionalPosition.absent()
                : PlayerPositions.OptionalPosition.of(
                        parsePosition(request.secondaryPosition().value(), "第二位置"));
        PlayerPositions.OptionalPosition third = request.thirdPosition() == null
                ? PlayerPositions.OptionalPosition.absent()
                : PlayerPositions.OptionalPosition.of(
                        parsePosition(request.thirdPosition().value(), "第三位置"));
        boolean positionsTouched = newPosition != null || secondary.provided() || third.provided();
        PlayerPositions.Resolved positions = positionsTouched
                ? PlayerPositions.resolve(effectivePosition, secondary, third,
                        player.getSecondaryPosition(), player.getThirdPosition())
                : new PlayerPositions.Resolved(player.getSecondaryPosition(), player.getThirdPosition());

        if (jersey != null && player.getType() == PlayerType.PLAYER) {
            requireJerseyAvailable(teamId, playerId, jersey);
        }

        boolean anyChange = name != null || jerseyProvided || regionProvided || remarkProvided
                || newPosition != null || positionsTouched || request.skill() != null || avatarProvided;
        if (!anyChange) {
            return toView(player, userAccountReadPort.find(player.getUserId()).orElse(null));
        }

        LambdaUpdateWrapper<Player> update = new LambdaUpdateWrapper<Player>()
                .eq(Player::getId, playerId)
                .eq(Player::getTeamId, teamId)
                .set(name != null, Player::getName, name)
                .set(jerseyProvided, Player::getJersey, jersey)
                .set(newPosition != null, Player::getPosition, newPosition)
                .set(positionsTouched, Player::getSecondaryPosition, positions.secondary())
                .set(positionsTouched, Player::getThirdPosition, positions.third())
                .set(regionProvided, Player::getRegion, region)
                .set(remarkProvided, Player::getRemark, remark)
                .set(avatarProvided, Player::getAvatarUrl, avatarUrl)
                .set(request.skill() != null, Player::getSkill, request.skill());
        try {
            playerMapper.update(null, update);
        } catch (DuplicateKeyException ex) {
            throw PlayerWriteConflict.translate(ex, teamId, playerId);
        }

        Player updated = playerMapper.selectById(playerId);
        if (updated == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "球员档案不存在");
        }
        auditRecorder.recordCurrent("PLAYER_UPDATE", "PLAYER", playerId, snapshot(player), snapshot(updated));
        return toView(updated, userAccountReadPort.find(updated.getUserId()).orElse(null));
    }

    /** 头像对象键：avatar/{uploaderUserId}/{ULID}.{ext}；布局判定在 ImageStore，不校验 owner。 */
    private static boolean issuedAvatarKey(String objectKey) {
        return ImageStore.issuedUnder(objectKey, AvatarUploadApplicationService.AVATAR_IMAGE_POLICY);
    }

    private Player requirePlayer(Long teamId, Long playerId) {
        Player player = playerMapper.selectOne(new LambdaQueryWrapper<Player>()
                .eq(Player::getId, playerId)
                .eq(Player::getTeamId, teamId));
        if (player == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "球员档案不存在");
        }
        return player;
    }

    private void requireJerseyAvailable(Long teamId, Long playerId, Integer jersey) {
        Long count = playerMapper.selectCount(new LambdaQueryWrapper<Player>()
                .eq(Player::getTeamId, teamId)
                .eq(Player::getType, PlayerType.PLAYER)
                .eq(Player::getJersey, jersey)
                .ne(Player::getId, playerId));
        if (count > 0) {
            throw new BusinessException(ErrorCode.DUPLICATE_JERSEY);
        }
    }

    private PlayerAdminView toView(Player player, UserAccountSnapshot account) {
        Position secondary = player.getSecondaryPosition();
        Position third = player.getThirdPosition();
        return new PlayerAdminView(
                player.getId(),
                player.getName(),
                player.getJersey(),
                player.getPosition().code(),
                player.getPosition().label(),
                Position.codeOrNull(secondary),
                Position.labelOrNull(secondary),
                Position.codeOrNull(third),
                Position.labelOrNull(third),
                player.getRegion(),
                player.getRemark(),
                imageUrlSigner.signAvatar(player.getAvatarUrl()),
                player.getSkill(),
                player.getType().code(),
                player.getType().label(),
                account == null ? null : account.userId(),
                account == null ? null : account.phoneMasked(),
                account == null ? null : account.status(),
                account == null ? null : account.statusLabel(),
                account != null && account.admin(),
                account == null ? Set.of() : account.roles(),
                account == null ? null : account.createdAt(),
                account != null && account.wechatBound());
    }

    private Map<String, Object> snapshot(Player player) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", player.getName());
        values.put("jersey", player.getJersey());
        values.put("type", player.getType().code());
        values.put("position", player.getPosition().code());
        values.put("secondaryPosition", Position.codeOrNull(player.getSecondaryPosition()));
        values.put("thirdPosition", Position.codeOrNull(player.getThirdPosition()));
        values.put("region", player.getRegion());
        values.put("remark", player.getRemark());
        values.put("avatarUrl", player.getAvatarUrl());
        values.put("skill", player.getSkill());
        return values;
    }

    private static Position parsePosition(Integer code, String field) {
        if (code == null) {
            return null;
        }
        if (code < 0 || code > 3) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, field + "必须为 0–3");
        }
        return Position.of(code);
    }

    /**
     * 默认排序（状态分组）、状态与管理员不是 player 列：排序在应用层完成，避免为单队小数据量引入联表排序。
     */
    private PageResponse<PlayerAdminView> listByAccountSort(LambdaQueryWrapper<Player> wrapper,
                                                            String sort, PageQuery page) {
        List<Player> players = playerMapper.selectList(wrapper);
        Map<Long, UserAccountSnapshot> accounts = userAccountReadPort.findByIds(
                players.stream().map(Player::getUserId).toList());
        List<Player> sorted = players.stream()
                .sorted(accountComparator(sort, accounts))
                .toList();
        long total = sorted.size();
        long offset = (page.page() - 1) * page.pageSize();
        int from = (int) Math.min(offset, total);
        int to = (int) Math.min(offset + page.pageSize(), total);
        List<PlayerAdminView> items = sorted.subList(from, to).stream()
                .map(player -> toView(player, accounts.get(player.getUserId())))
                .toList();
        return PageResponse.of(items, total, page.page(), page.pageSize());
    }

    private Comparator<Player> accountComparator(String sort,
                                                  Map<Long, UserAccountSnapshot> accounts) {
        if (DEFAULT_SORT.equals(sort)) {
            return Comparator.comparingInt(
                            (Player player) -> defaultGroupRank(player, accounts.get(player.getUserId())))
                    .thenComparing(JERSEY_THEN_ID);
        }
        boolean desc = sort.endsWith(":desc");
        Comparator<Player> primary;
        if (sort.startsWith("status:")) {
            Comparator<Integer> order = desc ? Comparator.reverseOrder() : Comparator.naturalOrder();
            primary = Comparator.comparing(
                    (Player player) -> accountStatus(accounts.get(player.getUserId())),
                    Comparator.nullsLast(order));
        } else {
            Comparator<Boolean> order = desc ? Comparator.reverseOrder() : Comparator.naturalOrder();
            primary = Comparator.comparing(
                    (Player player) -> accountAdmin(accounts.get(player.getUserId())),
                    Comparator.nullsLast(order));
        }
        return primary.thenComparing(JERSEY_THEN_ID);
    }

    /** 默认分组：待审核（不论类型）→ 正式 → 外挂 → 已注销/无账号。 */
    private static int defaultGroupRank(Player player, UserAccountSnapshot account) {
        Integer status = accountStatus(account);
        if (status != null && status == UserAccountStatusCodes.PENDING) {
            return GROUP_PENDING;
        }
        if (status != null && status == UserAccountStatusCodes.ACTIVE) {
            return player.getType() == PlayerType.PLAYER ? GROUP_FORMAL : GROUP_GUEST;
        }
        return GROUP_INACTIVE;
    }

    private static Integer accountStatus(UserAccountSnapshot account) {
        return account == null ? null : account.status();
    }

    private static Boolean accountAdmin(UserAccountSnapshot account) {
        return account != null && account.admin();
    }

    private String normalizeSort(String sort) {
        String value = sort == null || sort.isBlank() ? DEFAULT_SORT : sort.trim();
        if (DEFAULT_SORT.equals(value)) {
            return DEFAULT_SORT;
        }
        int colon = value.indexOf(':');
        if (colon <= 0 || colon == value.length() - 1) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "排序参数不合法");
        }
        String field = value.substring(0, colon);
        String direction = value.substring(colon + 1);
        if (!SORT_FIELDS.contains(field) || !("asc".equals(direction) || "desc".equals(direction))) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "排序参数不合法");
        }
        return field + ":" + direction;
    }

    private static boolean isAccountSort(String sort) {
        return DEFAULT_SORT.equals(sort) || sort.startsWith("status:") || sort.startsWith("admin:");
    }

    private void applyDbSort(LambdaQueryWrapper<Player> wrapper, String sort) {
        switch (sort) {
            case "jersey:asc" -> wrapper.orderByAsc(Player::getJersey);
            case "jersey:desc" -> wrapper.orderByDesc(Player::getJersey);
            case "skill:asc" -> wrapper.orderByAsc(Player::getSkill);
            case "skill:desc" -> wrapper.orderByDesc(Player::getSkill);
            case "position:asc" -> wrapper.orderByAsc(Player::getPosition);
            case "position:desc" -> wrapper.orderByDesc(Player::getPosition);
            case "region:asc" -> wrapper.orderByAsc(Player::getRegion);
            case "region:desc" -> wrapper.orderByDesc(Player::getRegion);
            case "type:asc" -> wrapper.orderByAsc(Player::getType);
            case "type:desc" -> wrapper.orderByDesc(Player::getType);
            default -> throw new BusinessException(ErrorCode.VALIDATION_FAILED, "排序参数不合法");
        }
        wrapper.orderByAsc(Player::getId);
    }

    private PlayerType playerType(Integer code) {
        if (code == null) {
            return null;
        }
        try {
            return PlayerType.of(code);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "球员类型不合法");
        }
    }

    private Position position(Integer code) {
        if (code == null) {
            return null;
        }
        try {
            return Position.of(code);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "位置不合法");
        }
    }

    private void validateStatus(Integer status) {
        if (status != null && (status < 0 || status > 2)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "账号状态不合法");
        }
    }

    private void validateSkillLevel(Integer skillLevel) {
        if (skillLevel != null && (skillLevel < 1 || skillLevel > MAX_SKILL_LEVEL)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "星级档位必须为 1–9");
        }
    }

    /**
     * 半星档筛选：第 1–8 档匹配 [下界, 下界 + 0.50)，第 9 档只匹配 5.00。
     */
    private void applySkillLevel(LambdaQueryWrapper<Player> wrapper, Integer skillLevel) {
        if (skillLevel == null) {
            return;
        }
        if (skillLevel == MAX_SKILL_LEVEL) {
            wrapper.ge(Player::getSkill, MAX_SKILL).le(Player::getSkill, MAX_SKILL);
            return;
        }
        BigDecimal lower = MIN_SKILL.add(HALF_STAR.multiply(BigDecimal.valueOf(skillLevel - 1L)));
        wrapper.ge(Player::getSkill, lower).lt(Player::getSkill, lower.add(HALF_STAR));
    }

    private void validateSkill(BigDecimal skill) {
        if (skill == null) {
            return;
        }
        if (skill.compareTo(MIN_SKILL) < 0 || skill.compareTo(MAX_SKILL) > 0
                || skill.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "星级必须为 1.00–5.00，最多两位小数");
        }
    }

    private void validateLength(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, field + "长度不能超过 " + max);
        }
    }

    private String normalizeName(String name) {
        if (name == null) {
            return null;
        }
        String stripped = name.strip();
        if (stripped.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "姓名不能为空");
        }
        return stripped;
    }

    private String normalize(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isBlank() ? null : stripped;
    }
}
