import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import type { Registration } from '../miniprogram/types/api';

const mocks = vi.hoisted(() => ({
  signupMatch: vi.fn(),
  cancelMyRegistration: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => mocks);

import { subscribe } from '../miniprogram/utils/invalidation';
import { ApiError } from '../miniprogram/utils/request';
import { cancel, confirmCancel, signup } from '../miniprogram/utils/registration-writes';

const CONFLICT = new ApiError(40901, '比赛信息已更新，请刷新后重试', 409);

const myRegistrations = subscribe('my-registrations');

function registration(status: number): Registration {
  return {
    id: 11,
    playerId: 2,
    type: 1,
    status,
    registeredAt: '2026-01-01T09:00:00Z',
    active: true,
  };
}

beforeEach(() => {
  for (const mock of Object.values(mocks)) {
    mock.mockReset();
  }
  myRegistrations.consume();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('signup', () => {
  it('toasts 报名成功 and invalidates my registrations', async () => {
    mocks.signupMatch.mockResolvedValue(registration(0));

    await expect(signup(7)).resolves.toEqual({ ok: true, patch: {}, toast: '报名成功' });
    expect(mocks.signupMatch).toHaveBeenCalledWith(7);
    expect(myRegistrations.consume()).toBe(true);
  });

  it('toasts 已加入候补 for a waitlisted registration', async () => {
    mocks.signupMatch.mockResolvedValue(registration(1));

    await expect(signup(7)).resolves.toMatchObject({ toast: '已加入候补' });
  });

  it('returns no toast in silent mode', async () => {
    mocks.signupMatch.mockResolvedValue(registration(0));

    await expect(signup(7, { silent: true })).resolves.toMatchObject({ toast: '' });
  });

  it('reloads on a version conflict', async () => {
    mocks.signupMatch.mockRejectedValue(CONFLICT);

    await expect(signup(7)).resolves.toEqual({
      ok: false,
      error: '比赛信息已更新，请刷新后重试',
      reload: true,
      refreshEventId: null,
    });
    expect(myRegistrations.consume()).toBe(false);
  });

  it('keeps the page without reload for other failures', async () => {
    mocks.signupMatch.mockRejectedValue(new Error('网络异常'));

    await expect(signup(7)).resolves.toEqual({
      ok: false,
      error: '网络异常',
      reload: false,
      refreshEventId: null,
    });
  });

  it('falls back to the action text for non-Error rejections', async () => {
    mocks.signupMatch.mockRejectedValue('boom');

    await expect(signup(7)).resolves.toMatchObject({ error: '报名失败，请稍后重试' });
  });
});

describe('cancel', () => {
  it('reports a plain cancellation as the post-reload message', async () => {
    mocks.cancelMyRegistration.mockResolvedValue({ promoted: false, cancelled: true });

    await expect(cancel({ matchId: 7, cancelledStatus: 0 })).resolves.toEqual({
      ok: true,
      patch: { actionMessage: '已取消报名' },
      toast: '',
    });
    expect(mocks.cancelMyRegistration).toHaveBeenCalledWith(7);
    expect(myRegistrations.consume()).toBe(true);
  });

  it('uses the waitlist wording when a waitlisted registration is cancelled', async () => {
    mocks.cancelMyRegistration.mockResolvedValue({ promoted: false, cancelled: true });

    await expect(cancel({ matchId: 7, cancelledStatus: 1 })).resolves.toMatchObject({
      patch: { actionMessage: '已取消候补' },
    });
  });

  it('reports the promotion from REG-02', async () => {
    mocks.cancelMyRegistration.mockResolvedValue({ promoted: true, cancelled: true });

    await expect(cancel({ matchId: 7, cancelledStatus: 0 })).resolves.toMatchObject({
      patch: { actionMessage: '已取消报名，候补球员已递补为正式报名' },
    });
  });

  it('reloads on a conflict', async () => {
    mocks.cancelMyRegistration.mockRejectedValue(CONFLICT);

    await expect(cancel({ matchId: 7, cancelledStatus: 0 })).resolves.toEqual({
      ok: false,
      error: '比赛信息已更新，请刷新后重试',
      reload: true,
      refreshEventId: null,
    });
  });
});

describe('confirmCancel', () => {
  function stubModal(behavior: 'confirm' | 'cancel' | 'fail'): Record<string, unknown> {
    return {
      showModal(options: {
        success?: (res: { confirm: boolean }) => void;
        fail?: () => void;
      }) {
        if (behavior === 'fail') {
          options.fail?.();
          return;
        }
        options.success?.({ confirm: behavior === 'confirm' });
      },
    };
  }

  it('resolves true with the unified copy when confirmed', async () => {
    const showModal = vi.fn((options: { success?: (res: { confirm: boolean }) => void }) =>
      options.success?.({ confirm: true }),
    );
    vi.stubGlobal('wx', { showModal });

    await expect(confirmCancel('取消报名')).resolves.toBe(true);
    expect(showModal).toHaveBeenCalledWith(
      expect.objectContaining({ title: '取消报名', content: '确认取消本次报名？' }),
    );
  });

  it.each(['cancel', 'fail'] as const)(
    'resolves false when the modal %ss',
    async (behavior) => {
      vi.stubGlobal('wx', stubModal(behavior));

      await expect(confirmCancel('取消候补')).resolves.toBe(false);
    },
  );
});
