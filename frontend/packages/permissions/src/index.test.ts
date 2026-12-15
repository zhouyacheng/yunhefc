import { describe, expect, it } from 'vitest';

import {
  ADMIN_SECTION_PERMISSIONS,
  ADMIN_SECTIONS,
  ALL_PERMISSIONS,
  PERMISSIONS,
  canAccessSection,
  hasBackendPermission,
  hasPermission,
} from './index';

describe('permission catalogue', () => {
  it('exposes the 47 permission codes from 05 §5.1', () => {
    expect(ALL_PERMISSIONS).toHaveLength(47);
    expect(new Set(ALL_PERMISSIONS).size).toBe(47);
    expect(ALL_PERMISSIONS).toContain('attendance:checkin:own');
    expect(ALL_PERMISSIONS).toContain('user:approve:any');
    expect(ALL_PERMISSIONS).toContain('content:manage:any');
    expect(ALL_PERMISSIONS).toContain('vote:view:any');
    expect(ALL_PERMISSIONS).toContain('vote:create:any');
    expect(ALL_PERMISSIONS).toContain('vote:manage:any');
    expect(ALL_PERMISSIONS).toContain('sponsor:manage:any');
    expect(ALL_PERMISSIONS).toContain('fixedgroup:view:any');
    expect(ALL_PERMISSIONS).toContain('fixedgroup:manage:any');
    expect(ALL_PERMISSIONS).toContain('job:manage:any');
    expect(ALL_PERMISSIONS).toContain('dashboard:view:any');
    expect(ALL_PERMISSIONS).toContain('message:manage:any');
    expect(ALL_PERMISSIONS).toContain('stats:manage:any');
  });

  it('uses resource:action:scope for every code', () => {
    for (const code of ALL_PERMISSIONS) {
      expect(code).toMatch(/^[a-z]+:[a-z]+:[a-z]+$/);
    }
  });
});

describe('hasPermission', () => {
  it('accepts an array', () => {
    expect(hasPermission(['match:view:any'], PERMISSIONS.MATCH_VIEW_ANY)).toBe(true);
  });

  it('accepts a Set', () => {
    expect(hasPermission(new Set(['match:view:any']), PERMISSIONS.MATCH_VIEW_ANY)).toBe(true);
  });

  it('returns false when the code is missing or the grant list is empty', () => {
    expect(hasPermission([], PERMISSIONS.MATCH_VIEW_ANY)).toBe(false);
    expect(hasPermission(null, PERMISSIONS.MATCH_VIEW_ANY)).toBe(false);
    expect(hasPermission(undefined, PERMISSIONS.MATCH_VIEW_ANY)).toBe(false);
  });

  it('requires all of several permissions when given a list', () => {
    expect(
      hasPermission(
        ['match:view:any', 'match:edit:any'],
        [PERMISSIONS.MATCH_VIEW_ANY, PERMISSIONS.MATCH_EDIT_ANY],
      ),
    ).toBe(true);
    expect(
      hasPermission(['match:view:any'], [PERMISSIONS.MATCH_VIEW_ANY, PERMISSIONS.MATCH_EDIT_ANY]),
    ).toBe(false);
  });
});

describe('admin sections', () => {
  it('defines every backend section and maps it to 05 §5.1', () => {
    expect(ADMIN_SECTIONS).toHaveLength(18);
    expect(ADMIN_SECTIONS).not.toContain('dashboard');
    expect(Object.keys(ADMIN_SECTION_PERMISSIONS)).toEqual([...ADMIN_SECTIONS]);
    expect(ADMIN_SECTION_PERMISSIONS.matches).toEqual(['match:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.registrations).toEqual(['attendance:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.events).toEqual(['event:edit:any']);
    expect(ADMIN_SECTION_PERMISSIONS.lineup).toEqual(['lineup:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.grouping).toEqual(['grouping:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.players).toEqual(['player:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.roles).toEqual(['role:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.settings).toEqual(['settings:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.jobs).toEqual(['job:manage:any']);
    expect(ADMIN_SECTION_PERMISSIONS.audit).toEqual(['audit:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.invites).toEqual(['invite:manage:any']);
    expect(ADMIN_SECTION_PERMISSIONS.activities).toEqual(['activity:manage:any']);
    expect(ADMIN_SECTION_PERMISSIONS.ledger).toEqual(['ledger:view:any']);
    expect(ADMIN_SECTION_PERMISSIONS.votes).toEqual(['vote:manage:any']);
    expect(ADMIN_SECTION_PERMISSIONS.sponsors).toEqual(['sponsor:manage:any']);
    expect(ADMIN_SECTION_PERMISSIONS.fixedgroups).toEqual(['fixedgroup:manage:any']);
    expect(ADMIN_SECTION_PERMISSIONS.messages).toEqual(['message:manage:any']);
    expect(ADMIN_SECTION_PERMISSIONS.statsimports).toEqual(['stats:manage:any']);
  });

  it('checks the section permission for every section', () => {
    expect(canAccessSection(['attendance:view:any'], 'registrations')).toBe(true);
    expect(canAccessSection(['attendance:view:any'], 'matches')).toBe(false);
  });

  it('separates backend permissions from C-only permissions', () => {
    expect(hasBackendPermission(['registration:create:own'], ['PLAYER'])).toBe(false);
    expect(hasBackendPermission(['activity:signup:own'], ['PLAYER'])).toBe(false);
    expect(hasBackendPermission(['content:create:own'], ['PLAYER'])).toBe(false);
    expect(hasBackendPermission(['dashboard:view:any'], ['PLAYER'])).toBe(false);
    expect(hasBackendPermission(['content:view:any'], ['PLAYER'])).toBe(true);
    expect(hasBackendPermission(['activity:view:any'], ['PLAYER'])).toBe(true);
    expect(hasBackendPermission(['match:view:any'], [])).toBe(true);
    expect(hasBackendPermission([], [])).toBe(false);
  });

  it('excludes guests from backend access even with view permissions', () => {
    expect(
      hasBackendPermission(
        ['attendance:view:any', 'lineup:view:any', 'grouping:view:any'],
        ['GUEST'],
      ),
    ).toBe(false);
    expect(
      hasBackendPermission(
        ['attendance:view:any', 'lineup:view:any', 'grouping:view:any'],
        ['PLAYER'],
      ),
    ).toBe(true);
  });
});
