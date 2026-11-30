package com.yunhefc.common.optimisticlock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

class VersionedWriteTest {

    /** 行对象固定版本提取只走注入函数，不要求实体实现任何接口。 */
    record Row(Integer version) {
    }

    /** MP 列名解析走 getXxx()，测试实体与真实 Lombok 实体同形。 */
    static class Entity {
        private Integer id;
        private Integer version;

        public Integer getId() {
            return id;
        }

        public Integer getVersion() {
            return version;
        }
    }

    private static final VersionedWrite<Row> ROWS = VersionedWrite.of("投票", Row::version);

    @BeforeAll
    static void initTableInfo() {
        // bumpVersion 的列名解析依赖 MyBatis-Plus TableInfo 缓存，单测手工注册。
        MapperBuilderAssistant assistant =
                new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Entity.class);
    }

    @Test
    void lockedReturnsRowWhenVersionMatches() {
        Row row = new Row(3);
        assertThat(ROWS.locked(row, 3)).isSameAs(row);
    }

    @Test
    void lockedThrows404WithNounWhenRowMissing() {
        assertThatThrownBy(() -> ROWS.locked(null, 3))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.NOT_FOUND);
                    assertThat(ex).hasMessage("投票不存在");
                });
    }

    @Test
    void lockedRunsGuardBeforeVersionCheck() {
        // 锁内状态判定错误（如 40921/40905）优先于版本冲突——既有各域错误优先级。
        assertThatThrownBy(() -> ROWS.locked(new Row(1), 9,
                r -> {
                    throw new IllegalStateException("guard failed");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("guard failed");
    }

    @Test
    void versionMismatchThrows40901WithAuthoritativeCurrentVersion() {
        assertThatThrownBy(() -> ROWS.locked(new Row(7), 3))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.VERSION_CONFLICT);
                    assertThat(ex).hasMessage("投票已被他人修改，请刷新后重试");
                    assertThat(ex.data()).isEqualTo(Map.of("currentVersion", 7));
                });
    }

    @Test
    void nullExpectedVersionCountsAsConflict() {
        assertThatThrownBy(() -> ROWS.locked(new Row(2), null))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.VERSION_CONFLICT));
    }

    @Test
    void afterUpdateReturnsReloadedRowWhenRowsWritten() {
        Row reloaded = new Row(4);
        assertThat(ROWS.afterUpdate(1, () -> reloaded)).isSameAs(reloaded);
    }

    @Test
    void afterUpdateThrows404WhenRowDisappeared() {
        assertThatThrownBy(() -> ROWS.afterUpdate(0, () -> null))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void afterUpdateOnZeroRowsRunsRecheckBeforeConflict() {
        assertThatThrownBy(() -> ROWS.afterUpdate(0, () -> new Row(9),
                r -> {
                    throw new IllegalStateException("state again invalid");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("state again invalid");
    }

    @Test
    void afterUpdateOnZeroRowsConflictsWithReloadedVersion() {
        // 冲突载荷取重锁后的权威版本，不是客户端提交值。
        assertThatThrownBy(() -> ROWS.afterUpdate(0, () -> new Row(9)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.VERSION_CONFLICT);
                    assertThat(ex.data()).isEqualTo(Map.of("currentVersion", 9));
                });
    }

    @Test
    void requireUpdatedSkipsReloadOnHappyPath() {
        boolean[] reloaded = {false};
        assertThatNoException().isThrownBy(() -> ROWS.requireUpdated(1, () -> {
            reloaded[0] = true;
            return new Row(1);
        }));
        assertThat(reloaded[0]).isFalse();
    }

    @Test
    void requireUpdatedThrowsOnZeroRows() {
        assertThatThrownBy(() -> ROWS.requireUpdated(0, () -> new Row(5)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.VERSION_CONFLICT));
    }

    @Test
    void requireVersionOnEntityComparesExtractedVersion() {
        assertThatNoException().isThrownBy(() -> ROWS.requireVersion(3, new Row(3)));
        assertThatThrownBy(() -> ROWS.requireVersion(3, new Row(8)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.data()).isEqualTo(Map.of("currentVersion", 8)));
    }

    @Test
    void requireVersionComparesRawNumbers() {
        assertThatNoException().isThrownBy(() -> ROWS.requireVersion(0, 0));
        assertThatThrownBy(() -> ROWS.requireVersion(2, 0))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.data()).isEqualTo(Map.of("currentVersion", 0)));
    }

    @Test
    void bumpVersionCarriesEqAndSetClausesAsOnePair() {
        LambdaUpdateWrapper<Entity> wrapper =
                VersionedWrite.bumpVersion(Entity::getVersion, 5);
        // eq 子句惰性物化，先逼出完整 SQL 再核对参数对。
        assertThat(wrapper.getTargetSql()).contains("version =");
        assertThat(wrapper.getSqlSet()).contains("version=");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(5, 6);
    }

    @Test
    void bumpVersionChainsWithDomainClauses() {
        LambdaUpdateWrapper<Entity> wrapper = VersionedWrite.bumpVersion(Entity::getVersion, 1)
                .eq(Entity::getId, 42)
                .set(Entity::getId, 42);
        assertThat(wrapper.getTargetSql()).contains("id =");
        assertThat(wrapper.getSqlSet()).contains("id=");
        // eq(version)+set(version+1) 与领域子句合并在同一 wrapper 内。
        List<Object> params = List.copyOf(wrapper.getParamNameValuePairs().values());
        assertThat(params).contains(1, 2, 42);
    }
}
