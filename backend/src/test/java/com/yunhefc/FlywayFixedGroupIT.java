package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * 必须使用全新空库：从生产当前版本 V27 升到最新（V42），验证 V28（固定小组五表 + 8 索引 + 注释）
 * 与 V29/V30/V31/V32/V33（固定小组权限、正式球员事件权限、固定小组权限文案、外挂查看权限、球员备注）
 * 纯增量、不动存量数据，并验证重复 migrate 幂等。
 */
@Testcontainers
class FlywayFixedGroupIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("yunhefc")
            .withUsername("yunhefc")
            .withPassword("yunhefc")
            .withReuse(false);

    @Test
    void upgradesFromV27ToLatestIdempotently() throws Exception {
        migrateTo("27");

        try (Connection connection = connect()) {
            insertLegacyGrouping(connection);
            insertLegacyNotification(connection);
        }

        migrateTo(null);
        MigrateResult repeat = migrateTo(null);
        assertThat(repeat.migrationsExecuted).as("重复 migrate 应为空转").isZero();

        try (Connection connection = connect()) {
            assertThat(schemaVersion(connection)).isEqualTo("43");
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM flyway_schema_history
                    WHERE success = 1 AND version IN ('28', '29', '31', '32')
                    """)).isEqualTo(4);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM permission
                    WHERE code = 'fixedgroup:view:any'
                      AND name = '浏览季度固定小组公示、B 端周期读取与组对历史'
                    """)).isEqualTo(1);

            for (String table : new String[]{
                    "fixed_group_cycle", "fixed_group", "fixed_group_member",
                    "fixed_group_swap", "match_grouping_fixed_group"}) {
                assertThat(countOf(connection, """
                        SELECT COUNT(*) FROM information_schema.tables
                        WHERE table_schema = DATABASE() AND table_name = '%s'
                        """.formatted(table))).isEqualTo(1);
            }
            assertThat(countOf(connection, """
                    SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                    WHERE table_schema = DATABASE()
                      AND table_name IN ('fixed_group_cycle', 'fixed_group', 'fixed_group_member',
                                         'fixed_group_swap', 'match_grouping_fixed_group')
                      AND index_name <> 'PRIMARY'
                    """)).isEqualTo(8);
            assertThat(countOf(connection, """
                    SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                    WHERE table_schema = DATABASE() AND table_name = 'fixed_group_member'
                      AND index_name = 'uk_fixed_group_member_cycle_player' AND non_unique = 0
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                    WHERE table_schema = DATABASE() AND table_name = 'match_grouping_fixed_group'
                      AND index_name = 'uk_match_grouping_fixed_group' AND non_unique = 0
                    """)).isEqualTo(1);

            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'player'
                      AND column_name = 'remark' AND column_type = 'varchar(200)'
                      AND is_nullable = 'YES'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'fixed_group_member'
                      AND column_name = 'group_id' AND is_nullable = 'YES'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'fixed_group_member'
                      AND column_name = 'attendance_rate' AND column_type = 'decimal(5,4)'
                      AND is_nullable = 'NO' AND column_default = '0.0000'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'fixed_group_member'
                      AND column_name = 'win_rate' AND is_nullable = 'YES'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'fixed_group_member'
                      AND column_name = 'attendance_total'
                      AND column_comment = '窗口已结束且未取消的球队比赛总数(不按球员建档日裁剪)'
                    """)).isEqualTo(1);

            // 列注释同步扩为新增枚举，存量数据不变。
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'notification'
                      AND column_name = 'type' AND column_comment LIKE '%17-固定小组公示%'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'match_grouping'
                      AND column_name = 'strategy' AND column_comment LIKE '%2-按固定小组%'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM match_grouping WHERE id = 9501 AND strategy = 1
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM notification WHERE id = 9501 AND type = 16
                    """)).isEqualTo(1);

            assertThat(countOf(connection, "SELECT COUNT(*) FROM permission")).isEqualTo(47);
            assertThat(countOf(connection, "SELECT COUNT(*) FROM role_permission")).isEqualTo(72);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM permission WHERE code LIKE 'fixedgroup:%'
                    """)).isEqualTo(2);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code = 'fixedgroup:view:any'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'PLAYER')
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code = 'fixedgroup:manage:any'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'PLAYER')
                    """)).isZero();
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code LIKE 'fixedgroup:%'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'GUEST')
                    """)).isZero();

            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.table_constraints
                    WHERE constraint_schema = DATABASE() AND constraint_type = 'CHECK'
                    """)).isZero();
        }
    }

    private void insertLegacyGrouping(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO match_grouping
                        (id, match_id, strategy, manual_weight, auto_weight,
                         roster_fingerprint, generated_at, created_by)
                    VALUES
                        (9501, 9501, 1, 100.00, 0.00,
                         '0000000000000000000000000000000000000000000000000000000000000001',
                         '2031-08-01 18:00:00.000', 1)
                    """);
        }
    }

    private void insertLegacyNotification(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO notification (id, user_id, type, title, body, ref_type, ref_id)
                    VALUES (9501, 1, 16, '投票取消', '存量投票通知', 'VOTE', 9501)
                    """);
        }
    }

    private MigrateResult migrateTo(String version) {
        var configuration = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        if (version != null) {
            configuration.target(MigrationVersion.fromVersion(version));
        }
        return configuration.load().migrate();
    }

    private Connection connect() throws Exception {
        return DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
    }

    private String schemaVersion(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("""
                     SELECT version FROM flyway_schema_history
                     WHERE success = 1 ORDER BY installed_rank DESC LIMIT 1
                     """)) {
            assertThat(result.next()).isTrue();
            return result.getString(1);
        }
    }

    private int countOf(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getInt(1);
        }
    }
}
