import type { User } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { voteVisible } from './access';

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

describe('voteVisible', () => {
  it('requires a logged-in, non-pending account with vote:view:any', () => {
    expect(voteVisible(null, ['vote:view:any'])).toBe(false);
    expect(voteVisible(user(0), ['vote:view:any'])).toBe(false);
    expect(voteVisible(user(1), ['content:view:any'])).toBe(false);
    expect(voteVisible(user(1), ['vote:view:any'])).toBe(true);
  });
});
