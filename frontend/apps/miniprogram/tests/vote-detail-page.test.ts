import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { AuthUser, VoteDetail } from '../miniprogram/types/api';
import { ApiError } from '../miniprogram/utils/request';
import type { VoteOptionRow } from '../miniprogram/utils/vote';

const mocks = vi.hoisted(() => ({
  sessionReady: vi.fn(),
  getUser: vi.fn(),
  getPermissions: vi.fn(),
  fetchVote: vi.fn(),
  submitVoteBallot: vi.fn(),
  withdrawVoteBallot: vi.fn(),
  hideShareMenu: vi.fn(),
  showToast: vi.fn(),
  showModal: vi.fn(),
  navigateTo: vi.fn(),
  navigateBack: vi.fn(),
  redirectTo: vi.fn(),
  stopPullDownRefresh: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  fetchVote: mocks.fetchVote,
  submitVoteBallot: mocks.submitVoteBallot,
  withdrawVoteBallot: mocks.withdrawVoteBallot,
}));

vi.mock('../miniprogram/utils/session', () => ({
  sessionReady: mocks.sessionReady,
  getUser: mocks.getUser,
  getPermissions: mocks.getPermissions,
}));

const user: AuthUser = {
  id: 7,
  name: '张三',
  phoneMasked: '139****0000',
  status: 1,
  statusLabel: 'ACTIVE',
  roles: ['PLAYER'],
  createdAt: '2026-11-01T10:00:00+08:00',
  wechatBound: true,
};

const DEADLINE = '2026-12-02T20:00:00+08:00';
const BEFORE_DEADLINE = Date.parse('2026-12-01T20:00:00+08:00');

function detail(overrides: Partial<VoteDetail> = {}): VoteDetail {
  return {
    id: 5,
    title: '球衣配色选型',
    description: '赞助商给了三个配色方案',
    status: 0,
    statusLabel: 'ONGOING',
    deadlineAt: DEADLINE,
    maxChoices: 2,
    optionCount: 3,
    votedCount: 5,
    eligibleCount: 18,
    closed: false,
    myChoiceOptionIds: [],
    options: [
      { id: 11, label: '主场绿', imageUrl: 'https://cdn.example.com/11.jpg', votes: 4, share: 40 },
      { id: 12, label: '客场白', imageUrl: null, votes: 6, share: 60 },
      { id: 13, label: '第二客场蓝', imageUrl: null, votes: 0, share: 0 },
    ],
    version: 1,
    createdAt: '2026-11-28T10:00:00+08:00',
    ...overrides,
  };
}

interface TestPage {
  data: {
    id: number;
    access: string;
    notFound: boolean;
    detail: VoteDetail | null;
    detailLoading: boolean;
    detailError: string;
    options: VoteOptionRow[];
    selectedIds: number[];
    statusText: string;
    statusTone: string;
    countdownText: string;
    actable: boolean;
    closedText: string;
    tieHint: boolean;
    submitLabel: string;
    canWithdraw: boolean;
    submitting: boolean;
    withdrawing: boolean;
    brokenImages: Record<string, true>;
  };
  setData(patch: Record<string, unknown>): void;
  onLoad(options: Record<string, string | undefined>): void;
  loadDetail(silent?: boolean): Promise<void>;
  retryDetail(): void;
  applyDetail(detail: VoteDetail): void;
  syncCountdown(): void;
  selectOption(event: { currentTarget: { dataset: { id: number } } }): void;
  submit(): Promise<void>;
  withdraw(): Promise<void>;
  onImageError(event: { currentTarget: { dataset: { url: string } } }): void;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/vote-detail/index');
});

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(BEFORE_DEADLINE);
  mocks.sessionReady.mockReset();
  mocks.getUser.mockReset();
  mocks.getPermissions.mockReset();
  mocks.fetchVote.mockReset();
  mocks.submitVoteBallot.mockReset();
  mocks.withdrawVoteBallot.mockReset();
  mocks.showToast.mockReset();
  mocks.sessionReady.mockResolvedValue(user);
  mocks.getUser.mockReturnValue(user);
  mocks.getPermissions.mockReturnValue(['vote:view:any']);
  mocks.fetchVote.mockResolvedValue(detail());
  mocks.showModal.mockImplementation(
    (input: { success?: (result: { confirm: boolean }) => void }) =>
      input.success?.({ confirm: true }),
  );
  vi.stubGlobal('wx', {
    hideShareMenu: mocks.hideShareMenu,
    showToast: mocks.showToast,
    showModal: mocks.showModal,
    navigateTo: mocks.navigateTo,
    navigateBack: mocks.navigateBack,
    redirectTo: mocks.redirectTo,
    stopPullDownRefresh: mocks.stopPullDownRefresh,
  });
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

function pageInstance(): TestPage {
  const config = pageConfig as unknown as Record<string, unknown> & {
    data: Record<string, unknown>;
  };
  const page = Object.create(config) as TestPage;
  page.data = { ...config.data } as TestPage['data'];
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

/** boot/loadDetail 全链均为微任务；微任务冲刷不推进假时钟，倒计时不漂移。 */
async function flush(): Promise<void> {
  for (let index = 0; index < 60; index += 1) {
    await Promise.resolve();
  }
}

async function loadedPage(overrides: Partial<VoteDetail> = {}): Promise<TestPage> {
  mocks.fetchVote.mockResolvedValue(detail(overrides));
  const page = pageInstance();
  page.onLoad({ id: '5' });
  await flush();
  return page;
}

describe('MP17 详情门禁与加载', () => {
  it('未登录/待审核/外挂不请求详情', async () => {
    const guest = pageInstance();
    mocks.getUser.mockReturnValue(null);
    guest.onLoad({ id: '5' });
    await flush();
    expect(guest.data.access).toBe('guest');

    mocks.getUser.mockReturnValue({ ...user, status: 0 });
    const pending = pageInstance();
    pending.onLoad({ id: '5' });
    await flush();
    expect(pending.data.access).toBe('pending');

    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue([]);
    const blocked = pageInstance();
    blocked.onLoad({ id: '5' });
    await flush();
    expect(blocked.data.access).toBe('blocked');

    expect(mocks.fetchVote).not.toHaveBeenCalled();
  });

  it('加载详情派生状态、倒计时与选项行', async () => {
    const page = await loadedPage({ myChoiceOptionIds: [12] });
    expect(mocks.fetchVote).toHaveBeenCalledWith(5);
    expect(page.data.statusText).toBe('进行中');
    expect(page.data.countdownText).toBe('剩余 1 天');
    expect(page.data.actable).toBe(true);
    expect(page.data.submitLabel).toBe('更新投票');
    expect(page.data.canWithdraw).toBe(true);
    expect(page.data.options[1]).toMatchObject({ id: 12, selected: true, shareText: '60%' });
    expect(page.data.options[0]?.selected).toBe(false);
  });

  it('40401 展示不存在；缺少 id 不请求', async () => {
    mocks.fetchVote.mockRejectedValue(new ApiError(40401, '投票不存在', 404));
    const page = pageInstance();
    page.onLoad({ id: '5' });
    await vi.waitFor(() => expect(page.data.notFound).toBe(true));

    const missing = pageInstance();
    missing.onLoad({});
    expect(missing.data.notFound).toBe(true);
    expect(mocks.fetchVote).toHaveBeenCalledTimes(1);
  });
});

describe('MP17 点选/勾选', () => {
  it('多选勾选与取消，超限拒绝并提示', async () => {
    const page = await loadedPage();
    page.selectOption({ currentTarget: { dataset: { id: 11 } } });
    page.selectOption({ currentTarget: { dataset: { id: 12 } } });
    expect(page.data.selectedIds).toEqual([11, 12]);

    page.selectOption({ currentTarget: { dataset: { id: 13 } } });
    expect(page.data.selectedIds).toEqual([11, 12]);
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '最多选 2 项', icon: 'none' });

    page.selectOption({ currentTarget: { dataset: { id: 11 } } });
    expect(page.data.selectedIds).toEqual([12]);
    expect(page.data.options.find((row) => row.id === 12)?.selected).toBe(true);
  });

  it('单选点选整批替换', async () => {
    const page = await loadedPage({ maxChoices: 1 });
    page.selectOption({ currentTarget: { dataset: { id: 11 } } });
    page.selectOption({ currentTarget: { dataset: { id: 12 } } });
    expect(page.data.selectedIds).toEqual([12]);
  });

  it('终态只读：点选无效，隐藏操作并展示裁定提示', async () => {
    const page = await loadedPage({ status: 1, closed: true, myChoiceOptionIds: [12] });
    expect(page.data.actable).toBe(false);
    expect(page.data.closedText).toBe('投票已结束');
    expect(page.data.tieHint).toBe(true);
    page.selectOption({ currentTarget: { dataset: { id: 11 } } });
    expect(page.data.selectedIds).toEqual([12]);
  });

  it('已取消不展示并列裁定提示与倒计时', async () => {
    const page = await loadedPage({ status: 2 });
    expect(page.data.closedText).toBe('投票已取消');
    expect(page.data.tieHint).toBe(false);
    expect(page.data.countdownText).toBe('');
  });
});

describe('MP17 提交与撤票（VOT-03/04）', () => {
  it('提交成功即时刷新票数并失效列表', async () => {
    const page = await loadedPage();
    page.selectOption({ currentTarget: { dataset: { id: 11 } } });
    mocks.submitVoteBallot.mockResolvedValue(detail({ myChoiceOptionIds: [11], votedCount: 6 }));
    await page.submit();

    expect(mocks.submitVoteBallot).toHaveBeenCalledWith(5, [11]);
    expect(page.data.detail?.votedCount).toBe(6);
    expect(page.data.submitLabel).toBe('更新投票');
    expect(page.data.canWithdraw).toBe(true);
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '投票成功', icon: 'none' });
    expect(page.data.submitting).toBe(false);
  });

  it('改票成功提示已更新；空选择拦截', async () => {
    const page = await loadedPage({ myChoiceOptionIds: [12] });
    page.selectOption({ currentTarget: { dataset: { id: 12 } } });
    expect(page.data.selectedIds).toEqual([]);
    await page.submit();
    expect(mocks.submitVoteBallot).not.toHaveBeenCalled();
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '请至少选择 1 个选项', icon: 'none' });

    page.selectOption({ currentTarget: { dataset: { id: 11 } } });
    mocks.submitVoteBallot.mockResolvedValue(detail({ myChoiceOptionIds: [12, 11] }));
    await page.submit();
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '投票已更新', icon: 'none' });
  });

  it('40921 冲突提示并刷新详情', async () => {
    const page = await loadedPage();
    page.selectOption({ currentTarget: { dataset: { id: 11 } } });
    mocks.submitVoteBallot.mockRejectedValue(new ApiError(40921, '投票已结束或已取消', 409));
    mocks.fetchVote.mockResolvedValue(detail({ status: 1, closed: true }));
    await page.submit();

    expect(mocks.showToast).toHaveBeenCalledWith({ title: '投票已结束或已取消', icon: 'none' });
    expect(page.data.actable).toBe(false);
    expect(page.data.closedText).toBe('投票已结束');
    expect(page.data.submitting).toBe(false);
  });

  it('撤票二次确认后重载详情；取消确认不请求', async () => {
    const page = await loadedPage({ myChoiceOptionIds: [12] });
    mocks.showModal.mockImplementationOnce(
      (input: { success?: (result: { confirm: boolean }) => void }) =>
        input.success?.({ confirm: false }),
    );
    await page.withdraw();
    expect(mocks.withdrawVoteBallot).not.toHaveBeenCalled();

    mocks.withdrawVoteBallot.mockResolvedValue({ withdrawn: true });
    mocks.fetchVote.mockResolvedValue(detail({ myChoiceOptionIds: [], votedCount: 4 }));
    await page.withdraw();

    expect(mocks.withdrawVoteBallot).toHaveBeenCalledWith(5);
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '已撤票', icon: 'none' });
    expect(page.data.canWithdraw).toBe(false);
    expect(page.data.selectedIds).toEqual([]);
    expect(page.data.submitLabel).toBe('提交投票');
  });

  it('撤票后刷新失败进入可重试错误态，不停留旧「已投」', async () => {
    const page = await loadedPage({ myChoiceOptionIds: [12] });
    mocks.withdrawVoteBallot.mockResolvedValue({ withdrawn: true });
    mocks.fetchVote.mockRejectedValue(new Error('网络异常'));
    await page.withdraw();

    expect(page.data.detail).toBeNull();
    expect(page.data.detailError).toBe('网络异常');

    mocks.fetchVote.mockResolvedValue(detail({ myChoiceOptionIds: [], votedCount: 4 }));
    page.retryDetail();
    await vi.waitFor(() => expect(page.data.detail).not.toBeNull());
    expect(page.data.detailError).toBe('');
    expect(page.data.canWithdraw).toBe(false);
  });

  it('下拉刷新失败保留旧详情仅提示', async () => {
    const page = await loadedPage({ myChoiceOptionIds: [12] });
    mocks.fetchVote.mockRejectedValue(new Error('网络异常'));
    await page.loadDetail(true);
    expect(page.data.detail).not.toBeNull();
    expect(page.data.canWithdraw).toBe(true);
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '网络异常', icon: 'none' });
  });

  it('写操作成功后列表资源被失效', async () => {
    const { subscribe } = await import('../miniprogram/utils/invalidation');
    subscribe('votes').consume();
    const page = await loadedPage();
    page.selectOption({ currentTarget: { dataset: { id: 11 } } });
    mocks.submitVoteBallot.mockResolvedValue(detail({ myChoiceOptionIds: [11] }));
    await page.submit();
    // consume 一次即复位：列表页 onShow 据此重载。
    expect(subscribe('votes').consume()).toBe(true);
    expect(subscribe('votes').consume()).toBe(false);
  });
});

describe('MP17 倒计时与图片占位', () => {
  it('过截止后本地隐藏操作并同步终态徽标，无需服务端往返', async () => {
    const page = await loadedPage();
    expect(page.data.actable).toBe(true);
    expect(page.data.statusText).toBe('进行中');
    vi.setSystemTime(Date.parse(DEADLINE) + 1000);
    page.syncCountdown();
    expect(page.data.actable).toBe(false);
    expect(page.data.countdownText).toBe('已截止');
    expect(page.data.closedText).toBe('投票已结束');
    expect(page.data.statusText).toBe('已结束');
    expect(page.data.statusTone).toBe('finished');
  });

  it('选项图签名失败按 URL 占位，新签名 URL 自动重试', async () => {
    const page = await loadedPage();
    const url = 'https://cdn.example.com/11.jpg';
    page.onImageError({ currentTarget: { dataset: { url } } });
    expect(page.data.brokenImages[url]).toBe(true);

    // 下拉刷新/写后重载拿到新 15 分钟签名：新 URL 不在占位集，图片恢复渲染。
    page.applyDetail(
      detail({
        options: [
          {
            id: 11,
            label: '主场绿',
            imageUrl: 'https://cdn.example.com/11-new.jpg',
            votes: 4,
            share: 40,
          },
        ],
      }),
    );
    expect(page.data.brokenImages['https://cdn.example.com/11-new.jpg']).toBeUndefined();
  });
});
