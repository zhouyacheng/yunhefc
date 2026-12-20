package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.contracts.player.PlayerReadPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * PlayerReadPort 创建人姓名解析（P-241）：按球队隔离、忽略空用户 ID/空姓名，单查与批量同口径。
 */
class PlayerReadPortNamesIT extends IntegrationTestSupport {

    @Autowired
    private PlayerReadPort playerReadPort;

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM player WHERE user_id IN (SELECT id FROM app_user WHERE phone LIKE '139000099%')");
        jdbc.update("DELETE FROM app_user WHERE phone LIKE '139000099%'");
        jdbc.update("DELETE FROM team WHERE id = 2");
    }

    @Test
    void findsNamesWithinTeamAndIgnoresEmptyInputs() {
        jdbc.update("INSERT INTO team (id, name, short_name) VALUES (2, '其他队', '其他队')");
        Long own = user("13900009901");
        Long otherTeam = user("13900009902");
        Long blankName = user("13900009903");
        player(1, own, "甲球员", 10);
        player(2, otherTeam, "乙球员", 11);
        player(1, blankName, "", 12);

        Map<Long, String> names = playerReadPort.findNamesByUserIds(1L,
                Arrays.asList(own, otherTeam, blankName, null, 999999L));
        assertThat(names).hasSize(1);
        assertThat(names.get(own)).isEqualTo("甲球员");
        assertThat(playerReadPort.findNamesByUserIds(1L, List.of())).isEmpty();
        assertThat(playerReadPort.findNamesByUserIds(1L, null)).isEmpty();

        assertThat(playerReadPort.findNameByUserId(1L, own)).contains("甲球员");
        assertThat(playerReadPort.findNameByUserId(1L, otherTeam)).isEmpty();
        assertThat(playerReadPort.findNameByUserId(1L, blankName)).isEmpty();
        assertThat(playerReadPort.findNameByUserId(1L, null)).isEmpty();
    }

    private Long user(String phone) {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 1)", phone);
        return jdbc.queryForObject("SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
    }

    private void player(long teamId, Long userId, String name, int jersey) {
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, jersey, type, position, skill)
                VALUES (?, ?, ?, ?, 0, 1, 3)
                """, teamId, userId, name, jersey);
    }
}
