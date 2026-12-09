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
 * 必须使用全新空库：从生产当前版本 V21 升到最新（V24），验证 V22（投票三表 + 索引 + notification 注释）
 * 与 V23（投票权限）纯增量、不动存量数据，并验证重复 migrate 幂等。
 */
@Testcontainers
class FlywayVoteIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("yunhefc")
            .withUsername("yunhefc")
            .withPassword("yunhefc")
            .withReuse(false);

    @Test
    void upgradesFromV21ToV23Idempotently() throws Exception {
        migrateTo("21");

        try (Connection connection = connect()) {
            insertLegacyVote(connection);
        }

        migrateTo(null);
        MigrateResult repeat = migrateTo(null);
        assertThat(repeat.migrationsExecuted).as("重复 migrate 应为空转").isZero();

        try (Connection connection = connect()) {
            assertThat(schemaVersion(connection)).isEqualTo("34");
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM flyway_schema_history
                    WHERE success = 1 AND version IN ('22', '23')
                    """)).isEqualTo(2);

            for (String table : new String[]{"vote", "vote_option", "vote_selection"}) {
                assertThat(countOf(connection, """
                        SELECT COUNT(*) FROM information_schema.tables
                        WHERE table_schema = DATABASE() AND table_name = '%s'
                        """.formatted(table))).isEqualTo(1);
            }
            assertThat(countOf(connection, """
                    SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                    WHERE table_schema = DATABASE() AND table_name LIKE 'vote%'
                      AND index_name <> 'PRIMARY'
                    """)).isEqualTo(5);
            assertThat(countOf(connection, """
                    SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                    WHERE table_schema = DATABASE() AND table_name = 'vote_selection'
                      AND index_name = 'uk_vote_selection' AND non_unique = 0
                    """)).isEqualTo(1);

            // 存量数据保持原样。
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM team_activity WHERE title = '投票迁移前活动' AND capacity = 50
                    """)).isEqualTo(1);

            assertThat(countOf(connection, "SELECT COUNT(*) FROM permission")).isEqualTo(44);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM permission WHERE code LIKE 'vote:%'
                    """)).isEqualTo(3);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code LIKE 'vote:%'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'ADMIN')
                    """)).isEqualTo(3);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code = 'vote:view:any'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'PLAYER')
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(DISTINCT p.code) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code LIKE 'vote:%'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'PLAYER')
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code LIKE 'vote:%'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'GUEST')
                    """)).isZero();

            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'notification'
                      AND column_name = 'type'
                      AND column_comment LIKE '%15-投票发布%' AND column_comment LIKE '%16-投票取消%'
                    """)).isEqualTo(1);
        }
    }

    private void insertLegacyVote(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO team_activity
                        (team_id, title, type, start_at, signup_deadline, location, status, version, created_by)
                    VALUES
                        (1, '投票迁移前活动', 0, '2031-06-01 18:00:00.000',
                         '2031-06-01 17:00:00.000', '体育馆', 0, 0, 1)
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
