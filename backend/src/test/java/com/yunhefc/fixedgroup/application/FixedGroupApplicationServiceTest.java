package com.yunhefc.fixedgroup.application;

import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.FixedGroupPublishedEvent;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerRosterSnapshot;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.fixedgroup.domain.FixedGroup;
import com.yunhefc.fixedgroup.domain.FixedGroupAssignment;
import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import com.yunhefc.fixedgroup.domain.FixedGroupCycleStatus;
import com.yunhefc.fixedgroup.domain.FixedGroupFingerprint;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;
import com.yunhefc.fixedgroup.domain.FixedGroupPlayerStat;
import com.yunhefc.fixedgroup.domain.FixedGroupRankedPlayer;
import com.yunhefc.fixedgroup.domain.FixedGroupRanking;
import com.yunhefc.fixedgroup.domain.FixedGroupSwap;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupCycleMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMemberMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupSwapMapper;
import com.yunhefc.infra.outbox.OutboxService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FixedGroupApplicationServiceTest {

    private static final long TEAM_ID = 2L;
    private static final long USER_ID = 9L;
    private static final long CYCLE_ID = 100L;
    private static final long SEED = 42L;
    private static final FixedGroupWindow WINDOW = FixedGroupWindow.ofQuarter("2027Q1");

    private final FixedGroupCycleMapper cycleMapper = mock(FixedGroupCycleMapper.class);
    private final FixedGroupMapper groupMapper = mock(FixedGroupMapper.class);
    private final FixedGroupMemberMapper memberMapper = mock(FixedGroupMemberMapper.class);
    private final FixedGroupSwapMapper swapMapper = mock(FixedGroupSwapMapper.class);
    private final FixedGroupStatisticsApplicationService statisticsService =
            mock(FixedGroupStatisticsApplicationService.class);
    private final PlayerReadPort playerReadPort = mock(PlayerReadPort.class);
    private final TeamReadPort teamReadPort = mock(TeamReadPort.class);
    private final AuditRecorder auditRecorder = mock(AuditRecorder.class);
    private final OutboxService outboxService = mock(OutboxService.class);

    private final FixedGroupApplicationService service = new FixedGroupApplicationService(
            cycleMapper, groupMapper, memberMapper, swapMapper, statisticsService,
            playerReadPort, teamReadPort, auditRecorder, outboxService);

    @BeforeEach
    void authenticate() {
        AuthPrincipal principal = new AuthPrincipal(
                USER_ID, "13800000000", 1, TEAM_ID, "管理员", Set.of("ADMIN"), Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, Set.of()));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void generatesEightGroupsOfFourAndWritesAudit() {
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1")).thenReturn(null);
        when(statisticsService.compute(WINDOW, null)).thenReturn(statistics(32));
        stubInserts();

        FixedGroupCycleDetail detail = service.generate("2027Q1", false);

        assertThat(detail.cycle().getStatus()).isEqualTo(FixedGroupCycleStatus.DRAFT);
        assertThat(detail.groups()).hasSize(8);
        assertThat(detail.pool()).isEmpty();
        assertThat(detail.groups()).allSatisfy(group ->
                assertThat(group.members()).hasSize(4));
        verify(auditRecorder).recordCurrent(eq("FIXED_GROUP_GENERATE"),
                eq("FIXED_GROUP_CYCLE"), eq(CYCLE_ID), isNull(), any());
    }

    @Test
    void existingDraftRequiresConfirmationBeforeRegeneration() {
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1"))
                .thenReturn(cycle(FixedGroupCycleStatus.DRAFT, "fingerprint"));

        assertCode(() -> service.generate("2027Q1", false), ErrorCode.CONFIRM_REQUIRED);
        verifyNoInteractions(statisticsService);
    }

    @Test
    void publishedCycleCannotBeRegenerated() {
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1"))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED, "fingerprint"));

        assertCode(() -> service.generate("2027Q1", true), ErrorCode.FIXED_GROUP_LOCKED);
        verifyNoInteractions(statisticsService);
    }

    @Test
    void rosterBelowTwoGroupsCannotBeGenerated() {
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1")).thenReturn(null);
        when(statisticsService.compute(WINDOW, null)).thenReturn(statistics(7));

        assertCode(() -> service.generate("2027Q1", false), ErrorCode.FIXED_GROUP_ROSTER_INVALID);
        verify(cycleMapper, never()).insert(any(FixedGroupCycle.class));
    }

    @Test
    void concurrentGenerationIsMappedToConfirmRequired() {
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1")).thenReturn(null);
        when(statisticsService.compute(WINDOW, null)).thenReturn(statistics(32));
        when(cycleMapper.insert(any(FixedGroupCycle.class)))
                .thenThrow(new DuplicateKeyException("uk_fixed_group_cycle_team_quarter"));

        assertCode(() -> service.generate("2027Q1", false), ErrorCode.CONFIRM_REQUIRED);
    }

    @Test
    void scheduledGenerationSkipsConcurrentDuplicateCycle() {
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1")).thenReturn(null);
        when(statisticsService.compute(WINDOW, null)).thenReturn(statistics(32));
        when(cycleMapper.insert(any(FixedGroupCycle.class)))
                .thenThrow(new DuplicateKeyException("uk_fixed_group_cycle_team_quarter"));

        service.generateScheduled("2027Q1");

        verifyNoInteractions(auditRecorder);
    }

    @Test
    void confirmedRegenerationOverwritesDraftRows() {
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1"))
                .thenReturn(cycle(FixedGroupCycleStatus.DRAFT, "fingerprint"));
        when(statisticsService.compute(WINDOW, null)).thenReturn(statistics(32));
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(groups());
        when(memberMapper.selectByCycleId(CYCLE_ID)).thenReturn(members());
        when(cycleMapper.overwriteDraft(eq(CYCLE_ID), eq(WINDOW.windowStart()),
                eq(WINDOW.statsDate()), eq(SEED), any(), eq(USER_ID), any()))
                .thenReturn(1);
        stubInserts();

        FixedGroupCycleDetail detail = service.generate("2027Q1", true);

        assertThat(detail.groups()).hasSize(8);
        verify(groupMapper).deleteByCycleId(CYCLE_ID);
        verify(memberMapper).deleteByCycleId(CYCLE_ID);
        verify(cycleMapper).overwriteDraft(eq(CYCLE_ID), eq(WINDOW.windowStart()),
                eq(WINDOW.statsDate()), eq(SEED), any(), eq(USER_ID), any());
    }

    @Test
    void scheduledGenerationSkipsExistingCycle() {
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1"))
                .thenReturn(cycle(FixedGroupCycleStatus.DRAFT, "fingerprint"));

        service.generateScheduled("2027Q1");

        verifyNoInteractions(statisticsService);
    }

    @Test
    void scheduledGenerationSkipsWhenRosterTooSmall() {
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1")).thenReturn(null);
        when(statisticsService.compute(WINDOW, null)).thenReturn(statistics(7));

        service.generateScheduled("2027Q1");

        verify(cycleMapper, never()).insert(any(FixedGroupCycle.class));
        verifyNoInteractions(auditRecorder);
    }

    @Test
    void scheduledGenerationWritesSystemAudit() {
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(cycleMapper.selectByTeamAndQuarter(TEAM_ID, "2027Q1")).thenReturn(null);
        when(statisticsService.compute(WINDOW, null)).thenReturn(statistics(32));
        stubInserts();

        service.generateScheduled("2027Q1");

        verify(auditRecorder).record(eq(TEAM_ID), isNull(),
                eq(AuditRecorder.SYSTEM_ACTOR_NAME), eq("FIXED_GROUP_GENERATE"),
                eq("FIXED_GROUP_CYCLE"), eq(CYCLE_ID), isNull(), any());
    }

    @Test
    void adjustRejectsFingerprintMismatch() {
        FixedGroupCycle cycle = cycle(FixedGroupCycleStatus.DRAFT, "stale");
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID)).thenReturn(cycle);
        when(memberMapper.selectByCycleId(CYCLE_ID)).thenReturn(members());
        when(playerReadPort.findActiveRoster(TEAM_ID)).thenReturn(roster());

        assertCode(() -> service.adjust(CYCLE_ID, assignments(), List.of(),
                FixedGroupFingerprint.of(ids(1, 32))), ErrorCode.FIXED_GROUP_ROSTER_INVALID);
    }

    @Test
    void adjustMovesPlayersBetweenGroups() {
        String fingerprint = FixedGroupFingerprint.of(ids(1, 32));
        FixedGroupCycle cycle = cycle(FixedGroupCycleStatus.DRAFT, fingerprint);
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID)).thenReturn(cycle);
        when(memberMapper.selectByCycleId(CYCLE_ID)).thenReturn(members());
        when(playerReadPort.findActiveRoster(TEAM_ID)).thenReturn(roster());
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(groups());

        service.adjust(CYCLE_ID, assignments(), List.of(), fingerprint);

        verify(memberMapper).clearGroups(CYCLE_ID);
        verify(memberMapper).assignGroup(CYCLE_ID, 1001L, List.of(5L, 2L, 3L, 4L));
        verify(memberMapper).assignGroup(CYCLE_ID, 1002L, List.of(1L, 6L, 7L, 8L));
        verify(auditRecorder).recordCurrent(eq("FIXED_GROUP_ADJUST"),
                eq("FIXED_GROUP_CYCLE"), eq(CYCLE_ID), any(), any());
    }

    @Test
    void adjustRejectsPublishedCycle() {
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED, "fingerprint"));

        assertCode(() -> service.adjust(CYCLE_ID, assignments(), List.of(), "fingerprint"),
                ErrorCode.FIXED_GROUP_LOCKED);
    }

    @Test
    void publishAllowsMembersMissingOptionalPositions() {
        FixedGroupCycle cycle = cycle(FixedGroupCycleStatus.DRAFT, "fingerprint");
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID)).thenReturn(cycle);
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(groups());
        List<FixedGroupMember> members = members();
        members.get(0).setSecondaryPosition(null);
        members.get(1).setSecondaryPosition(null);
        members.get(1).setThirdPosition(null);
        when(memberMapper.selectByCycleId(CYCLE_ID)).thenReturn(members);
        when(cycleMapper.publish(eq(CYCLE_ID), eq(USER_ID), any())).thenReturn(1);

        FixedGroupCycleDetail detail = service.publish(CYCLE_ID);

        assertThat(detail.cycle().getStatus()).isEqualTo(FixedGroupCycleStatus.PUBLISHED);
        verify(cycleMapper).publish(eq(CYCLE_ID), eq(USER_ID), any());
        verify(auditRecorder).recordCurrent(eq("FIXED_GROUP_PUBLISH"),
                eq("FIXED_GROUP_CYCLE"), eq(CYCLE_ID), any(), any());
    }

    @Test
    void publishBlocksInvalidPositionsAndListsPlayers() {
        FixedGroupCycle cycle = cycle(FixedGroupCycleStatus.DRAFT, "fingerprint");
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID)).thenReturn(cycle);
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(groups());
        List<FixedGroupMember> members = members();
        members.get(0).setSecondaryPosition(Position.of(1));
        members.get(0).setPosition(Position.of(1));
        when(memberMapper.selectByCycleId(CYCLE_ID)).thenReturn(members);
        when(playerReadPort.findByIds(TEAM_ID, List.of(1L)))
                .thenReturn(List.of(player(1L, "张三")));

        assertThatThrownBy(() -> service.publish(CYCLE_ID))
                .isInstanceOf(BusinessException.class)
                .satisfies(exception -> {
                    BusinessException business = (BusinessException) exception;
                    assertThat(business.errorCode()).isEqualTo(ErrorCode.FIXED_GROUP_ROSTER_INVALID);
                    assertThat(business.getMessage()).contains("位置不合法").contains("张三");
                });
        verify(cycleMapper, never()).publish(any(), any(), any());
    }

    @Test
    void publishLocksCycleAndPublishesNotification() {
        FixedGroupCycle cycle = cycle(FixedGroupCycleStatus.DRAFT, "fingerprint");
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID)).thenReturn(cycle);
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(groups());
        when(memberMapper.selectByCycleId(CYCLE_ID)).thenReturn(members());
        when(cycleMapper.publish(eq(CYCLE_ID), eq(USER_ID), any())).thenReturn(1);

        FixedGroupCycleDetail detail = service.publish(CYCLE_ID);

        assertThat(detail.cycle().getStatus()).isEqualTo(FixedGroupCycleStatus.PUBLISHED);
        verify(outboxService).append(eq(TEAM_ID), eq("FIXED_GROUP"), eq(CYCLE_ID),
                eq(EventTypes.FIXED_GROUP_PUBLISHED),
                eq(new FixedGroupPublishedEvent(CYCLE_ID, "2027Q1")));
        verify(auditRecorder).recordCurrent(eq("FIXED_GROUP_PUBLISH"),
                eq("FIXED_GROUP_CYCLE"), eq(CYCLE_ID), any(), any());
    }

    @Test
    void publishRejectsAlreadyPublishedCycle() {
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED, "fingerprint"));

        assertCode(() -> service.publish(CYCLE_ID), ErrorCode.FIXED_GROUP_LOCKED);
    }

    @Test
    void swapExchangesGroupIdsAndKeepsHistory() {
        FixedGroupCycle cycle = cycle(FixedGroupCycleStatus.PUBLISHED, "fingerprint");
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID)).thenReturn(cycle);
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(groups());
        when(memberMapper.selectByCycleId(CYCLE_ID)).thenReturn(members());

        service.swap(CYCLE_ID, 1, 1L, 2, 5L);

        verify(memberMapper).updateGroupByPlayer(CYCLE_ID, 1L, 1002L);
        verify(memberMapper).updateGroupByPlayer(CYCLE_ID, 5L, 1001L);
        ArgumentCaptor<FixedGroupSwap> swap = ArgumentCaptor.forClass(FixedGroupSwap.class);
        verify(swapMapper).insert(swap.capture());
        assertThat(swap.getValue().getOutGroupId()).isEqualTo(1001L);
        assertThat(swap.getValue().getInGroupId()).isEqualTo(1002L);
        assertThat(swap.getValue().getOutPlayerId()).isEqualTo(1L);
        assertThat(swap.getValue().getInPlayerId()).isEqualTo(5L);
        assertThat(swap.getValue().getOperatedBy()).isEqualTo(USER_ID);
        verify(auditRecorder).recordCurrent(eq("FIXED_GROUP_SWAP"),
                eq("FIXED_GROUP_CYCLE"), eq(CYCLE_ID), any(), any());
    }

    @Test
    void swapRejectsDraftCycles() {
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID))
                .thenReturn(cycle(FixedGroupCycleStatus.DRAFT, "fingerprint"));

        assertCode(() -> service.swap(CYCLE_ID, 1, 1L, 2, 5L),
                ErrorCode.FIXED_GROUP_SWAP_INVALID);
    }

    @Test
    void swapRejectsSameGroupAndPoolMembers() {
        when(cycleMapper.lockById(CYCLE_ID, TEAM_ID))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED, "fingerprint"));
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(groups());
        List<FixedGroupMember> members = members();
        members.get(0).setGroupId(null);
        when(memberMapper.selectByCycleId(CYCLE_ID)).thenReturn(members);

        assertCode(() -> service.swap(CYCLE_ID, 1, 1L, 1, 2L),
                ErrorCode.FIXED_GROUP_SWAP_INVALID);
        assertCode(() -> service.swap(CYCLE_ID, 1, 1L, 2, 5L),
                ErrorCode.FIXED_GROUP_SWAP_INVALID);
    }

    private void stubInserts() {
        when(cycleMapper.insert(any(FixedGroupCycle.class))).thenAnswer(invocation -> {
            FixedGroupCycle cycle = invocation.getArgument(0);
            cycle.setId(CYCLE_ID);
            return 1;
        });
        when(groupMapper.insertBatch(any())).thenAnswer(invocation ->
                ((List<?>) invocation.getArgument(0)).size());
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(groups());
        when(memberMapper.insertBatch(any())).thenAnswer(invocation ->
                ((List<?>) invocation.getArgument(0)).size());
    }

    private static FixedGroupStatisticsResult statistics(int count) {
        List<FixedGroupPlayerStat> stats = IntStream.rangeClosed(1, count)
                .mapToObj(FixedGroupApplicationServiceTest::stat)
                .toList();
        return new FixedGroupStatisticsResult(WINDOW, SEED, FixedGroupRanking.rank(stats, SEED));
    }

    private static FixedGroupPlayerStat stat(long id) {
        int position = (int) ((id - 1) % 4);
        return new FixedGroupPlayerStat(id, 1, 1, BigDecimal.valueOf(100 - id, 4),
                new BigDecimal("3.00"), null, 0, 0,
                position, (position + 1) % 4, (position + 2) % 4);
    }

    private static FixedGroupCycle cycle(FixedGroupCycleStatus status, String fingerprint) {
        FixedGroupCycle cycle = new FixedGroupCycle();
        cycle.setId(CYCLE_ID);
        cycle.setTeamId(TEAM_ID);
        cycle.setQuarter("2027Q1");
        cycle.setStatsWindowStart(WINDOW.windowStart());
        cycle.setStatsWindowEnd(WINDOW.statsDate());
        cycle.setStatus(status);
        cycle.setSeed(SEED);
        cycle.setRosterFingerprint(fingerprint);
        cycle.setGeneratedAt(LocalDateTime.now());
        cycle.setIsDeleted(0);
        return cycle;
    }

    private static List<FixedGroup> groups() {
        List<FixedGroup> groups = new ArrayList<>();
        for (int groupNo = 1; groupNo <= 8; groupNo++) {
            FixedGroup group = new FixedGroup();
            group.setId(1000L + groupNo);
            group.setTeamId(TEAM_ID);
            group.setCycleId(CYCLE_ID);
            group.setGroupNo(groupNo);
            group.setName(com.yunhefc.fixedgroup.domain.FixedGroupNames.name(groupNo));
            group.setIsDeleted(0);
            groups.add(group);
        }
        return groups;
    }

    private static List<FixedGroupMember> members() {
        List<FixedGroupMember> members = new ArrayList<>();
        for (int playerId = 1; playerId <= 32; playerId++) {
            int position = (playerId - 1) % 4;
            FixedGroupMember member = new FixedGroupMember();
            member.setId((long) playerId);
            member.setTeamId(TEAM_ID);
            member.setCycleId(CYCLE_ID);
            member.setGroupId(1000L + (playerId - 1) / 4 + 1);
            member.setPlayerId((long) playerId);
            member.setRankNo(playerId);
            member.setAttendancePresent(1);
            member.setAttendanceTotal(1);
            member.setAttendanceRate(BigDecimal.ONE);
            member.setStar(new BigDecimal("3.00"));
            member.setGoals(0);
            member.setAssists(0);
            member.setPosition(Position.of(position));
            member.setSecondaryPosition(Position.of((position + 1) % 4));
            member.setThirdPosition(Position.of((position + 2) % 4));
            member.setIsDeleted(0);
            members.add(member);
        }
        return members;
    }

    private static List<FixedGroupAssignment> assignments() {
        // 一组与二组各出一人对调：球员 1 ↔ 球员 5，其余保持不变。
        List<FixedGroupAssignment> assignments = new ArrayList<>();
        for (int groupNo = 1; groupNo <= 8; groupNo++) {
            List<Long> playerIds = new ArrayList<>();
            for (long playerId = 1; playerId <= 32; playerId++) {
                if ((playerId - 1) / 4 + 1 == groupNo) {
                    playerIds.add(playerId);
                }
            }
            if (groupNo == 1) {
                playerIds.set(0, 5L);
            } else if (groupNo == 2) {
                playerIds.set(0, 1L);
            }
            assignments.add(new FixedGroupAssignment(groupNo, playerIds));
        }
        return assignments;
    }

    private static List<PlayerRosterSnapshot> roster() {
        return ids(1, 32).stream()
                .map(id -> new PlayerRosterSnapshot(id, new BigDecimal("3.00"), 1,
                        null, null, LocalDateTime.of(2026, 1, 1, 0, 0)))
                .toList();
    }

    private static PlayerSnapshot player(long id, String name) {
        return PlayerSnapshot.withoutPositionsAndRemark(
                id, TEAM_ID, id * 10, name, id > 99 ? null : (int) id, 0,
                1, new BigDecimal("3.00"), null);
    }

    private static List<Long> ids(int from, int to) {
        List<Long> ids = new ArrayList<>();
        for (long id = from; id <= to; id++) {
            ids.add(id);
        }
        return ids;
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable,
                                   ErrorCode errorCode) {
        assertThatThrownBy(callable)
                .isInstanceOf(BusinessException.class)
                .satisfies(exception -> assertThat(((BusinessException) exception).errorCode())
                        .isEqualTo(errorCode));
    }
}
