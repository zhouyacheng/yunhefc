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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 必须使用全新空库：先迁到 V41 造存量账号，再迁移到 V42 验证只清空已注销（status=2）
 * 且 mp_openid 非空的账号，待审核（0）与正常（1）账号保持不变；重复 migrate 幂等。
 */
@Testcontainers
class FlywayClearDisabledMpOpenidIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("yunhefc")
            .withUsername("yunhefc")
            .withPassword("yunhefc")
            .withReuse(false);

    @Test
    void clearsOnlyDisabledAccountsMpOpenidAndIsIdempotent() throws Exception {
        migrateTo("41");

        try (Connection connection = connect()) {
            insertUser(connection, 9500, "13900009500", "pending-openid", 0);
            insertUser(connection, 9501, "13900009501", "active-openid", 1);
            insertUser(connection, 9502, "13900009502", "disabled-openid", 2);
            insertUser(connection, 9503, "13900009503", null, 2);
        }

        migrateTo(null);
        MigrateResult repeat = migrateTo(null);
        assertThat(repeat.migrationsExecuted).as("重复 migrate 应为空转").isZero();

        try (Connection connection = connect()) {
            assertThat(schemaVersion(connection)).isEqualTo("44");
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM flyway_schema_history
                    WHERE success = 1 AND version = '42'
                    """)).isEqualTo(1);

            assertThat(mpOpenidOf(connection, 9500)).isEqualTo("pending-openid");
            assertThat(mpOpenidOf(connection, 9501)).isEqualTo("active-openid");
            assertThat(mpOpenidOf(connection, 9502)).isNull();
            assertThat(mpOpenidOf(connection, 9503)).isNull();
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

    private void insertUser(Connection connection, long id, String phone, String mpOpenid, int status)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO app_user (id, phone, mp_openid, status) VALUES (?, ?, ?, ?)
                """)) {
            statement.setLong(1, id);
            statement.setString(2, phone);
            statement.setString(3, mpOpenid);
            statement.setInt(4, status);
            statement.executeUpdate();
        }
    }

    private String mpOpenidOf(Connection connection, long id) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT mp_openid FROM app_user WHERE id = ?")) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                return result.getString(1);
            }
        }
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
