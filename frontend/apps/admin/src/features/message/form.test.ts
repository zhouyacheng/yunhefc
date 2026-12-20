import { describe, expect, it } from 'vitest';

import {
  createMessageBody,
  emptyMessageForm,
  messageFormErrors,
  messageFormOf,
  updateMessageBody,
} from './form';

describe('message form', () => {
  it('requires title and content', () => {
    expect(messageFormErrors(emptyMessageForm(), 'create')).toEqual({
      title: '请输入消息标题',
      content: '请输入消息正文',
    });
  });

  it('checks title and content length', () => {
    const form = emptyMessageForm();
    form.title = '标'.repeat(129);
    form.content = '正'.repeat(2001);
    expect(messageFormErrors(form, 'edit')).toEqual({
      title: '标题不能超过 128 字',
      content: '正文不能超过 2000 字',
    });
  });

  it('restricts create and edit status transitions', () => {
    const form = { ...emptyMessageForm(), title: '标题', content: '正文', status: 2 };
    expect(messageFormErrors(form, 'create')).toEqual({
      status: '新建只能保存为草稿或直接发布',
    });
    expect(messageFormErrors(form, 'edit', 1)).toEqual({});
    expect(messageFormErrors(form, 'edit', 0)).toEqual({
      status: '当前状态不支持该流转',
    });
    expect(messageFormErrors({ ...form, status: 0 }, 'edit', 2)).toEqual({
      status: '当前状态不支持该流转',
    });
  });

  it('trims bodies and maps a row back to the form', () => {
    const form = { title: '  标题  ', content: '  正文  ', status: 1 };
    expect(createMessageBody(form)).toEqual({ title: '标题', content: '正文', status: 1 });
    expect(updateMessageBody(form, 1)).toEqual({ title: '标题', content: '正文' });
    expect(updateMessageBody(form, 0)).toEqual({ title: '标题', content: '正文', status: 1 });
    expect(
      messageFormOf({
        id: 1,
        title: '标题',
        content: '正文',
        status: 2,
        statusLabel: 'OFFLINE',
        publishedAt: null,
        createdBy: 1,
        createdByName: '管理员',
        createdAt: '',
        updatedAt: '',
      }),
    ).toEqual({ title: '标题', content: '正文', status: 2 });
  });
});
