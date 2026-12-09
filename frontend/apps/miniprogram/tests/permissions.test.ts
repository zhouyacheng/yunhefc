import { describe, expect, it } from 'vitest';
import {
  ATTENDANCE_VIEW_ANY,
  DASHBOARD_VIEW_ANY,
  GROUPING_VIEW_ANY,
  LINEUP_VIEW_ANY,
  MATCH_STATUS_ANY,
  REGISTRATION_CREATE_OWN,
  hasBackendPermission,
  hasPermission,
  isPending,
} from '../miniprogram/utils/permissions';

describe('hasPermission', () => {
  it('matches exact permission codes only', () => {
    expect(hasPermission([REGISTRATION_CREATE_OWN], REGISTRATION_CREATE_OWN)).toBe(true);
    expect(hasPermission([ATTENDANCE_VIEW_ANY], MATCH_STATUS_ANY)).toBe(false);
    expect(hasPermission(null, MATCH_STATUS_ANY)).toBe(false);
  });
});

describe('hasBackendPermission', () => {
  it('ignores C-only permissions and requires at least one backend permission', () => {
    expect(hasBackendPermission([REGISTRATION_CREATE_OWN], ['PLAYER'])).toBe(false);
    expect(hasBackendPermission([DASHBOARD_VIEW_ANY], ['PLAYER'])).toBe(false);
    expect(hasBackendPermission([ATTENDANCE_VIEW_ANY], ['PLAYER'])).toBe(true);
    expect(hasBackendPermission([], [])).toBe(false);
    expect(hasBackendPermission(null, null)).toBe(false);
  });

  it('excludes guests from backend access even with view permissions', () => {
    expect(
      hasBackendPermission([ATTENDANCE_VIEW_ANY, LINEUP_VIEW_ANY, GROUPING_VIEW_ANY], ['GUEST']),
    ).toBe(false);
  });
});

describe('isPending', () => {
  it('treats only status 0 as pending', () => {
    expect(isPending(0)).toBe(true);
    expect(isPending(1)).toBe(false);
    expect(isPending(null)).toBe(false);
  });
});
