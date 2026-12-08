import { describe, expect, it } from 'vitest';

import type {
  AuthUser,
  MatchSummary,
  MyRegistration,
  Notification,
  PlayerView,
} from '../miniprogram/types/api';
import {
  decorateNotification,
  decorateRegistration,
  identityOf,
} from '../miniprogram/utils/profile-view';

const user: AuthUser = {
  id: 7,
  name: '账号名',
  phoneMasked: '139****0000',
  status: 1,
  statusLabel: 'ACTIVE',
  roles: ['PLAYER'],
  createdAt: '2026-11-01T10:00:00+08:00',
  wechatBound: true,
};

const player: PlayerView = {
  id: 1,
  name: '球员',
  jersey: 9,
  type: 1,
  typeLabel: 'PLAYER',
  position: 3,
  // 服务端返回枚举名，页面必须按 code 映射中文
  positionLabel: 'FORWARD',
  skill: 4.5,
  avatarUrl: null,
};

function summary(overrides: Partial<MatchSummary> = {}): MatchSummary {
  return {
    id: 11,
    title: '比赛',
    type: 1,
    typeLabel: 'INTERNAL',
    startAt: '2026-12-06T20:00:00+08:00',
    endAt: '2026-12-06T22:00:00+08:00',
    venue: '聚龙足球场',
    season: '2026',
    homeTeamName: '橙队',
    awayTeamName: '兰队',
    scoreHome: 2,
    scoreAway: 1,
    resultText: '胜',
    status: 0,
    statusLabel: 'SIGNUP_OPEN',
    totalMatchNo: 9,
    seasonMatchNo: 5,
    capacity: 20,
    guestCapacity: 4,
    waitlistCapacity: 3,
    confirmedCount: 10,
    guestCount: 2,
    waitlistCount: 1,
    ...overrides,
  };
}

describe('profile view', () => {
  it('builds identity from player and roles', () => {
    expect(identityOf(user, player)).toMatchObject({
      name: '球员',
      initial: '球',
      roleText: '正式球员',
      phoneMasked: '139****0000',
      jerseyText: '9',
      positionText: '前锋',
      skillText: '4.50',
      remarkText: '',
      pending: false,
    });
    expect(identityOf(user, player).stars.map((star) => star.part)).toEqual([
      'full',
      'full',
      'full',
      'full',
      'half',
    ]);
  });

  it('exposes the player remark for the identity card', () => {
    expect(identityOf(user, { ...player, remark: '老队长' }).remarkText).toBe('老队长');
  });

  it('only displays http(s) avatar URLs', () => {
    expect(identityOf(user, { ...player, avatarUrl: 'oss://key' }).avatarUrl).toBe('');
    expect(
      identityOf(user, { ...player, avatarUrl: 'https://cdn.example.com/a.png' }).avatarUrl,
    ).toBe('https://cdn.example.com/a.png');
  });

  it('marks pending accounts and falls back to the account name', () => {
    const identity = identityOf({ ...user, status: 0, roles: [] }, null);
    expect(identity).toMatchObject({
      name: '账号名',
      roleText: '—',
      jerseyText: '—',
      positionText: '—',
      skillText: '—',
      pending: true,
    });
    expect(identity.stars.map((star) => star.part)).toEqual([
      'empty',
      'empty',
      'empty',
      'empty',
      'empty',
    ]);
  });

  it('decorates notifications with Shanghai time and unread state', () => {
    const item: Notification = {
      id: 3,
      type: 1,
      typeLabel: 'MATCH',
      title: '比赛提醒',
      body: '明天 20:00',
      refType: 'MATCH',
      refId: 11,
      readAt: null,
      createdAt: '2026-12-03T20:00:00+08:00',
    };

    expect(decorateNotification(item)).toMatchObject({
      id: 3,
      timeText: '2026/12/03 20:00',
      unread: true,
      refType: 'MATCH',
      refId: 11,
      linkLabel: '查看比赛',
      linkUrl: '/pages/match-detail/index?id=11',
      invalidate: 'my-registrations',
    });
    expect(decorateNotification({ ...item, readAt: '2026-12-04T10:00:00+08:00' }).unread).toBe(
      false,
    );
  });

  it('maps activity notifications to the activity detail page', () => {
    const item: Notification = {
      id: 4,
      type: 12,
      typeLabel: '活动',
      title: '新活动',
      body: '年终聚餐',
      refType: 'ACTIVITY',
      refId: 21,
      readAt: null,
      createdAt: '2026-12-03T20:00:00+08:00',
    };
    expect(decorateNotification(item)).toMatchObject({
      linkLabel: '查看活动',
      linkUrl: '/pages/activity-detail/index?id=21',
      invalidate: null,
    });
  });

  it('maps content report notifications to the timeline or album', () => {
    const base: Notification = {
      id: 6,
      type: 14,
      typeLabel: '内容举报',
      title: '动态被举报',
      body: '',
      refType: 'CONTENT_POST',
      refId: 33,
      readAt: null,
      createdAt: '2026-12-03T20:00:00+08:00',
    };
    expect(decorateNotification(base)).toMatchObject({
      linkLabel: '查看动态',
      linkUrl: '/pages/posts/index?post=33',
      invalidate: null,
    });
    expect(decorateNotification({ ...base, refType: 'CONTENT_PHOTO', refId: 7001 })).toMatchObject({
      linkLabel: '查看相册',
      linkUrl: '/pages/album-detail/index?id=7001',
      invalidate: null,
    });
  });

  it('maps vote notifications to the vote detail page', () => {
    const base: Notification = {
      id: 8,
      type: 15,
      typeLabel: '投票',
      title: '新投票',
      body: '球衣配色选型',
      refType: 'VOTE',
      refId: 42,
      readAt: null,
      createdAt: '2026-12-03T20:00:00+08:00',
    };
    expect(decorateNotification(base)).toMatchObject({
      linkLabel: '查看投票',
      linkUrl: '/pages/vote-detail/index?id=42',
      invalidate: null,
    });
    expect(decorateNotification({ ...base, type: 16, title: '投票已取消' })).toMatchObject({
      linkUrl: '/pages/vote-detail/index?id=42',
    });
  });

  it('leaves notifications without a known target unlinked', () => {
    expect(
      decorateNotification({
        id: 5,
        type: 9,
        typeLabel: '角色',
        title: '角色变更',
        body: '',
        refType: 'USER',
        refId: 2,
        readAt: null,
        createdAt: '2026-12-03T20:00:00+08:00',
      }),
    ).toMatchObject({ linkLabel: '', linkUrl: '', invalidate: null });
  });

  it('decorates registrations and voids cancelled matches', () => {
    const row: MyRegistration = {
      registration: {
        id: 5,
        type: 1,
        status: 0,
        registeredAt: '2026-12-01T10:00:00+08:00',
        player: { id: 1, name: '球员', jersey: 7, position: 2, skill: 6 },
      },
      match: summary(),
    };

    expect(decorateRegistration(row)).toMatchObject({
      matchId: 11,
      statusText: '已确认',
      statusTone: 'open',
      timeText: '2026/12/06 20:00',
      seasonText: '2026赛季第5场（累计9场）',
      matchStatusText: '报名中',
      matchStatusTone: 'open',
      canCancel: true,
      cancelLabel: '取消报名',
      registrationStatus: 0,
    });

    expect(
      decorateRegistration({ ...row, match: summary({ status: 6, statusLabel: 'CANCELLED' }) }),
    ).toMatchObject({
      statusText: '已作废',
      statusTone: 'closed',
      matchStatusTone: 'cancelled',
      canCancel: false,
    });

    expect(
      decorateRegistration({
        ...row,
        registration: { ...row.registration, status: 1 },
        match: summary({ status: 1 }),
      }),
    ).toMatchObject({ canCancel: true, cancelLabel: '取消候补' });

    expect(
      decorateRegistration({ ...row, match: summary({ status: 2, statusLabel: 'LOCKED' }) }),
    ).toMatchObject({ canCancel: false, cancelLabel: '取消报名' });
  });
});
