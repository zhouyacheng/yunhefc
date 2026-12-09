import type { User } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { dashboardVisible } from './access';

function user(status: number): User {
  return { id: 1, name: '球员', status, roles: ['PLAYER'] } as User;
}

describe('dashboardVisible', () => {
  it('requires login, active account and dashboard:view:any', () => {
    expect(dashboardVisible(null, ['dashboard:view:any'])).toBe(false);
    expect(dashboardVisible(user(0), ['dashboard:view:any'])).toBe(false);
    expect(dashboardVisible(user(1), [])).toBe(false);
    expect(dashboardVisible(user(1), ['dashboard:view:any'])).toBe(true);
  });
});
