import { passwordError } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import {
  DEFAULT_PLAYER_SKILL,
  buildPlayerCreateRequest,
  playerCreateError,
  type PlayerCreateForm,
} from './create';

function input(overrides: Partial<PlayerCreateForm> = {}): PlayerCreateForm {
  return {
    phone: '13910000001',
    password: 'Passw0rd!',
    type: 1,
    name: '新球员',
    jersey: 88,
    region: '上海',
    remark: '',
    position: 1,
    secondaryPosition: null,
    thirdPosition: null,
    skill: DEFAULT_PLAYER_SKILL,
    ...overrides,
  };
}

describe('passwordError', () => {
  it('接受 8–64 位且含字母和数字的密码', () => {
    expect(passwordError('Passw0rd!')).toBeNull();
    expect(passwordError(`${'a'.repeat(63)}1`)).toBeNull();
  });

  it('拒绝长度越界或缺少字母/数字的密码', () => {
    expect(passwordError('a1')).toBe('密码需为 8–64 位');
    expect(passwordError(`${'a'.repeat(64)}1`)).toBe('密码需为 8–64 位');
    expect(passwordError('passwordonly')).toBe('密码需同时包含字母和数字');
    expect(passwordError('1234567890')).toBe('密码需同时包含字母和数字');
  });
});

describe('playerCreateError', () => {
  it('接受合法输入', () => {
    expect(playerCreateError(input())).toBeNull();
  });

  it('校验手机号、密码与类型', () => {
    expect(playerCreateError(input({ phone: '123' }))).toBe('手机号格式不正确');
    expect(playerCreateError(input({ password: 'short' }))).toBe('密码需为 8–64 位');
    expect(playerCreateError(input({ type: 2 }))).toBe('请选择球员类型');
  });

  it('复用球员档案校验（姓名/位置/星级）', () => {
    expect(playerCreateError(input({ name: '  ' }))).toBe('请输入姓名');
    expect(playerCreateError(input({ thirdPosition: 2 }))).toBe('设置第三位置前请先设置第二位置');
    expect(playerCreateError(input({ secondaryPosition: 1 }))).toBe('第二位置不能与第一位置相同');
    expect(playerCreateError(input({ skill: 5.25 }))).toBe('星级必须为 1.00–5.00，最多两位小数');
  });

  it('外挂球员号码可留空', () => {
    expect(playerCreateError(input({ type: 0, jersey: null }))).toBeNull();
  });
});

describe('buildPlayerCreateRequest', () => {
  it('去除首尾空格，空地区与备注转为 null', () => {
    expect(
      buildPlayerCreateRequest(
        input({ phone: ' 13910000001 ', name: ' 新球员 ', region: ' ', remark: ' ' }),
      ),
    ).toMatchObject({
      phone: '13910000001',
      name: '新球员',
      region: null,
      remark: null,
      password: 'Passw0rd!',
      type: 1,
      jersey: 88,
      position: 1,
    });
  });
});
