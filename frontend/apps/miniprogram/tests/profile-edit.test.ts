import { describe, expect, it } from 'vitest';

import {
  normalizePositions,
  optionIndexOf,
  optionalPositionOptions,
  validateAvatar,
  validatePositions,
  validateProfile,
} from '../miniprogram/utils/profile-edit';

describe('profile edit helpers', () => {
  it('builds optional position options excluding occupied codes', () => {
    expect(optionalPositionOptions([1, 3])).toEqual([
      { code: null, label: '无' },
      { code: 0, label: '门将' },
      { code: 2, label: '中场' },
    ]);
  });

  it('finds the selected option index with 无 as the first item', () => {
    const options = optionalPositionOptions([0]);
    expect(optionIndexOf(options, null)).toBe(0);
    expect(optionIndexOf(options, 2)).toBe(2);
    expect(optionIndexOf(options, 0)).toBe(0);
  });

  it('normalizes the position hierarchy', () => {
    expect(normalizePositions(2, 2, 3)).toEqual({ secondary: null, third: null });
    expect(normalizePositions(2, 1, 2)).toEqual({ secondary: 1, third: null });
    expect(normalizePositions(2, 1, 3)).toEqual({ secondary: 1, third: 3 });
    expect(normalizePositions(2, null, 3)).toEqual({ secondary: null, third: null });
  });

  it('validates the three ordered positions', () => {
    expect(validatePositions(2, 1, 3)).toBe('');
    expect(validatePositions(2, null, null)).toBe('');
    expect(validatePositions(2, 2, null)).toBe('第二位置不能与第一位置相同');
    expect(validatePositions(2, null, 3)).toBe('设置第三位置前请先设置第二位置');
    expect(validatePositions(2, 1, 2)).toBe('第三位置不能与第一位置相同');
    expect(validatePositions(2, 1, 1)).toBe('第三位置不能与第二位置相同');
  });

  it('validates avatar size and extension', () => {
    expect(validateAvatar(1024, '/tmp/a.jpg')).toBe('');
    expect(validateAvatar(5 * 1024 * 1024 + 1, '/tmp/a.jpg')).toBe('图片不能超过 5MB');
    expect(validateAvatar(1024, '/tmp/a.gif')).toBe('头像仅支持 JPG/PNG/WebP');
    expect(validateAvatar(1024, '/tmp/avatar')).toBe('');
  });

  it('validates profile name and region', () => {
    expect(validateProfile('球员', '上海')).toBe('');
    expect(validateProfile('', '上海')).toBe('请输入姓名');
    expect(validateProfile('a'.repeat(33), '上海')).toBe('姓名最多 32 个字符');
    expect(validateProfile('球员', 'a'.repeat(65))).toBe('地区最多 64 个字符');
  });
});
