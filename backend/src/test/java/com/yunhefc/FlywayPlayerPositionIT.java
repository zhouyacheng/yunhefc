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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * 必须使用全新空库：先升到 V23 写入各种副位置 JSON，再升到 V24，验证回填取首元素、第三位置置空、
 * 旧列删除与重复 migrate 幂等。
 */
@Testcontainers
class FlywayPlayerPositionIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("yunhefc")
            .withUsername("yunhefc")
            .withPassword("yunhefc")
            .withReuse(false);

    @Test
    void backfillsFirstValidSecondaryAndDropsJsonColumn() throws Exception {
        migrateTo("23");

        try (Connection connection = connect()) {
            insertLegacyPlayers(connection);
        }

        migrateTo(null);
        MigrateResult repeat = migrateTo(null);
        assertThat(repeat.migrationsExecuted).as("重复 migrate 应为空转").isZero();

        try (Connection connection = connect()) {
            assertThat(schemaVersion(connection)).isEqualTo("24");
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'player'
                      AND column_name = 'secondary_positions'
                    """)).isZero();
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'player'
                      AND column_name IN ('secondary_position', 'third_position')
                      AND is_nullable = 'YES' AND column_type = 'tinyint unsigned'
                    """)).isEqualTo(2);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM player WHERE third_position IS NOT NULL
                    """)).isZero();

            assertSecondary(connection, 8101, null);   // SQL NULL
            assertSecondary(connection, 8102, null);   // JSON null
            assertSecondary(connection, 8103, null);   // 空数组
            assertSecondary(connection, 8104, null);   // 非数组
            assertSecondary(connection, 8105, null);   // 首元素越界
            assertSecondary(connection, 8106, 2);      // [2,2,3]，第一位置 1
            assertSecondary(connection, 8107, null);   // [null,3]，首元素非整数
            assertSecondary(connection, 8108, null);   // ["2",1]，首元素为字符串
            assertSecondary(connection, 8109, null);   // [1,2] 与第一位置 1 相同
            assertSecondary(connection, 8110, null);   // [1] 与第一位置 1 相同
            assertSecondary(connection, 8111, 3);      // [3]，第一位置 2
            assertSecondary(connection, 8112, 1);      // [1,2]，第一位置 2
        }
    }

    private void insertLegacyPlayers(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO player
                        (team_id, user_id, name, type, position, secondary_positions, skill)
                    VALUES
                        (1, 8101, '迁移-空', 1, 1, NULL, 3),
                        (1, 8102, '迁移-JSON空', 1, 1, 'null', 3),
                        (1, 8103, '迁移-空数组', 1, 1, '[]', 3),
                        (1, 8104, '迁移-对象', 1, 1, '{}', 3),
                        (1, 8105, '迁移-越界', 1, 1, '[9,1]', 3),
                        (1, 8106, '迁移-重复', 1, 1, '[2,2,3]', 3),
                        (1, 8107, '迁移-null元素', 1, 2, '[null,3]', 3),
                        (1, 8108, '迁移-字符串', 1, 0, '["2",1]', 3),
                        (1, 8109, '迁移-同主位置', 1, 1, '[1,2]', 3),
                        (1, 8110, '迁移-单同主', 1, 1, '[1]', 3),
                        (1, 8111, '迁移-单元素', 1, 2, '[3]', 3),
                        (1, 8112, '迁移-多元素', 1, 2, '[1,2]', 3)
                    """);
        }
    }

    private void assertSecondary(Connection connection, long userId, Integer expected) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT secondary_position FROM player WHERE user_id = ?")) {
            statement.setLong(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                int value = result.getInt(1);
                if (expected == null) {
                    assertThat(result.wasNull()).as("user_id=%s 第二位置应为 NULL", userId).isTrue();
                } else {
                    assertThat(value).as("user_id=%s 第二位置", userId).isEqualTo(expected);
                }
            }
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
