import { ApiError } from '@yunhefc/api-client';
import { describe, expect, it } from 'vitest';

import type { VoteFormState } from './form';
import {
  buildVoteCreatePayload,
  buildVoteTextUpdatePayload,
  emptyVoteForm,
  voteFieldErrors,
  voteFormError,
  voteFormErrors,
  voteRowOpen,
} from './form';

const NOW = new Date('2026-11-29T12:00:00+08:00');

function formWith(overrides: Partial<VoteFormState>): VoteFormState {
  return { ...emptyVoteForm(), ...overrides };
}

function validCreateForm(): VoteFormState {
  return formWith({
    title: '队服选型',
    deadlineAt: new Date(NOW.getTime() + 24 * 60 * 60 * 1000),
    maxChoices: 1,
    options: [
      { id: null, label: 'A 款', imageObjectKey: null, previewUrl: null },
      { id: null, label: 'B 款', imageObjectKey: null, previewUrl: null },
    ],
  });
}

describe('voteFormErrors（创建）', () => {
  it('合法表单无错误', () => {
    expect(voteFormErrors(validCreateForm(), NOW, 'create')).toEqual({});
    expect(voteFormError(validCreateForm(), NOW, 'create')).toBeNull();
  });

  it('默认表单为空壳：标题、截止与两个占位选项均报错，且汇总取首个字段', () => {
    const errors = voteFormErrors(emptyVoteForm(), NOW, 'create');
    expect(errors.title).toBe('请输入标题');
    expect(errors.options).toBe('请填写全部选项文字');
    expect(voteFormError(emptyVoteForm(), NOW, 'create')).toBe('请输入标题');
  });

  it('标题超 64 字报错', () => {
    const form = formWith({ ...validCreateForm(), title: '长'.repeat(65) });
    expect(voteFormErrors(form, NOW, 'create').title).toBe('标题不能超过 64 字');
  });

  it('描述超 500 字报错', () => {
    const form = formWith({ ...validCreateForm(), description: '描'.repeat(501) });
    expect(voteFormErrors(form, NOW, 'create').description).toBe('描述不能超过 500 字');
  });

  it('截止时间缺失或不晚于当前报错', () => {
    expect(
      voteFormErrors(formWith({ ...validCreateForm(), deadlineAt: null }), NOW, 'create').deadlineAt,
    ).toBe('请选择截止时间');
    expect(
      voteFormErrors(formWith({ ...validCreateForm(), deadlineAt: NOW }), NOW, 'create').deadlineAt,
    ).toBe('截止时间必须晚于当前时间');
  });

  it('选项数量边界：1 个拒绝、2 个通过、11 个拒绝', () => {
    const option = (label: string) => ({ id: null, label, imageObjectKey: null, previewUrl: null });
    const one = formWith({ ...validCreateForm(), options: [option('甲')] });
    expect(voteFormErrors(one, NOW, 'create').options).toBe('选项至少 2 个');
    const eleven = formWith({
      ...validCreateForm(),
      options: Array.from({ length: 11 }, (_, i) => option(`项${i}`)),
      maxChoices: 2,
    });
    expect(voteFormErrors(eleven, NOW, 'create').options).toBe('选项最多 10 个');
  });

  it('maxChoices 须在 1–选项数内', () => {
    const form = formWith({ ...validCreateForm(), maxChoices: 3 });
    expect(voteFormErrors(form, NOW, 'create').maxChoices).toBe('最多可选数不能大于选项数（2）');
    expect(voteFormErrors(formWith({ ...validCreateForm(), maxChoices: 0 }), NOW, 'create').maxChoices).toBe(
      '最多可选数不能小于 1',
    );
  });

  it('编辑模式不校验截止与 maxChoices，只校验文字', () => {
    const form = formWith({ ...validCreateForm(), deadlineAt: null, maxChoices: 99 });
    expect(voteFormErrors(form, NOW, 'edit')).toEqual({});
  });
});

describe('voteRowOpen', () => {
  it('仅进行中（status=0 且未 closed）可写', () => {
    expect(voteRowOpen({ status: 0, closed: false })).toBe(true);
    expect(voteRowOpen({ status: 0, closed: true })).toBe(false);
    expect(voteRowOpen({ status: 1, closed: true })).toBe(false);
    expect(voteRowOpen({ status: 2, closed: true })).toBe(false);
  });
});

describe('voteFieldErrors', () => {
  it('映射 40001 details 的字段级文案', () => {
    const error = new ApiError({
      status: 400,
      code: 40001,
      message: '参数校验失败',
      data: { details: { title: '标题不能超过 64 字', options: '选项数量须为 2–10 个' } },
    });
    expect(voteFieldErrors(error)).toEqual({
      title: '标题不能超过 64 字',
      options: '选项数量须为 2–10 个',
    });
  });

  it('非 40001 或无 details 返回空', () => {
    expect(
      voteFieldErrors(new ApiError({ status: 409, code: 40901, message: '版本冲突' })),
    ).toEqual({});
    expect(voteFieldErrors(new Error('boom'))).toEqual({});
  });
});

describe('payload builders', () => {
  it('创建载荷裁剪空白、空描述为 null、仅带已上传图键', () => {
    const form = formWith({
      ...validCreateForm(),
      title: ' 队服选型 ',
      description: '  ',
      options: [
        { id: null, label: ' A 款 ', imageObjectKey: 'vote/1/01ABCDEF0123456789ABCDEF.png', previewUrl: 'x' },
        { id: null, label: 'B 款', imageObjectKey: null, previewUrl: null },
      ],
    });
    const payload = buildVoteCreatePayload(form);
    expect(payload.title).toBe('队服选型');
    expect(payload.description).toBeNull();
    expect(payload.options[0]).toEqual({
      label: 'A 款',
      imageObjectKey: 'vote/1/01ABCDEF0123456789ABCDEF.png',
    });
    expect(payload.options[1]).toEqual({ label: 'B 款' });
  });

  it('文字修正载荷按 id 全量给出选项并携带 version', () => {
    const form = formWith({
      ...validCreateForm(),
      options: [
        { id: 11, label: 'A 款（新）', imageObjectKey: 'vote/1/x.png', previewUrl: null },
        { id: 12, label: ' B 款 ', imageObjectKey: null, previewUrl: null },
      ],
    });
    expect(buildVoteTextUpdatePayload(form, 7)).toEqual({
      title: '队服选型',
      description: '',
      options: [
        { id: 11, label: 'A 款（新）' },
        { id: 12, label: 'B 款' },
      ],
      version: 7,
    });
  });
});
