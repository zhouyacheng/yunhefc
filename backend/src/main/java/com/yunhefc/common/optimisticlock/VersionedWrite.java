package com.yunhefc.common.optimisticlock;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 乐观锁写协议单源（架构票 05）。
 *
 * <p>协议形状：锁行 → 锁内状态判定 → 锁内版本比对 → 条件更新（eq version + set version+1）
 * → 0 行重锁判别（行消失 ⇒ 404；状态仍不满足 ⇒ 域错误；否则 ⇒ 40901 + currentVersion）。
 *
 * <p>锁纪律由调用形状保证：状态判定与版本比对的入口（{@link #locked}）只接受行对象——
 * 行对象必须来自本域 {@code FOR UPDATE} 重读，「先锁后判」不再是注释约定。
 * 40901 载荷键、句式与各更新点的 version+1 子句只住本类；域只提供实体名词与版本抽取函数。
 *
 * <p>错误优先级保持各域既有行为：行缺失 404 最先；锁内 guard 先于版本比对；
 * 0 行尾的 conflictRecheck（如状态机复检）先于 40901。
 */
public final class VersionedWrite<T> {

    private final String entityLabel;
    private final Function<T, Integer> versionOf;

    private VersionedWrite(String entityLabel, Function<T, Integer> versionOf) {
        this.entityLabel = entityLabel;
        this.versionOf = versionOf;
    }

    /** entityLabel：文案实体名词（如「投票」）；versionOf：从锁内行读当前版本。 */
    public static <T> VersionedWrite<T> of(String entityLabel, Function<T, Integer> versionOf) {
        return new VersionedWrite<>(entityLabel, versionOf);
    }

    /** 锁内前奏（无状态判定）：null ⇒ 404；版本不符（含请求缺版本）⇒ 40901。 */
    public T locked(T row, Integer expectedVersion) {
        return locked(row, expectedVersion, r -> {
        });
    }

    /** 锁内前奏 + 锁内状态判定：guard 先于版本比对，返回锁内行供域继续编排。 */
    public T locked(T row, Integer expectedVersion, Consumer<T> inLockGuard) {
        if (row == null) {
            throw notFound();
        }
        inLockGuard.accept(row);
        requireVersion(expectedVersion, versionOf.apply(row));
        return row;
    }

    /** 更新尾（域需要权威行）：锁内重读；0 行 ⇒ 先 recheck 再 40901 + currentVersion。 */
    public T afterUpdate(int updated, Supplier<T> reload, Consumer<T> conflictRecheck) {
        T current = reload.get();
        if (current == null) {
            throw notFound();
        }
        if (updated == 0) {
            conflictRecheck.accept(current);
            throw conflict(versionOf.apply(current));
        }
        return current;
    }

    /** 更新尾（域需要权威行、无状态复检）。 */
    public T afterUpdate(int updated, Supplier<T> reload) {
        return afterUpdate(updated, reload, r -> {
        });
    }

    /** 更新尾（域不需要重读行，如按内存实体继续装配）：成功路径不重读；0 行重读判别后必抛。 */
    public void requireUpdated(int updated, Supplier<T> reload) {
        if (updated == 0) {
            afterUpdate(0, reload);
        }
    }

    /** 版本住在非锁内行对象上（如事件行挂比赛行锁）时的独立判定。 */
    public void requireVersion(Integer expectedVersion, T row) {
        requireVersion(expectedVersion, versionOf.apply(row));
    }

    /** 域已自行算出版本号（如阵容行可能尚不存在）时的独立判定。 */
    public void requireVersion(int expectedVersion, int currentVersion) {
        if (expectedVersion != currentVersion) {
            throw conflict(currentVersion);
        }
    }

    /** 404「{@code <名词>不存在}」——写协议内行缺失文案的唯一出处。 */
    public BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, entityLabel + "不存在");
    }

    /** 40901 契约唯一住所：句式 + currentVersion payload。 */
    public BusinessException conflict(int currentVersion) {
        return new BusinessException(ErrorCode.VERSION_CONFLICT,
                entityLabel + "已被他人修改，请刷新后重试",
                Map.of("currentVersion", currentVersion));
    }

    /**
     * 条件更新前奏：eq(version, expected) + set(version, expected+1) 成对固定，杜绝漏条款；
     * 域在同一 wrapper 上继续链式追加 id/teamId 等定位与业务字段。
     */
    public static <E> LambdaUpdateWrapper<E> bumpVersion(SFunction<E, ?> versionField, int expectedVersion) {
        return new LambdaUpdateWrapper<E>()
                .eq(versionField, expectedVersion)
                .set(versionField, expectedVersion + 1);
    }

    private void requireVersion(Integer expectedVersion, Integer currentVersion) {
        if (expectedVersion == null || !expectedVersion.equals(currentVersion)) {
            throw conflict(currentVersion);
        }
    }
}
