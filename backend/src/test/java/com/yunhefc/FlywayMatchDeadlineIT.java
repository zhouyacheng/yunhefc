package com.yunhefc;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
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
 * 必须使用全新空库：先迁到 V35 造存量比赛，再迁移到 V36 验证回填范围——
 * 仅未伪删除、未开赛且状态为报名中/报名截止/锁定的比赛按开赛前一天 20:00/20:01 重算；
 * 已延期/已取消/进行中/已结束/已伪删除/已开赛保持原值。
 */
@Testcontainers
class FlywayMatchDeadlineIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("yunhefc")
            .withUsername("yunhefc")
            .withPassword("yunhefc")
            .withCommand("mysqld", "--default-time-zone=+08:00")
            .withReuse(false);

    @Test
    void backfillsOnlyFutureOpenMatchesToPreviousDay2000() throws Exception {
        migrateTo("35");

        try (Connection connection = connect()) {
            insertMatch(connection, 1, "未来报名中", 0, 0, "2099-07-01 16:00:00.000");
            insertMatch(connection, 2, "未来报名截止", 1, 0, "2099-07-02 16:00:00.000");
            insertMatch(connection, 3, "未来锁定", 2, 0, "2099-07-03 16:00:00.000");
            insertMatch(connection, 4, "未来已延期", 5, 0, "2099-07-04 16:00:00.000");
            insertMatch(connection, 5, "未来已取消", 6, 0, "2099-07-05 16:00:00.000");
            insertMatch(connection, 6, "未来进行中", 3, 0, "2099-07-06 16:00:00.000");
            insertMatch(connection, 7, "未来已结束", 4, 0, "2099-07-07 16:00:00.000");
            insertMatch(connection, 8, "未来已伪删除", 0, 1, "2099-07-08 16:00:00.000");
            insertMatch(connection, 9, "已开赛报名中", 0, 0, "2020-01-01 16:00:00.000");
        }

        migrateTo(null);

        try (Connection connection = connect()) {
            assertThat(deadlineOf(connection, 1)).isEqualTo("2099-06-30 20:00:00");
            assertThat(lockOf(connection, 1)).isEqualTo("2099-06-30 20:01:00");
            assertThat(deadlineOf(connection, 2)).isEqualTo("2099-07-01 20:00:00");
            assertThat(lockOf(connection, 2)).isEqualTo("2099-07-01 20:01:00");
            assertThat(deadlineOf(connection, 3)).isEqualTo("2099-07-02 20:00:00");
            assertThat(lockOf(connection, 3)).isEqualTo("2099-07-02 20:01:00");

            assertThat(deadlineOf(connection, 4)).isEqualTo("2099-07-04 00:00:00");
            assertThat(lockOf(connection, 4)).isEqualTo("2099-07-04 01:00:00");
            assertThat(deadlineOf(connection, 5)).isEqualTo("2099-07-05 00:00:00");
            assertThat(lockOf(connection, 5)).isEqualTo("2099-07-05 01:00:00");
            assertThat(deadlineOf(connection, 6)).isEqualTo("2099-07-06 00:00:00");
            assertThat(lockOf(connection, 6)).isEqualTo("2099-07-06 01:00:00");
            assertThat(deadlineOf(connection, 7)).isEqualTo("2099-07-07 00:00:00");
            assertThat(lockOf(connection, 7)).isEqualTo("2099-07-07 01:00:00");
            assertThat(deadlineOf(connection, 8)).isEqualTo("2099-07-08 00:00:00");
            assertThat(lockOf(connection, 8)).isEqualTo("2099-07-08 01:00:00");
            assertThat(deadlineOf(connection, 9)).isEqualTo("2020-01-01 00:00:00");
            assertThat(lockOf(connection, 9)).isEqualTo("2020-01-01 01:00:00");

            assertThat(schemaVersion(connection)).isEqualTo("36");
        }
    }

    private void migrateTo(String version) {
        var configuration = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        if (version != null) {
            configuration.target(MigrationVersion.fromVersion(version));
        }
        configuration.load().migrate();
    }

    private Connection connect() throws Exception {
        return DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
    }

    private void insertMatch(Connection connection, int matchNo, String title, int status,
                             int deleted, String startAt) throws Exception {
        String day = startAt.substring(0, 10);
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO team_match (team_id, title, type, start_at, end_at, signup_deadline,
                    cancel_lock, venue, season, home_team_name, away_team_name, status,
                    manual_status, capacity, season_match_no, total_match_no, created_by, is_deleted)
                VALUES (1, ?, 1, ?, ?, ?, ?, '测试场地', '2099', '橙队', '兰队', ?, 0, 30, ?, ?, 1, ?)
                """)) {
            statement.setString(1, title);
            statement.setString(2, startAt);
            statement.setString(3, day + " 18:00:00.000");
            statement.setString(4, day + " 00:00:00.000");
            statement.setString(5, day + " 01:00:00.000");
            statement.setInt(6, status);
            statement.setInt(7, matchNo);
            statement.setInt(8, matchNo);
            statement.setInt(9, deleted);
            statement.executeUpdate();
        }
    }

    private String deadlineOf(Connection connection, int matchNo) throws Exception {
        return columnOf(connection, "signup_deadline", matchNo);
    }

    private String lockOf(Connection connection, int matchNo) throws Exception {
        return columnOf(connection, "cancel_lock", matchNo);
    }

    private String columnOf(Connection connection, String column, int matchNo) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT DATE_FORMAT(%s, '%%Y-%%m-%%d %%H:%%i:%%s')
                FROM team_match WHERE total_match_no = ?
                """.formatted(column))) {
            statement.setInt(1, matchNo);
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
}
