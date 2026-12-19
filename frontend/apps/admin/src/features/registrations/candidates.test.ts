import type { RegistrationRow } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { activeRegistrationPlayerIds } from './candidates';

function row(playerId: number, status: number): Pick<RegistrationRow, 'player' | 'status'> {
  return {
    player: { id: playerId, name: '测试', position: 0, skill: 3 },
    status,
  };
}

describe('activeRegistrationPlayerIds', () => {
  it('仅已确认与候补占用候选，已取消与已移除可重新补录', () => {
    const ids = activeRegistrationPlayerIds([row(1, 0), row(2, 1), row(3, 2), row(4, 3)]);
    expect([...ids].sort((a, b) => a - b)).toEqual([1, 2]);
  });
});
