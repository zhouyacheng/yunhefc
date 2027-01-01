import { describe, expect, it } from 'vitest';

import type { PermissionView, SystemSettings } from './index';
import {
  ATTENDANCE_SOURCE_TEXT,
  activityStatusTone,
  AUTO_CREATE_MATCH_SCORE_KEYS,
  AUTO_CREATE_MATCH_TEMPLATE_LABELS,
  AUTO_CREATE_MATCH_TEXT_KEYS,
  AUTO_CREATE_MATCH_TEXT_LIMITS,
  AUTO_CREATE_MATCH_TYPE_ERROR,
  ATTENDANCE_STATUS_TEXT,
  attendanceSourceText,
  AUDIT_ACTION_TEXT,
  AUDIT_TARGET_TYPE_TEXT,
  auditActionText,
  auditTargetTypeText,
  isEmptySnapshot,
  checkInWindowState,
  emptyPage,
  eventEditWindowOpen,
  eventEntryOpen,
  eventHalfText,
  eventTypeText,
  GROUPING_STRATEGY_TEXT,
  groupPermissions,
  groupingStrategyText,
  groupingTeamName,
  isInternalMatchType,
  isPage,
  matchCancellable,
  matchCapacityError,
  matchDeadlineError,
  deriveMatchDeadlines,
  matchManualToggleable,
  matchPostponable,
  matchRegistrationAddable,
  matchReschedulable,
  matchScheduleError,
  matchScorePairError,
  matchSeasonEditError,
  matchSeasonError,
  matchStatusText,
  matchStatusTone,
  matchTypeText,
  notificationTarget,
  PERMISSION_GROUP_LABELS,
  permissionGroupLabel,
  phoneError,
  passwordError,
  playerApprovable,
  playerConvertible,
  playerDemotable,
  playerDisableable,
  isAccountActive,
  playerRestorable,
  normalizePlayerPositions,
  playerProfileError,
  playerSort,
  remarkError,
  playerStatusText,
  playerStatusTone,
  playerTypeText,
  playerTypeTone,
  readLabel,
  REGISTRATION_STATUS,
  roleCodeError,
  roleNameError,
  MINIPROGRAM_MIN_VERSION_ERROR,
  SETTINGS_FIELD_RULES,
  SETTINGS_KEYS,
  SETTINGS_REGISTRATION_KEYS,
  SETTINGS_TIME_KEYS,
  SKILL_LEVELS,
  formatSkill,
  isValidMiniprogramMinVersion,
  settingsErrors,
  skillAriaLabel,
  skillLevelText,
  skillStarParts,
  toSettingsPayload,
} from './index';

describe('Page helper', () => {
  it('recognizes the 05 pagination shape', () => {
    expect(isPage({ items: [], total: 0, page: 1, pageSize: 10, totalPages: 0 })).toBe(true);
    expect(isPage({ items: [] })).toBe(false);
    expect(isPage(null)).toBe(false);
  });

  it('builds an empty page', () => {
    expect(emptyPage(20)).toEqual({ items: [], total: 0, page: 1, pageSize: 20, totalPages: 0 });
  });
});

describe('enum helpers', () => {
  it('reads the sibling label field', () => {
    expect(readLabel({ status: 4, statusLabel: 'FINISHED' }, 'status')).toBe('FINISHED');
    expect(readLabel({ status: 4 }, 'status')).toBeUndefined();
  });

  it('maps 04 §2.4 match codes to display text', () => {
    expect(matchStatusText(2)).toBe('已锁定');
    expect(matchTypeText(1)).toBe('队内赛');
    expect(matchStatusText(undefined)).toBe('');
  });

  it('maps match statuses to a shared tone', () => {
    expect(matchStatusTone(0)).toBe('open');
    expect(matchStatusTone(1)).toBe('closed');
    expect(matchStatusTone(2)).toBe('locked');
    expect(matchStatusTone(3)).toBe('live');
    expect(matchStatusTone(4)).toBe('finished');
    expect(matchStatusTone(5)).toBe('postponed');
    expect(matchStatusTone(6)).toBe('cancelled');
    expect(matchStatusTone(null)).toBe('closed');
    expect(matchStatusTone(undefined)).toBe('closed');
  });

  it('maps activity statuses to a shared tone', () => {
    expect(activityStatusTone(0)).toBe('open');
    expect(activityStatusTone(1)).toBe('closed');
    expect(activityStatusTone(2)).toBe('finished');
    expect(activityStatusTone(3)).toBe('cancelled');
    expect(activityStatusTone(null)).toBe('cancelled');
    expect(activityStatusTone(undefined)).toBe('cancelled');
  });

  it('recognizes internal and training matches and maps grouping team names', () => {
    expect(isInternalMatchType(1)).toBe(true);
    expect(isInternalMatchType(2)).toBe(true);
    expect(isInternalMatchType(0)).toBe(false);
    expect(isInternalMatchType(undefined)).toBe(false);
    expect(groupingTeamName({ homeTeamName: '橙队', awayTeamName: '兰队' }, 'A')).toBe('橙队');
    expect(groupingTeamName({ homeTeamName: '橙队', awayTeamName: '兰队' }, 'B')).toBe('兰队');
  });

  it('maps grouping strategies to Chinese labels with a safe fallback', () => {
    expect(GROUPING_STRATEGY_TEXT).toEqual({
      0: '按球员星级均衡',
      1: '按位置均衡',
      2: '按固定小组',
    });
    expect(groupingStrategyText(0)).toBe('按球员星级均衡');
    expect(groupingStrategyText(1)).toBe('按位置均衡');
    expect(groupingStrategyText(2)).toBe('按固定小组');
    expect(groupingStrategyText(null)).toBe('—');
    expect(groupingStrategyText(9, 'POSITION_BALANCED')).toBe('POSITION_BALANCED');
  });

  it('exposes registration status codes matching 04 §2.4', () => {
    expect(REGISTRATION_STATUS).toEqual({
      CONFIRMED: 0,
      WAITLISTED: 1,
      CANCELLED: 2,
      REMOVED: 3,
    });
  });

  it('maps attendance codes to display text', () => {
    expect(ATTENDANCE_STATUS_TEXT[0]).toBe('正常');
    expect(ATTENDANCE_STATUS_TEXT[2]).toBe('临时到场');
    expect(ATTENDANCE_SOURCE_TEXT[0]).toBe('自助签到');
    expect(ATTENDANCE_SOURCE_TEXT[2]).toBe('系统');
    expect(attendanceSourceText(0, 1)).toBe('管理员后台辅助签到');
    expect(attendanceSourceText(1, 1)).toBe('管理员后台辅助登记');
    expect(attendanceSourceText(2, 1)).toBe('管理员');
    expect(attendanceSourceText(0, 9)).toBe('');
  });
});

describe('event helpers', () => {
  it('maps 04 §2.4 event codes to display text', () => {
    expect(eventTypeText(0)).toBe('进球');
    expect(eventTypeText(2)).toBe('换人');
    expect(eventTypeText(4)).toBe('红牌');
    expect(eventHalfText(1)).toBe('下半场');
  });

  it('opens event entry only for in-progress or finished matches', () => {
    expect(eventEntryOpen(3)).toBe(true);
    expect(eventEntryOpen(4)).toBe(true);
    expect(eventEntryOpen(2)).toBe(false);
    expect(eventEntryOpen(6)).toBe(false);
  });

  it('allows player edits within 24 hours after the match ends', () => {
    const endAt = '2026-11-15T14:00:00Z';
    expect(eventEditWindowOpen(endAt, Date.parse('2026-11-16T14:00:00Z'))).toBe(true);
    expect(eventEditWindowOpen(endAt, Date.parse('2026-11-16T14:00:01Z'))).toBe(false);
  });
});

describe('match management rules', () => {
  it('requires a 2–4 hour duration', () => {
    expect(matchScheduleError('2026-12-01T12:00:00Z', '2026-12-01T10:00:00Z')).toBe(
      '开始/结束时间相差必须为 2–4 小时',
    );
    expect(matchScheduleError('2026-12-01T12:00:00Z', '2026-12-01T13:59:59Z')).toBe(
      '开始/结束时间相差必须为 2–4 小时',
    );
    expect(matchScheduleError('2026-12-01T12:00:00Z', '2026-12-01T14:00:00Z')).toBeNull();
    expect(matchScheduleError('2026-12-01T12:00:00Z', '2026-12-01T16:00:00Z')).toBeNull();
    expect(matchScheduleError('2026-12-01T12:00:00Z', '2026-12-01T16:00:01Z')).toBe(
      '开始/结束时间相差必须为 2–4 小时',
    );
  });

  it('rejects a start at or before 01:00 Asia/Shanghai', () => {
    // 2026-11-30T17:00Z = 2026-12-01 01:00 北京时间；00:59 与 01:00:01 是边界。
    expect(matchScheduleError('2026-11-30T17:00:00Z', '2026-11-30T19:00:00Z')).toBe(
      '开赛时间必须晚于当天 01:00',
    );
    expect(matchScheduleError('2026-11-30T16:59:00Z', '2026-11-30T18:59:00Z')).toBe(
      '开赛时间必须晚于当天 01:00',
    );
    expect(matchScheduleError('2026-11-30T17:00:01Z', '2026-11-30T19:00:01Z')).toBeNull();
  });

  it('requires capacity to cover confirmed counts', () => {
    expect(
      matchCapacityError({ capacity: 9, guestCapacity: 4, confirmedCount: 10, guestCount: 4 }),
    ).toBe('正式名额不得低于已确认正式人数');
    expect(
      matchCapacityError({ capacity: 10, guestCapacity: 3, confirmedCount: 10, guestCount: 4 }),
    ).toBe('外挂名额不得低于已确认外挂人数');
    expect(
      matchCapacityError({ capacity: 10, guestCapacity: 4, confirmedCount: 10, guestCount: 4 }),
    ).toBeNull();
  });

  it('limits postpone and reschedule to their own states', () => {
    expect([0, 1, 2, 3].every((status) => matchPostponable(status))).toBe(true);
    expect(matchPostponable(4)).toBe(false);
    expect(matchPostponable(5)).toBe(false);
    expect(matchPostponable(6)).toBe(false);
    expect(matchReschedulable(5)).toBe(true);
    expect(matchReschedulable(0)).toBe(false);
  });

  it('rejects cancelling terminal matches', () => {
    expect([0, 1, 2, 3, 5].every((status) => matchCancellable(status))).toBe(true);
    expect(matchCancellable(4)).toBe(false);
    expect(matchCancellable(6)).toBe(false);
    expect(matchCancellable(null)).toBe(false);
    expect(matchCancellable(undefined)).toBe(false);
  });

  it('limits manual/auto toggle to ordinary statuses', () => {
    expect([0, 1, 2, 3, 4].every((status) => matchManualToggleable(status))).toBe(true);
    expect(matchManualToggleable(5)).toBe(false);
    expect(matchManualToggleable(6)).toBe(false);
    expect(matchManualToggleable(null)).toBe(false);
    expect(matchManualToggleable(undefined)).toBe(false);
  });

  it('管理员补录仅开放报名中/报名截止/锁定', () => {
    expect([0, 1, 2].every((status) => matchRegistrationAddable(status))).toBe(true);
    expect(matchRegistrationAddable(3)).toBe(false);
    expect(matchRegistrationAddable(4)).toBe(false);
    expect(matchRegistrationAddable(5)).toBe(false);
    expect(matchRegistrationAddable(6)).toBe(false);
    expect(matchRegistrationAddable(null)).toBe(false);
    expect(matchRegistrationAddable(undefined)).toBe(false);
  });

  it('validates a four-digit season and paired scores', () => {
    expect(matchSeasonError('2026')).toBeNull();
    expect(matchSeasonError('')).toBeNull();
    expect(matchSeasonError('26')).toBe('赛季必须为四位年份');
    expect(matchSeasonError('20266')).toBe('赛季必须为四位年份');
    expect(matchSeasonEditError('2026')).toBeNull();
    expect(matchSeasonEditError('')).toBe('请输入赛季');
    expect(matchSeasonEditError('   ')).toBe('请输入赛季');
    expect(matchSeasonEditError(null)).toBe('请输入赛季');
    expect(matchSeasonEditError('26')).toBe('赛季必须为四位年份');
    expect(matchSeasonEditError('20266')).toBe('赛季必须为四位年份');
    expect(matchScorePairError(1, 0)).toBeNull();
    expect(matchScorePairError(null, null)).toBeNull();
    expect(matchScorePairError(1, null)).toBe('比分必须成对填写');
    expect(matchScorePairError(undefined, 0)).toBe('比分必须成对填写');
  });
});

describe('notification target', () => {
  it('routes MATCH notifications with a refId to the match detail', () => {
    expect(notificationTarget({ refType: 'MATCH', refId: 1005 })).toEqual({
      kind: 'match',
      id: 1005,
    });
  });

  it('routes content report notifications to the post or album', () => {
    expect(notificationTarget({ refType: 'CONTENT_POST', refId: 33 })).toEqual({
      kind: 'post',
      id: 33,
    });
    expect(notificationTarget({ refType: 'CONTENT_PHOTO', refId: 7001 })).toEqual({
      kind: 'album',
      id: 7001,
    });
  });

  it('routes VOTE notifications (types 15/16) to the vote detail', () => {
    expect(notificationTarget({ refType: 'VOTE', refId: 12 })).toEqual({ kind: 'vote', id: 12 });
    expect(notificationTarget({ refType: 'VOTE', refId: null })).toEqual({ kind: 'none' });
  });

  it('treats USER and unknown ref types as read-only', () => {
    expect(notificationTarget({ refType: 'USER', refId: 1002 })).toEqual({ kind: 'none' });
    expect(notificationTarget({ refType: 'OTHER', refId: 1002 })).toEqual({ kind: 'none' });
  });

  it('treats missing or invalid refs as read-only', () => {
    expect(notificationTarget({ refType: 'MATCH', refId: null })).toEqual({ kind: 'none' });
    expect(notificationTarget({ refType: 'MATCH', refId: undefined })).toEqual({ kind: 'none' });
    expect(notificationTarget({ refType: null, refId: 1005 })).toEqual({ kind: 'none' });
    expect(notificationTarget({ refType: 'MATCH', refId: 0 })).toEqual({ kind: 'none' });
    expect(notificationTarget({ refType: 'MATCH', refId: -1 })).toEqual({ kind: 'none' });
  });
});

describe('player management rules', () => {
  const profile = {
    name: '测试球员',
    jersey: 21,
    region: '上海',
    position: 1,
    secondaryPosition: 2,
    thirdPosition: 3,
    skill: 4,
  };

  it('maps player type and account status to display text', () => {
    expect(playerTypeText(0)).toBe('外挂');
    expect(playerTypeText(1)).toBe('正式');
    expect(playerTypeTone(1)).toBe('success');
    expect(playerTypeTone(0)).toBe('info');
    expect(playerTypeTone(undefined)).toBe('info');
    expect(playerStatusText(0)).toBe('待审核');
    expect(playerStatusText(1)).toBe('正常');
    expect(playerStatusText(2)).toBe('已注销');
    expect(playerStatusText(undefined)).toBe('—');
    expect(playerStatusTone(1)).toBe('success');
    expect(playerStatusTone(0)).toBe('warning');
    expect(playerStatusTone(2)).toBe('danger');
  });

  it('maps table sort events to the PLR-05 whitelist', () => {
    expect(playerSort('jersey', 'ascending')).toBe('jersey:asc');
    expect(playerSort('skill', 'descending')).toBe('skill:desc');
    expect(playerSort('region', 'ascending')).toBe('region:asc');
    expect(playerSort('type', 'ascending')).toBe('type:asc');
    expect(playerSort('status', 'descending')).toBe('status:desc');
    expect(playerSort('admin', 'descending')).toBe('admin:desc');
    expect(playerSort('name', 'ascending')).toBe('default');
    expect(playerSort('jersey', null)).toBe('default');
    expect(playerSort(undefined, 'descending')).toBe('default');
  });

  it('validates the PLR-06 profile form', () => {
    expect(playerProfileError(profile)).toBeNull();
    expect(playerProfileError({ ...profile, name: '  ' })).toBe('请输入姓名');
    expect(playerProfileError({ ...profile, name: '球'.repeat(33) })).toBe('姓名最多 32 个字符');
    expect(playerProfileError({ ...profile, jersey: null })).toBeNull();
    expect(playerProfileError({ ...profile, jersey: 65536 })).toBe('号码必须为 0–65535 的整数');
    expect(playerProfileError({ ...profile, region: '沪'.repeat(65) })).toBe('地区最多 64 个字符');
    expect(playerProfileError({ ...profile, remark: '备'.repeat(201) })).toBe(
      '备注最多 200 个字符',
    );
    expect(remarkError('备'.repeat(200))).toBeNull();
    expect(remarkError('备'.repeat(201))).toBe('备注最多 200 个字符');
    expect(remarkError(null)).toBeNull();
    expect(playerProfileError({ ...profile, position: 4 })).toBe('请选择第一位置');
    expect(playerProfileError({ ...profile, secondaryPosition: 4 })).toBe('第二位置必须为 0–3');
    expect(playerProfileError({ ...profile, thirdPosition: 4 })).toBe('第三位置必须为 0–3');
    expect(playerProfileError({ ...profile, secondaryPosition: 1 })).toBe(
      '第二位置不能与第一位置相同',
    );
    expect(playerProfileError({ ...profile, secondaryPosition: null, thirdPosition: 3 })).toBe(
      '设置第三位置前请先设置第二位置',
    );
    expect(playerProfileError({ ...profile, thirdPosition: 1 })).toBe('第三位置不能与第一位置相同');
    expect(playerProfileError({ ...profile, thirdPosition: 2 })).toBe('第三位置不能与第二位置相同');
    expect(
      playerProfileError({ ...profile, secondaryPosition: null, thirdPosition: null }),
    ).toBeNull();
    expect(playerProfileError({ ...profile, skill: 4.25 })).toBeNull();
    expect(playerProfileError({ ...profile, skill: 1 })).toBeNull();
    expect(playerProfileError({ ...profile, skill: 5 })).toBeNull();
    expect(playerProfileError({ ...profile, skill: 0.99 })).toBe(
      '星级必须为 1.00–5.00，最多两位小数',
    );
    expect(playerProfileError({ ...profile, skill: 5.01 })).toBe(
      '星级必须为 1.00–5.00，最多两位小数',
    );
    expect(playerProfileError({ ...profile, skill: 4.256 })).toBe(
      '星级必须为 1.00–5.00，最多两位小数',
    );
  });

  it('normalizes the three ordered positions', () => {
    expect(normalizePlayerPositions(2, 2, 3)).toEqual({ secondary: null, third: null });
    expect(normalizePlayerPositions(2, 1, 2)).toEqual({ secondary: 1, third: null });
    expect(normalizePlayerPositions(2, 1, 3)).toEqual({ secondary: 1, third: 3 });
    expect(normalizePlayerPositions(2, null, 3)).toEqual({ secondary: null, third: null });
  });

  it('renders skill with half-star granularity', () => {
    expect(SKILL_LEVELS).toHaveLength(9);
    expect(SKILL_LEVELS[0]).toEqual({ code: 1, label: '1 星', min: 1, max: 1.5 });
    expect(SKILL_LEVELS[7]).toEqual({ code: 8, label: '4 星半', min: 4.5, max: 5 });
    expect(SKILL_LEVELS[8]).toEqual({ code: 9, label: '5 星', min: 5, max: 5 });
    expect(skillStarParts(4.01)).toEqual(['full', 'full', 'full', 'full', 'empty']);
    expect(skillStarParts(4.49)).toEqual(['full', 'full', 'full', 'full', 'empty']);
    expect(skillStarParts(4.5)).toEqual(['full', 'full', 'full', 'full', 'half']);
    expect(skillStarParts(4.99)).toEqual(['full', 'full', 'full', 'full', 'half']);
    expect(skillStarParts(5)).toEqual(['full', 'full', 'full', 'full', 'full']);
    expect(formatSkill(4)).toBe('4.00');
    expect(formatSkill(4.25)).toBe('4.25');
    expect(skillAriaLabel(4.25)).toBe('星级 4.25/5');
    expect(skillLevelText(4.01)).toBe('4 星');
    expect(skillLevelText(4.49)).toBe('4 星');
    expect(skillLevelText(4.5)).toBe('4 星半');
    expect(skillLevelText(4.99)).toBe('4 星半');
    expect(skillLevelText(5)).toBe('5 星');
  });

  it('limits lifecycle actions to their source states', () => {
    expect(playerApprovable({ status: 0 })).toBe(true);
    expect(playerApprovable({ status: 1 })).toBe(false);
    expect(playerConvertible({ status: 1, type: 0 })).toBe(true);
    expect(playerConvertible({ status: 1, type: 1 })).toBe(false);
    expect(playerConvertible({ status: 0, type: 0 })).toBe(false);
    expect(playerDemotable({ status: 1, type: 1 })).toBe(true);
    expect(playerDemotable({ status: 1, type: 0 })).toBe(false);
    expect(playerDemotable({ status: 2, type: 1 })).toBe(false);
    expect(playerDisableable({ status: 1 })).toBe(true);
    expect(playerDisableable({ status: 2 })).toBe(false);
    expect(playerRestorable({ status: 2 })).toBe(true);
    expect(playerRestorable({ status: 1 })).toBe(false);
    expect(playerRestorable({ status: 0 })).toBe(false);
    expect(isAccountActive(1)).toBe(true);
    expect(isAccountActive(0)).toBe(false);
    expect(isAccountActive(2)).toBe(false);
    expect(isAccountActive(null)).toBe(false);
  });

  it('validates AUTH-11 phone format', () => {
    expect(phoneError('13910000001')).toBeNull();
    expect(phoneError(' 13910000001 ')).toBeNull();
    expect(phoneError('23910000001')).toBe('手机号格式不正确');
    expect(phoneError('1391000000')).toBe('手机号格式不正确');
  });

  it('validates AUTH-01/03 password policy', () => {
    expect(passwordError('Passw0rd!')).toBeNull();
    expect(passwordError('a1')).toBe('密码需为 8–64 位');
    expect(passwordError('passwordonly')).toBe('密码需同时包含字母和数字');
    expect(passwordError('1234567890')).toBe('密码需同时包含字母和数字');
  });
});

describe('check-in window', () => {
  // 2026-11-15 20:00 Asia/Shanghai = 12:00Z；截止/锁定在前一天 20:00/20:01，窗口为当天 00:00–23:59。
  const match = {
    startAt: '2026-11-15T12:00:00Z',
    signupDeadline: '2026-11-14T12:00:00Z',
    cancelLock: '2026-11-14T12:01:00Z',
  };

  it('opens at match-day start and closes at end of match day', () => {
    expect(checkInWindowState(match, Date.parse('2026-11-14T15:59:59Z'))).toBe('before');
    expect(checkInWindowState(match, Date.parse('2026-11-14T16:00:00Z'))).toBe('open');
    expect(checkInWindowState(match, Date.parse('2026-11-15T15:59:59Z'))).toBe('open');
    expect(checkInWindowState(match, Date.parse('2026-11-15T16:00:00Z'))).toBe('after');
  });

  it('clamps an early-morning window to signup deadline and lock', () => {
    // 2026-11-16 01:30 Asia/Shanghai = 17:30Z；当天 00:00 早于当日锁定，窗口顺延到 01:00。
    const early = {
      startAt: '2026-11-15T17:30:00Z',
      signupDeadline: '2026-11-15T16:00:00Z',
      cancelLock: '2026-11-15T17:00:00Z',
    };
    expect(checkInWindowState(early, Date.parse('2026-11-15T16:59:59Z'))).toBe('before');
    expect(checkInWindowState(early, Date.parse('2026-11-15T17:00:00Z'))).toBe('open');
    expect(checkInWindowState(early, Date.parse('2026-11-16T15:59:59Z'))).toBe('open');
  });

  it('defers to a signup deadline later than the lock', () => {
    const lateDeadline = {
      startAt: '2026-11-15T12:00:00Z',
      signupDeadline: '2026-11-15T05:00:00Z',
      cancelLock: '2026-11-15T04:00:00Z',
    };
    expect(checkInWindowState(lateDeadline, Date.parse('2026-11-15T04:59:59Z'))).toBe('before');
    expect(checkInWindowState(lateDeadline, Date.parse('2026-11-15T05:00:00Z'))).toBe('open');
  });
});

describe('role permissions', () => {
  const CODES = [
    'activity:manage:any',
    'activity:signup:own',
    'activity:view:any',
    'attendance:checkin:own',
    'attendance:mark:any',
    'attendance:view:any',
    'audit:view:any',
    'content:create:own',
    'content:delete:any',
    'content:manage:any',
    'content:view:any',
    'dashboard:view:any',
    'event:create:own',
    'event:delete:any',
    'event:edit:any',
    'event:edit:own',
    'fixedgroup:manage:any',
    'fixedgroup:view:any',
    'grouping:generate:any',
    'grouping:view:any',
    'invite:create:match',
    'invite:manage:any',
    'job:manage:any',
    'ledger:manage:any',
    'ledger:view:any',
    'lineup:edit:any',
    'lineup:view:any',
    'match:create:any',
    'match:edit:any',
    'match:status:any',
    'match:view:any',
    'message:manage:any',
    'player:edit:any',
    'player:edit:own',
    'player:view:any',
    'registration:create:own',
    'registration:remove:any',
    'role:manage:any',
    'role:view:any',
    'settings:manage:any',
    'settings:view:any',
    'sponsor:manage:any',
    'stats:manage:any',
    'user:approve:any',
    'vote:create:any',
    'vote:manage:any',
    'vote:view:any',
  ];

  function permission(code: string, resource = code.split(':')[0] ?? ''): PermissionView {
    return { id: CODES.indexOf(code) + 1, code, name: code, resource, action: '', scope: '' };
  }

  it('maps the 47 permission codes into the 17 B08 groups', () => {
    expect(CODES).toHaveLength(47);

    const groups = groupPermissions(CODES.map((code) => permission(code)));

    expect(groups.map((group) => group.label)).toEqual([...PERMISSION_GROUP_LABELS]);
    expect(groups.reduce((count, group) => count + group.items.length, 0)).toBe(47);
    expect(groups.find((group) => group.label === '比赛')?.items).toHaveLength(4);
    expect(groups.find((group) => group.label === '球员/权限')?.items).toHaveLength(9);
    expect(groups.find((group) => group.label === '活动')?.items).toHaveLength(3);
    expect(groups.find((group) => group.label === '账本')?.items).toHaveLength(2);
    expect(groups.find((group) => group.label === '内容')?.items).toHaveLength(4);
    expect(groups.find((group) => group.label === '投票')?.items).toHaveLength(3);
    expect(groups.find((group) => group.label === '赞助')?.items).toHaveLength(1);
    expect(groups.find((group) => group.label === '固定小组')?.items).toHaveLength(2);
    expect(groups.find((group) => group.label === '消息中心')?.items).toHaveLength(1);
    expect(groups.find((group) => group.label === '球队看板')?.items).toHaveLength(1);
    expect(groups.find((group) => group.label === '定时任务')?.items).toHaveLength(1);
    expect(groups.find((group) => group.label === '历史排行榜')?.items).toHaveLength(1);
  });

  it('falls back to the resource for unknown permission codes and keeps it last', () => {
    const groups = groupPermissions([
      permission('match:view:any'),
      permission('custom:do:any'),
      permission('custom:view:any'),
    ]);

    expect(permissionGroupLabel('custom:do:any', 'custom')).toBe('custom');
    expect(permissionGroupLabel('custom:do:any')).toBe('custom');
    // resource 优先于 code 首段：未知 code 仍按后端 resource 归组。
    expect(permissionGroupLabel('custom:do:any', 'audit')).toBe('球员/权限');
    expect(permissionGroupLabel('audit:view:any', 'audit')).toBe('球员/权限');
    expect(groups.map((group) => group.label)).toEqual(['比赛', 'custom']);
    expect(groups[1]?.items.map((item) => item.code)).toEqual(['custom:do:any', 'custom:view:any']);
  });

  it('validates role code and name like ROL-02', () => {
    expect(roleCodeError('COACH')).toBeNull();
    expect(roleCodeError(' E2E_123 ')).toBeNull();
    expect(roleCodeError('')).toBe('请输入角色编码');
    expect(roleCodeError('A')).toBe('角色编码仅限大写字母、数字和下划线，以字母开头，长度 2–32');
    expect(roleCodeError('coach')).toBe(
      '角色编码仅限大写字母、数字和下划线，以字母开头，长度 2–32',
    );
    expect(roleCodeError('1COACH')).toBe(
      '角色编码仅限大写字母、数字和下划线，以字母开头，长度 2–32',
    );
    expect(roleCodeError('_COACH')).toBe(
      '角色编码仅限大写字母、数字和下划线，以字母开头，长度 2–32',
    );
    expect(roleCodeError('A'.repeat(33))).toBe(
      '角色编码仅限大写字母、数字和下划线，以字母开头，长度 2–32',
    );

    expect(roleNameError('教练')).toBeNull();
    expect(roleNameError('角'.repeat(64))).toBeNull();
    expect(roleNameError('  ')).toBe('请输入角色名称');
    expect(roleNameError('角'.repeat(65))).toBe('角色名称最多 64 个字符');
  });
});

describe('system settings', () => {
  const valid: SystemSettings = {
    maxPlayers: 30,
    maxGuests: 4,
    maxWaitlist: 2,
    autoCreateMatch: true,
    autoGrouping: true,
    autoCreateMatchTitle: '橙队VS兰队',
    autoCreateMatchVenue: '聚龙足球场',
    autoCreateMatchHomeTeam: '橙队',
    autoCreateMatchAwayTeam: '兰队',
    autoCreateMatchFormat: '8人制',
    autoCreateMatchType: 1,
    autoCreateMatchTypeLabel: 'INTERNAL',
    autoCreateMatchIncludeGuests: true,
    autoCreateMatchScoreHome: 0,
    autoCreateMatchScoreAway: 0,
    signupDeadlineTime: '20:00',
    cancelLockTime: '20:01',
    dashboardCharts: {
      members: true,
      positions: true,
      goals: true,
      monthlyGoals: true,
      registrations: true,
      regions: true,
      ledger: true,
    },
    homeMenus: {
      activities: true,
      ledger: true,
      posts: true,
      sponsors: true,
      votes: true,
      dashboard: true,
      leaderboards: true,
      cooperation: true,
      fixedGroups: true,
      groupingRules: true,
    },
    miniprogramMinVersion: '',
  };

  it('exposes the 3 registration keys', () => {
    expect(SETTINGS_KEYS).toHaveLength(3);
    expect(SETTINGS_REGISTRATION_KEYS).toHaveLength(3);
  });

  it('accepts the valid baseline and the inclusive bounds', () => {
    expect(settingsErrors(valid)).toEqual({});
    for (const key of SETTINGS_KEYS) {
      const rule = SETTINGS_FIELD_RULES[key];
      expect(settingsErrors({ ...valid, [key]: rule.min })[key]).toBeUndefined();
      expect(settingsErrors({ ...valid, [key]: rule.max })[key]).toBeUndefined();
      expect(settingsErrors({ ...valid, [key]: rule.min - 1 })[key]).toBe(
        `${rule.messageLabel}必须在 ${rule.min}-${rule.max} 之间`,
      );
      expect(settingsErrors({ ...valid, [key]: rule.max + 1 })[key]).toBe(
        `${rule.messageLabel}必须在 ${rule.min}-${rule.max} 之间`,
      );
    }
  });

  it('rejects empty and non-integer values for every field', () => {
    for (const key of SETTINGS_KEYS) {
      expect(settingsErrors({ ...valid, [key]: null })).toEqual({ [key]: '必须填写整数' });
      expect(settingsErrors({ ...valid, [key]: undefined })).toEqual({ [key]: '必须填写整数' });
      expect(settingsErrors({ ...valid, [key]: valid[key] + 0.5 })).toEqual({
        [key]: '必须为整数',
      });
    }
    expect(settingsErrors({ ...valid, maxPlayers: Number.NaN })).toEqual({
      maxPlayers: '必须为整数',
    });
  });

  it('turns a validated form into the full SET-02 payload without read-only label', () => {
    const { autoCreateMatchTypeLabel: _label, ...payload } = valid;
    expect(toSettingsPayload(valid)).toStrictEqual(payload);
    expect(toSettingsPayload(valid)).not.toHaveProperty('autoCreateMatchTypeLabel');
    expect(toSettingsPayload({ ...valid, autoCreateMatch: false })).toStrictEqual({
      ...payload,
      autoCreateMatch: false,
    });
    expect(toSettingsPayload({ ...valid, autoGrouping: false })).toStrictEqual({
      ...payload,
      autoGrouping: false,
    });
  });

  it('validates deadline time format and ordering', () => {
    expect(SETTINGS_TIME_KEYS).toEqual(['signupDeadlineTime', 'cancelLockTime']);
    expect(settingsErrors({ ...valid, signupDeadlineTime: '19:00', cancelLockTime: '20:01' })).toEqual({});
    expect(settingsErrors({ ...valid, signupDeadlineTime: '20:01', cancelLockTime: '20:01' })).toEqual({});
    expect(settingsErrors({ ...valid, signupDeadlineTime: '7:00' })).toEqual({
      signupDeadlineTime: '报名截止时刻必须为 HH:mm 格式',
    });
    expect(settingsErrors({ ...valid, cancelLockTime: '24:00' })).toEqual({
      cancelLockTime: '报名锁定时刻必须为 HH:mm 格式',
    });
    expect(settingsErrors({ ...valid, signupDeadlineTime: '' })).toEqual({
      signupDeadlineTime: '报名截止时刻必须为 HH:mm 格式',
    });
    expect(settingsErrors({ ...valid, signupDeadlineTime: '21:00', cancelLockTime: '20:00' })).toEqual({
      signupDeadlineTime: '报名截止时刻不能晚于报名锁定时刻',
    });
  });

  it('validates auto create match template fields', () => {
    expect(settingsErrors(valid)).toEqual({});

    for (const key of AUTO_CREATE_MATCH_TEXT_KEYS) {
      const label = AUTO_CREATE_MATCH_TEMPLATE_LABELS[key];
      expect(settingsErrors({ ...valid, [key]: '   ' })).toEqual({ [key]: `${label}不能为空` });
      const max = AUTO_CREATE_MATCH_TEXT_LIMITS[key];
      expect(settingsErrors({ ...valid, [key]: '名'.repeat(max) })).toEqual({});
      expect(settingsErrors({ ...valid, [key]: '名'.repeat(max + 1) })).toEqual({
        [key]: `${label}不能超过 ${max} 个字符`,
      });
    }

    expect(settingsErrors({ ...valid, autoCreateMatchType: 2 })).toEqual({});
    for (const type of [0, 3, 1.5]) {
      expect(settingsErrors({ ...valid, autoCreateMatchType: type })).toEqual({
        autoCreateMatchType: AUTO_CREATE_MATCH_TYPE_ERROR,
      });
    }

    for (const key of AUTO_CREATE_MATCH_SCORE_KEYS) {
      const label = AUTO_CREATE_MATCH_TEMPLATE_LABELS[key];
      const rangeError = `${label}必须在 0-255 之间`;
      expect(settingsErrors({ ...valid, [key]: 255 })).toEqual({});
      expect(settingsErrors({ ...valid, [key]: -1 })).toEqual({ [key]: rangeError });
      expect(settingsErrors({ ...valid, [key]: 256 })).toEqual({ [key]: rangeError });
      expect(settingsErrors({ ...valid, [key]: 1.5 })).toEqual({ [key]: rangeError });
      expect(settingsErrors({ ...valid, [key]: null })).toEqual({ [key]: rangeError });
    }
  });

  it('validates miniprogram minimum version format', () => {
    expect(isValidMiniprogramMinVersion('')).toBe(true);
    expect(isValidMiniprogramMinVersion('1.2.0')).toBe(true);
    expect(isValidMiniprogramMinVersion('999.0.12')).toBe(true);
    for (const value of ['1.2', 'v1.2.0', '1.02.0', '1.2.3.4', '1.1000.0', ' 1.2.0']) {
      expect(isValidMiniprogramMinVersion(value)).toBe(false);
      expect(settingsErrors({ ...valid, miniprogramMinVersion: value })).toEqual({
        miniprogramMinVersion: MINIPROGRAM_MIN_VERSION_ERROR,
      });
    }
    expect(settingsErrors({ ...valid, miniprogramMinVersion: '1.2.0' })).toEqual({});
    expect(toSettingsPayload({ ...valid, miniprogramMinVersion: '1.2.0' }).miniprogramMinVersion).toBe(
      '1.2.0',
    );
  });
});

describe('match deadline validation', () => {
  it('derives previous-day Shanghai deadlines from configured times', () => {
    expect(deriveMatchDeadlines('2026-12-01T12:00:00Z', '19:15', '19:45')).toEqual({
      signupDeadline: '2026-11-30T11:15:00.000Z',
      cancelLock: '2026-11-30T11:45:00.000Z',
    });
    expect(deriveMatchDeadlines('2026-12-01T18:00:00Z', '20:00', '20:01')).toEqual({
      signupDeadline: '2026-12-01T12:00:00.000Z',
      cancelLock: '2026-12-01T12:01:00.000Z',
    });
    expect(deriveMatchDeadlines('2026-12-01T12:00:00Z', '7:00', '20:01')).toBeNull();
    expect(deriveMatchDeadlines('bad', '20:00', '20:01')).toBeNull();
  });

  it('enforces deadline <= lock < start', () => {
    expect(
      matchDeadlineError('2026-12-01T12:00:00Z', '2026-11-30T10:00:00Z', '2026-11-30T10:01:00Z'),
    ).toBeNull();
    expect(
      matchDeadlineError('2026-12-01T12:00:00Z', '2026-11-30T11:00:00Z', '2026-11-30T10:00:00Z'),
    ).toBe('报名截止时间不能晚于报名锁定时间');
    expect(
      matchDeadlineError('2026-12-01T12:00:00Z', '2026-11-30T10:00:00Z', '2026-12-01T12:00:00Z'),
    ).toBe('报名锁定时间必须早于开赛时间');
    expect(matchDeadlineError('2026-12-01T12:00:00Z', null, '2026-11-30T10:01:00Z')).toBe(
      '请选择报名截止时间与报名锁定时间',
    );
  });
});

describe('audit labels', () => {
  it('maps all 78 actions and 21 target types', () => {
    expect(Object.keys(AUDIT_ACTION_TEXT)).toHaveLength(78);
    expect(Object.keys(AUDIT_TARGET_TYPE_TEXT)).toHaveLength(21);
    expect(auditActionText('PLAYER_DEMOTE')).toBe('正式转外挂');
    expect(auditActionText('SETTINGS_UPDATE')).toBe('修改系统设置');
    expect(auditActionText('USER_RESTORE')).toBe('恢复用户');
    expect(auditActionText('ACCOUNT_REACTIVATE')).toBe('账号重新入队');
    expect(auditActionText('grouping.generate')).toBe('生成分组');
    expect(auditActionText('MATCH_DELETE')).toBe('删除比赛');
    expect(auditActionText('ACTIVITY_STATUS_CHANGE')).toBe('修改活动状态');
    expect(auditActionText('ACTIVITY_AUTO_STATUS_CHANGE')).toBe('自动流转活动状态');
    expect(auditActionText('ACTIVITY_SIGNUP_ADD')).toBe('补录活动报名');
    expect(auditActionText('REGISTRATION_ADD')).toBe('补录报名');
    expect(auditActionText('ATTENDANCE_TEMP_REMOVE')).toBe('移除临时到场');
    expect(auditActionText('ACTIVITY_DELETE')).toBe('删除活动');
    expect(auditActionText('ACTIVITY_SHARE')).toBe('分享活动');
    expect(auditActionText('LEDGER_CREATE')).toBe('创建账本流水');
    expect(auditActionText('VOTE_CREATE')).toBe('创建投票');
    expect(auditActionText('VOTE_DEADLINE')).toBe('修改投票截止时间');
    expect(auditActionText('VOTE_DELETE')).toBe('删除投票');
    expect(auditActionText('SPONSOR_CREATE')).toBe('创建赞助商');
    expect(auditActionText('SPONSOR_MOVE')).toBe('调整赞助商顺序');
    expect(auditActionText('SPONSOR_DELETE')).toBe('删除赞助商');
    expect(auditActionText('MESSAGE_CREATE')).toBe('创建公共消息');
    expect(auditActionText('MESSAGE_UPDATE')).toBe('编辑公共消息');
    expect(auditActionText('MESSAGE_DELETE')).toBe('删除公共消息');
    expect(auditActionText('STATS_IMPORT_CREATE')).toBe('创建历史排行榜数据');
    expect(auditActionText('STATS_IMPORT_UPDATE')).toBe('编辑历史排行榜数据');
    expect(auditActionText('STATS_IMPORT_DELETE')).toBe('删除历史排行榜数据');
    expect(auditActionText('SCHEDULED_JOB_UPDATE')).toBe('修改定时任务');
    expect(auditActionText('FIXED_GROUP_GENERATE')).toBe('生成固定小组');
    expect(auditActionText('FIXED_GROUP_ADJUST')).toBe('调整固定小组');
    expect(auditActionText('FIXED_GROUP_PUBLISH')).toBe('公示固定小组');
    expect(auditActionText('FIXED_GROUP_SWAP')).toBe('互换固定小组');
    expect(auditTargetTypeText('SCHEDULED_JOB')).toBe('定时任务');
    expect(auditTargetTypeText('FIXED_GROUP_CYCLE')).toBe('固定小组周期');
    expect(auditTargetTypeText('SPONSOR')).toBe('赞助商');
    expect(auditTargetTypeText('MESSAGE')).toBe('公共消息');
    expect(auditTargetTypeText('STATS_IMPORT')).toBe('历史排行榜数据');
    expect(auditTargetTypeText('team_match')).toBe('队内赛');
    expect(auditTargetTypeText('ACTIVITY')).toBe('活动');
    expect(auditTargetTypeText('LEDGER_ENTRY')).toBe('账本流水');
    expect(auditTargetTypeText('VOTE')).toBe('投票');
    expect(auditTargetTypeText('SETTINGS')).toBe('系统设置');
  });

  it('falls back to the raw code for unknown values', () => {
    expect(auditActionText('E2E_UNKNOWN_ACTION')).toBe('E2E_UNKNOWN_ACTION');
    expect(auditTargetTypeText('UNKNOWN_TARGET')).toBe('UNKNOWN_TARGET');
  });

  it('treats null and empty objects as empty snapshots', () => {
    expect(isEmptySnapshot(null)).toBe(true);
    expect(isEmptySnapshot(undefined)).toBe(true);
    expect(isEmptySnapshot({})).toBe(true);
    expect(isEmptySnapshot({ phone: '139****0001' })).toBe(false);
    expect(isEmptySnapshot(0)).toBe(false);
  });
});
