import type { User } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { fixedGroupVisible } from './access';

function user(status: number): User {
  return {
    id: 2,
    name: '张伟',
    phoneMasked: '139****0002',
    status,
    statusLabel: status === 0 ? 'PENDING' : 'ACTIVE',
    roles: ['PLAYER'],
    createdAt: '2026-01-01T00:00:00+08:00',
    wechatBound: true,
  };
}

describe('fixedGroupVisible', () => {
  it('requires a logged-in, non-pending account with fixedgroup:view:any', () => {
    expect(fixedGroupVisible(null, ['fixedgroup:view:any'])).toBe(false);
    expect(fixedGroupVisible(user(0), ['fixedgroup:view:any'])).toBe(false);
    expect(fixedGroupVisible(user(1), ['vote:view:any'])).toBe(false);
    expect(fixedGroupVisible(user(1), ['fixedgroup:view:any'])).toBe(true);
  });
});
