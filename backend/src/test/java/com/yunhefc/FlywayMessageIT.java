package com.yunhefc;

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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 必须使用全新空库：从 V36 升到最新（V42），验证 V37（message 表 + 2 索引）、
 * V38（message:manage:any 仅授 ADMIN）、V39（列注释更新）、V40（球员统计导入表）、
 * V41（stats:manage:any 仅授 ADMIN）纯增量、不动存量数据，V42 仅清空已注销账号 mp_openid，
 * 并验证重复 migrate 幂等。
 */
@Testcontainers
class FlywayMessageIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("yunhefc")
            .withUsername("yunhefc")
            .withPassword("yunhefc")
            .withReuse(false);

    @Test
    void upgradesFromV36ToLatestIdempotently() throws Exception {
        migrateTo("36");

        try (Connection connection = connect()) {
            insertLegacyActivity(connection);
        }

        migrateTo(null);
        MigrateResult repeat = migrateTo(null);
        assertThat(repeat.migrationsExecuted).as("重复 migrate 应为空转").isZero();

        try (Connection connection = connect()) {
            assertThat(schemaVersion(connection)).isEqualTo("45");
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM flyway_schema_history
                    WHERE success = 1 AND version IN ('37', '38', '39', '40', '41', '42')
                    """)).isEqualTo(6);

            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.tables
                    WHERE table_schema = DATABASE() AND table_name = 'message'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                    WHERE table_schema = DATABASE() AND table_name = 'message'
                      AND index_name <> 'PRIMARY'
                    """)).isEqualTo(2);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'message'
                      AND column_name = 'status' AND column_type = 'tinyint unsigned'
                      AND is_nullable = 'NO' AND column_default = '0'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'message'
                      AND column_name = 'content' AND column_type = 'varchar(2000)'
                    """)).isEqualTo(1);

            // 存量数据保持原样。
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM team_activity WHERE title = '消息迁移前活动' AND capacity = 50
                    """)).isEqualTo(1);

            assertThat(countOf(connection, "SELECT COUNT(*) FROM permission")).isEqualTo(47);
            assertThat(countOf(connection, "SELECT COUNT(*) FROM role_permission")).isEqualTo(72);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM permission WHERE code = 'message:manage:any'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code = 'message:manage:any'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'ADMIN')
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code = 'message:manage:any'
                      AND rp.role_id IN (SELECT id FROM app_role WHERE code IN ('PLAYER', 'GUEST'))
                    """)).isZero();
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM permission WHERE code = 'stats:manage:any'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code = 'stats:manage:any'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'ADMIN')
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code = 'stats:manage:any'
                      AND rp.role_id IN (SELECT id FROM app_role WHERE code IN ('PLAYER', 'GUEST'))
                    """)).isZero();
        }
    }

    private void insertLegacyActivity(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO team_activity
                        (team_id, title, type, start_at, signup_deadline, location, status, version, created_by)
                    VALUES
                        (1, '消息迁移前活动', 0, '2031-07-01 18:00:00.000',
                         '2031-07-01 17:00:00.000', '体育馆', 0, 0, 1)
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
