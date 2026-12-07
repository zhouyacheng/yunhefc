import { describe, expect, it } from 'vitest';

import { FIXED_GROUP_FIELD_HELP } from './field-help';

describe('fixed group field help', () => {
  it('covers seed and roster fingerprint with summaries and points', () => {
    expect(FIXED_GROUP_FIELD_HELP.map((rule) => rule.title)).toEqual(['随机种子', '名单指纹']);
    for (const rule of FIXED_GROUP_FIELD_HELP) {
      expect(rule.summary.trim()).not.toBe('');
      expect(rule.points.length).toBeGreaterThan(0);
      expect(rule.points.every((point) => point.trim() !== '')).toBe(true);
    }
  });
});
