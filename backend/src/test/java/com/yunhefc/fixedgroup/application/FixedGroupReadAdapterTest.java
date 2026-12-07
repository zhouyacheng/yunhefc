package com.yunhefc.fixedgroup.application;

import com.yunhefc.contracts.fixedgroup.FixedGroupCycleSnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.fixedgroup.domain.FixedGroupCycleStatus;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupCycleMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMemberMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.CYCLE_ID;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.TEAM_ID;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.cycle;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.group;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.member;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.roster;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FixedGroupReadAdapterTest {

    private final FixedGroupCycleMapper cycleMapper = mock(FixedGroupCycleMapper.class);
    private final FixedGroupMapper groupMapper = mock(FixedGroupMapper.class);
    private final FixedGroupMemberMapper memberMapper = mock(FixedGroupMemberMapper.class);
    private final PlayerReadPort playerReadPort = mock(PlayerReadPort.class);

    private final FixedGroupReadAdapter adapter =
            new FixedGroupReadAdapter(cycleMapper, groupMapper, memberMapper, playerReadPort);

    @Test
    void findsPublishedCycleByQuarterOfMatchDate() {
        when(cycleMapper.selectPublishedByQuarter(TEAM_ID, "2027Q1"))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED));
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(List.of(group(1L, 1)));
        when(memberMapper.selectByCycleId(CYCLE_ID))
                .thenReturn(List.of(member(101L, 1L, 1), member(102L, null, 2)));
        when(playerReadPort.findActiveRoster(TEAM_ID))
                .thenReturn(List.of(roster(101L), roster(102L)));

        Optional<FixedGroupCycleSnapshot> snapshot =
                adapter.findPublishedCycle(TEAM_ID, LocalDate.of(2027, 2, 1));

        assertThat(snapshot).isPresent();
        assertThat(snapshot.get().quarter()).isEqualTo("2027Q1");
        verify(cycleMapper).selectPublishedByQuarter(TEAM_ID, "2027Q1");
    }

    @Test
    void addsNewActiveRosterPlayersToPublishedPoolAfterExistingRanks() {
        when(cycleMapper.selectPublishedByQuarter(TEAM_ID, "2027Q1"))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED));
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(List.of(group(1L, 1)));
        when(memberMapper.selectByCycleId(CYCLE_ID))
                .thenReturn(List.of(member(101L, 1L, 1), member(102L, null, 2)));
        when(playerReadPort.findActiveRoster(TEAM_ID))
                .thenReturn(List.of(roster(101L), roster(102L), roster(999L)));

        FixedGroupCycleSnapshot snapshot =
                adapter.findPublishedCycle(TEAM_ID, LocalDate.of(2027, 2, 1)).orElseThrow();

        assertThat(snapshot.pool()).extracting(member -> member.playerId())
                .containsExactly(102L, 999L);
        assertThat(snapshot.pool().get(1).rankNo()).isEqualTo(3);
        assertThat(snapshot.pool().get(1).position()).isEqualTo(Position.FORWARD.code());
    }

    @Test
    void excludesPlayersWhoJoinAfterTheCycleQuarter() {
        when(cycleMapper.selectPublishedByQuarter(TEAM_ID, "2027Q1"))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED));
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(List.of(group(1L, 1)));
        when(memberMapper.selectByCycleId(CYCLE_ID))
                .thenReturn(List.of(member(101L, 1L, 1), member(102L, null, 2)));
        when(playerReadPort.findActiveRoster(TEAM_ID)).thenReturn(List.of(
                roster(101L), roster(102L),
                roster(999L, LocalDateTime.of(2027, 4, 15, 0, 0))));

        FixedGroupCycleSnapshot snapshot =
                adapter.findPublishedCycle(TEAM_ID, LocalDate.of(2027, 2, 1)).orElseThrow();

        assertThat(snapshot.pool()).extracting(member -> member.playerId())
                .containsExactly(102L);
    }

    @Test
    void doesNotAddNewPlayersToDraftPool() {
        when(groupMapper.selectRowsByIds(TEAM_ID, List.of(1L))).thenReturn(List.of(group(1L, 1)));
        when(cycleMapper.selectByIdAndTeam(CYCLE_ID, TEAM_ID))
                .thenReturn(cycle(FixedGroupCycleStatus.DRAFT));
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(List.of(group(1L, 1)));
        when(memberMapper.selectByCycleId(CYCLE_ID))
                .thenReturn(List.of(member(101L, 1L, 1), member(102L, null, 2)));
        when(playerReadPort.findActiveRoster(TEAM_ID))
                .thenReturn(List.of(roster(101L), roster(102L), roster(999L)));

        FixedGroupCycleSnapshot snapshot =
                adapter.findCycleByGroupIds(TEAM_ID, List.of(1L)).orElseThrow();

        assertThat(snapshot.pool()).extracting(member -> member.playerId())
                .containsExactly(102L);
    }
}
