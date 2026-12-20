import { describe, expect, it } from 'vitest';

import { CREATOR_EMPTY_TEXT, CREATOR_SYSTEM_TEXT, creatorDisplayText } from './creator';

describe('creatorDisplayText', () => {
  it('prefers the resolved player name', () => {
    expect(creatorDisplayText({ name: '管理员甲', userId: 1 })).toBe('管理员甲');
  });

  it('falls back to the user id when the name is missing', () => {
    expect(creatorDisplayText({ name: null, userId: 12 })).toBe('用户 #12');
    expect(creatorDisplayText({ name: '', userId: 12 })).toBe('用户 #12');
  });

  it('returns the empty placeholder without a creator', () => {
    expect(creatorDisplayText({ name: null, userId: null })).toBe(CREATOR_EMPTY_TEXT);
    expect(creatorDisplayText({})).toBe(CREATOR_EMPTY_TEXT);
    expect(CREATOR_EMPTY_TEXT).toBe('—');
  });

  it('renders the system label before other fields', () => {
    expect(creatorDisplayText({ system: true })).toBe(CREATOR_SYSTEM_TEXT);
    expect(creatorDisplayText({ name: '管理员甲', userId: 1, system: true })).toBe('系统');
  });
});
