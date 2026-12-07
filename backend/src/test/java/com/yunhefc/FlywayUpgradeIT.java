package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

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

/**
 * 必须使用全新空库：模拟生产从 V14 升到 V18，先造存量数据，验证 V16–V18 纯增量迁移不动旧数据，
 * 并验证 V18 把单图回填到 activity_image 后删除 team_activity.location_image_key。
 */
@Testcontainers
class FlywayUpgradeIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("yunhefc")
            .withUsername("yunhefc")
            .withPassword("yunhefc")
            .withReuse(false);

    @Test
    void upgradesFromV14WithoutTouchingLegacyData() throws Exception {
        migrateTo("14");

        try (Connection connection = connect()) {
            insertUser(connection, 9401, "13900009401", "legacy-openid");
            insertUser(connection, 9402, "13900009402", null);
        }

        migrateTo("17");

        try (Connection connection = connect()) {
            insertLegacyActivity(connection);
            insertLegacyGrouping(connection);
        }

        migrateTo(null);

        try (Connection connection = connect()) {
            assertThat(schemaVersion(connection)).isEqualTo("31");
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM flyway_schema_history
                    WHERE success = 1 AND version IN ('16', '17', '18', '19', '20', '21', '22', '23', '24', '25', '26', '27', '28', '29')
                    """)).isEqualTo(14);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM flyway_schema_history WHERE version = '15'
                    """)).isZero();

            // 存量数据保持原样，旧镜像依赖的查询仍可用。
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM app_user
                    WHERE id = 9401 AND phone = '13900009401' AND openid = 'legacy-openid'
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM app_user WHERE id = 9402 AND mp_openid IS NULL
                    """)).isEqualTo(1);

            for (String table : new String[]{
                    "team_activity", "activity_signup", "activity_image",
                    "ledger_category", "team_ledger_entry",
                    "content_album", "content_album_photo", "content_post", "content_post_like",
                    "vote", "vote_option", "vote_selection", "sponsor",
                    "fixed_group_cycle", "fixed_group", "fixed_group_member",
                    "fixed_group_swap", "match_grouping_fixed_group"}) {
                assertThat(countOf(connection, """
                        SELECT COUNT(*) FROM information_schema.tables
                        WHERE table_schema = DATABASE() AND table_name = '%s'
                        """.formatted(table))).isEqualTo(1);
            }

            assertThat(countOf(connection, "SELECT COUNT(*) FROM permission")).isEqualTo(43);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM permission
                    WHERE code IN ('activity:signup:own', 'activity:view:any',
                                   'activity:manage:any', 'ledger:view:any', 'ledger:manage:any')
                    """)).isEqualTo(5);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code IN ('activity:signup:own', 'activity:view:any',
                                     'activity:manage:any', 'ledger:view:any', 'ledger:manage:any')
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'ADMIN')
                    """)).isEqualTo(5);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code IN ('activity:signup:own', 'activity:view:any', 'ledger:view:any')
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'PLAYER')
                    """)).isEqualTo(3);
            // V21：内容 4 个权限码，ADMIN 全授、PLAYER 授 view/create、GUEST 不授。
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code LIKE 'content:%'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'ADMIN')
                    """)).isEqualTo(4);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code IN ('content:view:any', 'content:create:own')
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'PLAYER')
                    """)).isEqualTo(2);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM role_permission rp
                    JOIN permission p ON p.id = rp.permission_id
                    WHERE p.code LIKE 'content:%'
                      AND rp.role_id = (SELECT id FROM app_role WHERE code = 'GUEST')
                    """)).isZero();
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM ledger_category WHERE is_deleted = 0
                    """)).isEqualTo(7);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'notification'
                      AND column_name = 'type'
                      AND column_comment LIKE '%12-活动创建%' AND column_comment LIKE '%13-活动取消%'
                      AND column_comment LIKE '%14-内容举报%'
                    """)).isEqualTo(1);

            // V18：存量单图回填为 sort_no=0，单图列删除，family_allowed 默认关闭。
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM activity_image ai
                    JOIN team_activity ta ON ta.id = ai.activity_id
                    WHERE ta.title = '迁移带图活动'
                      AND ai.image_key = 'activity/1/01JABCDEFGHJKMNPQRSTVWXYZ0.png'
                      AND ai.sort_no = 0 AND ai.is_deleted = 0
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'team_activity'
                      AND column_name = 'location_image_key'
                    """)).isZero();
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM team_activity
                    WHERE title = '迁移带图活动' AND family_allowed = 0
                    """)).isEqualTo(1);

            // V27：存量分组行按默认策略 0 回填。
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM match_grouping WHERE id = 9401 AND strategy = 0
                    """)).isEqualTo(1);

            // V19：人数上限回填 50 并改为 NOT NULL DEFAULT 50。
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM team_activity
                    WHERE title = '迁移带图活动' AND capacity = 50
                    """)).isEqualTo(1);
            assertThat(countOf(connection, """
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'team_activity'
                      AND column_name = 'capacity' AND is_nullable = 'NO'
                      AND column_default = '50'
                    """)).isEqualTo(1);
        }
    }

    private void insertLegacyActivity(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO team_activity
                        (team_id, title, type, start_at, signup_deadline,
                         location, location_image_key, status, version, created_by)
                    VALUES
                        (1, '迁移带图活动', 0, '2030-12-20 18:00:00.000',
                         '2030-12-20 17:00:00.000', '体育馆',
                         'activity/1/01JABCDEFGHJKMNPQRSTVWXYZ0.png', 0, 0, 1)
                    """);
        }
    }

    private void insertLegacyGrouping(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO match_grouping
                        (id, match_id, manual_weight, auto_weight,
                         roster_fingerprint, generated_at, created_by)
                    VALUES
                        (9401, 9401, 100.00, 0.00,
                         '0000000000000000000000000000000000000000000000000000000000000000',
                         '2030-12-20 18:00:00.000', 9401)
                    """);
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

    private void insertUser(Connection connection, long id, String phone, String openid)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO app_user (id, phone, openid, status) VALUES (?, ?, ?, 1)")) {
            statement.setLong(1, id);
            statement.setString(2, phone);
            statement.setString(3, openid);
            statement.executeUpdate();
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
