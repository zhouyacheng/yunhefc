import { describe, expect, it } from 'vitest';

import { buildPlayerDemoteRequest, playerDemoteError } from './demote';

describe('player demote form', () => {
  it('requires a non-blank reason within 200 characters', () => {
    expect(playerDemoteError('')).toBe('请输入转为外挂原因');
    expect(playerDemoteError('   ')).toBe('请输入转为外挂原因');
    expect(playerDemoteError('误建为正式')).toBeNull();
    expect(playerDemoteError('a'.repeat(200))).toBeNull();
    expect(playerDemoteError('a'.repeat(201))).toBe('转为外挂原因不能超过 200 字');
  });

  it('trims reason before submitting', () => {
    expect(buildPlayerDemoteRequest(' 误建为正式 ')).toEqual({ reason: '误建为正式' });
  });
});
