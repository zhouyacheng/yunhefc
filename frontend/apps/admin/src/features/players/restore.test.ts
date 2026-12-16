import { describe, expect, it } from 'vitest';

import { DEFAULT_PLAYER_SKILL } from './create';
import {
  buildPlayerRestoreRequest,
  playerRestoreError,
  type PlayerRestoreForm,
} from './restore';

function input(overrides: Partial<PlayerRestoreForm> = {}): PlayerRestoreForm {
  return {
    type: 1,
    password: '',
    reason: '重新入队',
    name: '旧球员',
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

describe('playerRestoreError', () => {
  it('接受留空密码与合法输入', () => {
    expect(playerRestoreError(input())).toBeNull();
    expect(playerRestoreError(input({ password: 'NewPass9!' }))).toBeNull();
    expect(playerRestoreError(input({ type: 0, jersey: null }))).toBeNull();
  });

  it('校验类型与可选密码规则', () => {
    expect(playerRestoreError(input({ type: 2 }))).toBe('请选择球员类型');
    expect(playerRestoreError(input({ password: 'short' }))).toBe('密码需为 8–64 位');
    expect(playerRestoreError(input({ password: 'passwordonly' }))).toBe(
      '密码需同时包含字母和数字',
    );
  });

  it('要求恢复原因非空且不超过 200 字', () => {
    expect(playerRestoreError(input({ reason: '  ' }))).toBe('请输入恢复原因');
    expect(playerRestoreError(input({ reason: 'a'.repeat(201) }))).toBe('恢复原因不能超过 200 字');
    expect(playerRestoreError(input({ reason: 'a'.repeat(200) }))).toBeNull();
  });

  it('复用球员档案校验（姓名/号码/位置/星级）', () => {
    expect(playerRestoreError(input({ name: ' ' }))).toBe('请输入姓名');
    expect(playerRestoreError(input({ jersey: -1 }))).toBe('号码必须为 0–65535 的整数');
    expect(playerRestoreError(input({ thirdPosition: 2 }))).toBe('设置第三位置前请先设置第二位置');
    expect(playerRestoreError(input({ secondaryPosition: 1 }))).toBe('第二位置不能与第一位置相同');
    expect(playerRestoreError(input({ skill: 5.25 }))).toBe('星级必须为 1.00–5.00，最多两位小数');
  });
});

describe('buildPlayerRestoreRequest', () => {
  it('去除首尾空格，空地区与备注转为 null', () => {
    expect(
      buildPlayerRestoreRequest(
        input({ name: ' 旧球员 ', region: ' ', remark: ' ', reason: ' 原因 ' }),
      ),
    ).toEqual({
      type: 1,
      reason: '原因',
      name: '旧球员',
      jersey: 88,
      region: null,
      remark: null,
      position: 1,
      secondaryPosition: null,
      thirdPosition: null,
      skill: 3,
    });
  });

  it('填写密码时提交密码，留空时不携带 password 字段', () => {
    expect(buildPlayerRestoreRequest(input({ password: 'NewPass9!' })).password).toBe('NewPass9!');
    expect('password' in buildPlayerRestoreRequest(input())).toBe(false);
  });

  it('目标类型可改为外挂并提交空号码', () => {
    expect(
      buildPlayerRestoreRequest(
        input({
          type: 0,
          jersey: null,
          position: 2,
          secondaryPosition: 3,
          thirdPosition: null,
          skill: 4.25,
        }),
      ),
    ).toMatchObject({
      type: 0,
      jersey: null,
      position: 2,
      secondaryPosition: 3,
      thirdPosition: null,
      skill: 4.25,
    });
  });
});
