package com.yunhefc.fixedgroup.application;

import com.yunhefc.contracts.grouping.GroupingReadPort;
import com.yunhefc.contracts.match.MatchSummaryReadPort;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.fixedgroup.domain.FixedGroupCycleStatus;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupCycleDetailView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupMemberView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupPublicView;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupCycleMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMemberMapper;
import com.yunhefc.fixedgroup.infrastructure.MatchGroupingFixedGroupMapper;
import com.yunhefc.infra.storage.AvatarUrlSigner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.CYCLE_ID;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.TEAM_ID;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.USER_ID;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.cycle;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.group;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.member;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.player;
import static com.yunhefc.fixedgroup.application.FixedGroupTestFixtures.roster;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FixedGroupQueryServiceTest {

    private final FixedGroupApplicationService applicationService =
            mock(FixedGroupApplicationService.class);
    private final FixedGroupCycleMapper cycleMapper = mock(FixedGroupCycleMapper.class);
    private final FixedGroupMapper groupMapper = mock(FixedGroupMapper.class);
    private final FixedGroupMemberMapper memberMapper = mock(FixedGroupMemberMapper.class);
    private final MatchGroupingFixedGroupMapper matchGroupingFixedGroupMapper =
            mock(MatchGroupingFixedGroupMapper.class);
    private final PlayerReadPort playerReadPort = mock(PlayerReadPort.class);
    private final AvatarUrlSigner avatarUrlSigner = mock(AvatarUrlSigner.class);
    private final MatchSummaryReadPort matchSummaryReadPort = mock(MatchSummaryReadPort.class);
    private final GroupingReadPort groupingReadPort = mock(GroupingReadPort.class);

    private final FixedGroupQueryService service = new FixedGroupQueryService(
            applicationService, cycleMapper, groupMapper, memberMapper,
            matchGroupingFixedGroupMapper, playerReadPort, avatarUrlSigner,
            matchSummaryReadPort, groupingReadPort);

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
    void currentAddsNewActiveRosterPlayersToPublishedPool() {
        when(cycleMapper.selectLatestPublished(TEAM_ID))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED));
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(List.of(group(1L, 1)));
        when(memberMapper.selectByCycleId(CYCLE_ID))
                .thenReturn(List.of(member(101L, 1L, 1), member(102L, null, 2)));
        when(playerReadPort.findActiveRoster(TEAM_ID))
                .thenReturn(List.of(roster(101L), roster(102L), roster(999L)));
        when(playerReadPort.findByIds(any(), any()))
                .thenReturn(List.of(player(101L), player(102L), player(999L)));

        FixedGroupPublicView view = service.current();

        assertThat(view.groups()).hasSize(1);
        assertThat(view.groups().get(0).members())
                .extracting(member -> member.playerId()).containsExactly(101L);
        assertThat(view.pool()).extracting(member -> member.playerId())
                .containsExactly(102L, 999L);
        assertThat(view.pool().get(1).rankNo()).isEqualTo(3);
        assertThat(view.pool().get(1).attendanceRate()).isEqualByComparingTo("0");
        assertThat(view.pool().get(1).star()).isEqualByComparingTo("3.50");
        assertThat(view.pool().get(1).winRate()).isNull();
    }

    @Test
    void detailAddsNewActiveRosterPlayersToPublishedPool() {
        when(applicationService.detail(CYCLE_ID)).thenReturn(new FixedGroupCycleDetail(
                cycle(FixedGroupCycleStatus.PUBLISHED),
                List.of(new FixedGroupCycleDetail.FixedGroupGroupView(
                        1L, 1, "一组", List.of(member(101L, 1L, 1)))),
                List.of(member(102L, null, 2)),
                List.of()));
        when(playerReadPort.findActiveRoster(TEAM_ID))
                .thenReturn(List.of(roster(101L), roster(102L), roster(999L)));
        when(playerReadPort.findByIds(any(), any()))
                .thenReturn(List.of(player(101L), player(102L), player(999L)));

        FixedGroupCycleDetailView view = service.detail(CYCLE_ID);

        assertThat(view.pool()).extracting(FixedGroupMemberView::playerId)
                .containsExactly(102L, 999L);
        assertThat(view.pool().get(1).rankNo()).isEqualTo(3);
        assertThat(view.pool().get(1).attendanceRate()).isEqualByComparingTo("0");
        assertThat(view.pool().get(1).winRate()).isNull();
    }

    @Test
    void currentExcludesPlayersWhoJoinAfterTheCycleQuarter() {
        when(cycleMapper.selectLatestPublished(TEAM_ID))
                .thenReturn(cycle(FixedGroupCycleStatus.PUBLISHED));
        when(groupMapper.selectByCycleId(CYCLE_ID)).thenReturn(List.of(group(1L, 1)));
        when(memberMapper.selectByCycleId(CYCLE_ID))
                .thenReturn(List.of(member(101L, 1L, 1), member(102L, null, 2)));
        when(playerReadPort.findActiveRoster(TEAM_ID)).thenReturn(List.of(
                roster(101L), roster(102L),
                roster(999L, LocalDateTime.of(2027, 4, 15, 0, 0))));
        when(playerReadPort.findByIds(any(), any()))
                .thenReturn(List.of(player(101L), player(102L)));

        FixedGroupPublicView view = service.current();

        assertThat(view.pool()).extracting(member -> member.playerId())
                .containsExactly(102L);
    }
}
