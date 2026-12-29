// MP04 派生状态装配单测：deriveMatchDetailState 与 createEventEditGate 直接打接口（纯函数，时钟注入）。
import { describe, expect, it } from 'vitest';

import type { AuthUser, MatchDetail, MatchEvent, Registration } from '../miniprogram/types/api';
import {
  ATTENDANCE_CHECKIN_OWN,
  CONTENT_VIEW_ANY,
  EVENT_CREATE_OWN,
  EVENT_EDIT_ANY,
  EVENT_EDIT_OWN,
  INVITE_CREATE_MATCH,
  INVITE_MANAGE_ANY,
  REGISTRATION_CREATE_OWN,
} from '../miniprogram/utils/permissions';
import {
  createEventEditGate,
  deriveMatchDetailState,
  type MatchDetailStateInput,
} from '../miniprogram/utils/match-detail-state';

const NOW = Date.parse('2026-07-01T12:00:00+08:00');
const HOUR = 60 * 60 * 1000;

function at(hours: number): string {
  return new Date(NOW + hours * HOUR).toISOString();
}

function detailFixture(overrides: Partial<MatchDetail> = {}): MatchDetail {
  return {
    id: 7,
    title: '周中联赛',
    type: 0,
    typeLabel: '联赛',
    startAt: at(2),
    endAt: at(4),
    venue: '徐汇体育中心',
    season: '2026春',
    homeTeamName: '云河FC',
    awayTeamName: '对手队',
    scoreHome: null,
    scoreAway: null,
    status: 0,
    statusLabel: '未开赛',
    totalMatchNo: 3,
    seasonMatchNo: 3,
    capacity: 12,
    guestCapacity: 4,
    waitlistCapacity: 6,
    confirmedCount: 5,
    guestCount: 0,
    waitlistCount: 0,
    signupDeadline: at(1),
    cancelLock: at(1),
    version: 3,
    ...overrides,
  };
}

function userFixture(overrides: Partial<AuthUser> = {}): AuthUser {
  return {
    id: 1,
    name: '张三',
    phoneMasked: '138****0000',
    status: 1,
    statusLabel: '正常',
    roles: ['PLAYER'],
    createdAt: '2026-01-01T00:00:00+08:00',
    wechatBound: true,
    ...overrides,
  };
}

function registrationFixture(overrides: Partial<Registration> = {}): Registration {
  return {
    id: 11,
    playerId: 2,
    type: 1,
    typeLabel: '正式',
    status: 0,
    statusLabel: '已确认',
    registeredAt: '2026-06-01T09:00:00+08:00',
    active: true,
    ...overrides,
  };
}

function inputFixture(overrides: Partial<MatchDetailStateInput> = {}): MatchDetailStateInput {
  return {
    detail: detailFixture(),
    registration: null,
    attendance: null,
    authenticated: true,
    pending: false,
    permissions: [REGISTRATION_CREATE_OWN, ATTENDANCE_CHECKIN_OWN, EVENT_CREATE_OWN],
    user: userFixture(),
    playerType: 1,
    now: NOW,
    ...overrides,
  };
}

describe('deriveMatchDetailState 报名/取消决策', () => {
  it('maps an active registration to the registered state with a cancel entry', () => {
    const patch = deriveMatchDetailState(
      inputFixture({ registration: registrationFixture() }),
    );
    expect(patch.signup.kind).toBe('registered');
    expect(patch.hasActiveRegistration).toBe(true);
    expect(patch.cancel).toMatchObject({ visible: true, label: '取消报名', disabled: false });
    expect(patch.registrationTone).toBe('open');
  });

  it('labels a waitlisted registration cancel as 取消候补', () => {
    const patch = deriveMatchDetailState(
      inputFixture({ registration: registrationFixture({ status: 1 }) }),
    );
    expect(patch.cancel.label).toBe('取消候补');
    expect(patch.registrationTone).toBe('postponed');
  });

  it('routes anonymous users to login', () => {
    const patch = deriveMatchDetailState(inputFixture({ authenticated: false, user: null }));
    expect(patch.signup).toMatchObject({ kind: 'anonymous', action: 'login' });
    expect(patch.cancel.visible).toBe(false);
  });

  it('voids the status text on a cancelled match for a registered player', () => {
    // 已报名优先于状态解释：registered 分支先于 matchStatus 阻断（registration.ts 判定顺序）。
    const patch = deriveMatchDetailState(
      inputFixture({
        detail: detailFixture({ status: 6, statusLabel: '已取消' }),
        registration: registrationFixture(),
      }),
    );
    expect(patch.signup.kind).toBe('registered');
    expect(patch.registrationStatusText).toBe('已作废');
    expect(patch.registrationTone).toBe('muted');
    expect(patch.checkInClosed).toBe(true);
  });

  it('blocks the signup entry on a cancelled match for an unregistered player', () => {
    const patch = deriveMatchDetailState(
      inputFixture({ detail: detailFixture({ status: 6, statusLabel: '已取消' }) }),
    );
    expect(patch.signup).toMatchObject({ kind: 'blocked', action: 'none' });
  });
});

describe('deriveMatchDetailState 签到窗口', () => {
  it('opens check-in for a confirmed player inside the window', () => {
    const patch = deriveMatchDetailState(
      inputFixture({
        detail: detailFixture({ startAt: at(-1), signupDeadline: at(-3), cancelLock: at(-2) }),
        registration: registrationFixture(),
      }),
    );
    expect(patch.checkInOpen).toBe(true);
    expect(patch.checkInHint).toContain('签到窗口开放中');
  });

  it('explains a not-yet-open window', () => {
    // 窗口比赛当天 00:00 才开放：startAt 取 20 小时后（次日）确保 before。
    const patch = deriveMatchDetailState(
      inputFixture({
        detail: detailFixture({ startAt: at(20) }),
        registration: registrationFixture(),
      }),
    );
    expect(patch.checkInOpen).toBe(false);
    expect(patch.checkInHint).toBe('签到未开始：比赛当天 00:00 开放');
  });

  it('keeps check-in closed without the own permission', () => {
    const patch = deriveMatchDetailState(
      inputFixture({
        detail: detailFixture({ startAt: at(-1) }),
        registration: registrationFixture(),
        permissions: [REGISTRATION_CREATE_OWN],
      }),
    );
    expect(patch.checkInOpen).toBe(false);
  });
});

describe('deriveMatchDetailState 邀请与内容入口', () => {
  it('lets a confirmed official player invite on an open match', () => {
    const patch = deriveMatchDetailState(
      inputFixture({
        permissions: [INVITE_CREATE_MATCH],
        registration: registrationFixture(),
      }),
    );
    expect(patch.canInvite).toBe(true);
  });

  it('refuses invite for a guest player without the manage permission', () => {
    const patch = deriveMatchDetailState(
      inputFixture({
        permissions: [INVITE_CREATE_MATCH],
        playerType: 0,
        registration: registrationFixture({ type: 0 }),
      }),
    );
    expect(patch.canInvite).toBe(false);
  });

  it('lets a manage-any admin invite without own registration', () => {
    const patch = deriveMatchDetailState(
      inputFixture({ permissions: [INVITE_CREATE_MATCH, INVITE_MANAGE_ANY] }),
    );
    expect(patch.canInvite).toBe(true);
  });

  it('closes invite once the match is postponed', () => {
    const patch = deriveMatchDetailState(
      inputFixture({
        detail: detailFixture({ status: 5, statusLabel: '已延期' }),
        permissions: [INVITE_CREATE_MATCH, INVITE_MANAGE_ANY],
      }),
    );
    expect(patch.canInvite).toBe(false);
  });

  it('shows content entries only for permitted active users', () => {
    expect(deriveMatchDetailState(inputFixture()).canViewContent).toBe(false);
    expect(
      deriveMatchDetailState(inputFixture({ permissions: [CONTENT_VIEW_ANY] })).canViewContent,
    ).toBe(true);
    expect(
      deriveMatchDetailState(inputFixture({ user: null, permissions: [CONTENT_VIEW_ANY] }))
        .canViewContent,
    ).toBe(false);
  });
});

describe('deriveMatchDetailState 事件录入门禁', () => {
  it('hides the create entry for pending users', () => {
    const patch = deriveMatchDetailState(inputFixture({ pending: true }));
    expect(patch.showEventCreate).toBe(false);
    expect(patch.eventDisabledReason).toBe('');
  });

  it('explains a not-started match', () => {
    const patch = deriveMatchDetailState(inputFixture());
    expect(patch.showEventCreate).toBe(true);
    expect(patch.canCreateEvent).toBe(false);
    expect(patch.eventDisabledReason).toBe('仅进行中或已结束的比赛可录入事件');
  });

  it('opens creating inside the 24h window for players', () => {
    const patch = deriveMatchDetailState(
      inputFixture({ detail: detailFixture({ status: 3, startAt: at(-3), endAt: at(-1) }) }),
    );
    expect(patch.canCreateEvent).toBe(true);
    expect(patch.eventDisabledReason).toBe('');
  });

  it('explains the expired window for players but not for admins', () => {
    const expired = detailFixture({ status: 4, startAt: at(-27), endAt: at(-25) });
    expect(
      deriveMatchDetailState(inputFixture({ detail: expired })).eventDisabledReason,
    ).toBe('已超过赛后 24 小时可编辑窗口');
    const admin = deriveMatchDetailState(
      inputFixture({ detail: expired, permissions: [EVENT_EDIT_ANY] }),
    );
    expect(admin.canCreateEvent).toBe(true);
    expect(admin.eventDisabledReason).toBe('');
  });

  it('treats a pending user as non-admin for event creation', () => {
    // 待审核不算管理员：装配内 isAdmin 先排除 pending。
    const patch = deriveMatchDetailState(
      inputFixture({
        pending: true,
        permissions: [EVENT_CREATE_OWN, EVENT_EDIT_ANY],
        detail: detailFixture({ status: 3, startAt: at(-3), endAt: at(-1) }),
      }),
    );
    expect(patch.canCreateEvent).toBe(false);
  });

  it('hides creating once the match is cancelled', () => {
    const patch = deriveMatchDetailState(
      inputFixture({ detail: detailFixture({ status: 6, statusLabel: '已取消' }) }),
    );
    expect(patch.showEventCreate).toBe(false);
    expect(patch.canCreateEvent).toBe(false);
  });
});

describe('createEventEditGate', () => {
  const gate = createEventEditGate({
    matchStatus: 4,
    endAt: at(-1),
    ownPlayerId: 2,
    hasEditOwn: true,
    hasEditAny: false,
  });

  function event(overrides: Partial<MatchEvent> = {}): MatchEvent {
    return {
      id: 31,
      type: 0,
      team: 0,
      minute: 12,
      half: 0,
      penalty: false,
      version: 1,
      player: { id: 2, name: '张三' },
      ...overrides,
    } as MatchEvent;
  }

  it('allows own non-substitution events inside the window', () => {
    expect(gate(event(), NOW)).toBe(true);
  });

  it('refuses events of other players and substitutions', () => {
    expect(gate(event({ player: { id: 9, name: '李四' } }), NOW)).toBe(false);
    expect(gate(event({ type: 2 }), NOW)).toBe(false);
  });

  it('refuses after the 24h window', () => {
    expect(gate(event(), NOW + 25 * HOUR)).toBe(false);
  });

  it('refuses on cancelled or postponed matches', () => {
    const closed = createEventEditGate({
      matchStatus: 5,
      endAt: at(-1),
      ownPlayerId: 2,
      hasEditOwn: true,
      hasEditAny: false,
    });
    expect(closed(event(), NOW)).toBe(false);
  });

  it('refuses without the edit-own permission', () => {
    const none = createEventEditGate({
      matchStatus: 4,
      endAt: at(-1),
      ownPlayerId: 2,
      hasEditOwn: false,
      hasEditAny: false,
    });
    expect(none(event(), NOW)).toBe(false);
  });

  it('lets edit-any holders edit any event outside the window', () => {
    const anyGate = createEventEditGate({
      matchStatus: 4,
      endAt: at(-1),
      ownPlayerId: 2,
      hasEditOwn: false,
      hasEditAny: true,
    });
    expect(anyGate(event({ player: { id: 9, name: '李四' } }), NOW + 48 * HOUR)).toBe(true);
    expect(anyGate(event({ type: 2 }), NOW + 48 * HOUR)).toBe(true);

    const closed = createEventEditGate({
      matchStatus: 6,
      endAt: at(-1),
      ownPlayerId: 2,
      hasEditOwn: false,
      hasEditAny: true,
    });
    expect(closed(event(), NOW)).toBe(false);
  });
});

describe('deriveMatchDetailState 纯函数契约', () => {
  it('is deterministic for the same injected clock', () => {
    const input = inputFixture({ registration: registrationFixture() });
    expect(deriveMatchDetailState(input)).toEqual(deriveMatchDetailState(input));
  });

  it('echoes the injected now into the patch', () => {
    expect(deriveMatchDetailState(inputFixture()).now).toBe(NOW);
  });

  it('keeps attendance text from the injected attendance', () => {
    const patch = deriveMatchDetailState(
      inputFixture({
        attendance: {
          id: 9,
          playerId: 2,
          status: 0,
          statusLabel: '正常',
          source: 0,
          sourceLabel: '自助签到',
          recordedAt: '2026-07-01T11:00:00+08:00',
        },
      }),
    );
    expect(patch.attendanceText).toContain('正常');
    expect(patch.attendanceText).toContain('自助签到');
  });

  it('derives the admin gate from EVENT_EDIT_ANY in permissions', () => {
    // 门禁布尔由装配 module 从 permissions 现派生，调用方不预消化。
    const patch = deriveMatchDetailState(
      inputFixture({
        permissions: [EVENT_CREATE_OWN, EVENT_EDIT_ANY, EVENT_EDIT_OWN],
        detail: detailFixture({ status: 4, startAt: at(-27), endAt: at(-25) }),
      }),
    );
    expect(patch.canCreateEvent).toBe(true);
  });
});
