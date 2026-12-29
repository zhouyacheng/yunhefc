import { existsSync, readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { MessagePublic } from '../miniprogram/types/api';
import {
  cachedNoticeFor,
  clearNoticeCache,
  storeNotice,
} from '../miniprogram/utils/notice-cache';

const mocks = vi.hoisted(() => ({
  sessionReady: vi.fn(),
  getUser: vi.fn(),
  listHomeMessages: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  listHomeMessages: mocks.listHomeMessages,
}));

vi.mock('../miniprogram/utils/session', () => ({
  sessionReady: mocks.sessionReady,
  getUser: mocks.getUser,
}));

interface NoticeData {
  messages: MessagePublic[];
  index: number;
  hidden: boolean;
}

interface NoticeInstance {
  data: NoticeData;
  setData(patch: Partial<NoticeData>): void;
  loadNotice(): Promise<void>;
  rotateNotice(): void;
  closeNotice(): void;
}

interface NoticeConfig {
  data: NoticeData;
  lifetimes: {
    attached(this: NoticeInstance): void;
    detached(this: NoticeInstance): void;
  };
  pageLifetimes: { show(this: NoticeInstance): void; hide(this: NoticeInstance): void };
  methods: {
    loadNotice(this: NoticeInstance): Promise<void>;
    rotateNotice(this: NoticeInstance): void;
    closeNotice(this: NoticeInstance): void;
  };
}

let config!: NoticeConfig;
const created: NoticeInstance[] = [];

beforeAll(async () => {
  vi.stubGlobal('Component', (definition: NoticeConfig) => {
    config = definition;
  });
  await import('../miniprogram/components/notice-bar/index');
});

beforeEach(() => {
  mocks.sessionReady.mockResolvedValue(undefined);
  mocks.getUser.mockReturnValue(null);
  mocks.listHomeMessages.mockReset();
  mocks.listHomeMessages.mockResolvedValue({ items: [] });
});

afterEach(() => {
  for (const instance of created.splice(0)) {
    config.lifetimes.detached.call(instance);
  }
  clearNoticeCache();
  vi.unstubAllGlobals();
  vi.useRealTimers();
});

function createInstance(): NoticeInstance {
  const instance = Object.create({ ...config.methods }) as NoticeInstance;
  instance.data = { ...config.data };
  instance.setData = (patch) => Object.assign(instance.data, patch);
  created.push(instance);
  return instance;
}

function visibleMessage(instance: NoticeInstance): MessagePublic | null {
  return instance.data.messages[instance.data.index] ?? null;
}

describe('公共消息公告条组件', () => {
  it('页面首次创建时先用缓存渲染公告，避免首帧缺失闪白', () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    storeNotice(1, [{ id: 11, title: '公告 A', content: '内容 A', publishedAt: null }]);

    const instance = createInstance();
    config.lifetimes.attached.call(instance);

    expect(visibleMessage(instance)?.content).toBe('内容 A');
    expect(instance.data.hidden).toBe(false);
  });

  it('未登录不请求、不展示', async () => {
    const instance = createInstance();
    await instance.loadNotice();

    expect(mocks.listHomeMessages).not.toHaveBeenCalled();
    expect(visibleMessage(instance)).toBeNull();
  });

  it('登录后展示第一条并按 5 秒轮播顺序切换', async () => {
    vi.useFakeTimers();
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValue({
      items: [
        { id: 11, title: '公告 A', content: '内容 A', publishedAt: null },
        { id: 12, title: '公告 B', content: '内容 B', publishedAt: null },
      ],
    });

    const instance = createInstance();
    await instance.loadNotice();
    expect(visibleMessage(instance)?.content).toBe('内容 A');

    vi.advanceTimersByTime(5_000);
    expect(visibleMessage(instance)?.content).toBe('内容 B');
  });

  it('待审核与外挂登录后同样可见', async () => {
    for (const user of [
      { id: 2, status: 0, roles: ['GUEST'] },
      { id: 3, status: 1, roles: ['GUEST'] },
    ]) {
      mocks.getUser.mockReturnValue(user);
      mocks.listHomeMessages.mockResolvedValue({
        items: [{ id: 21, title: '队内公告', content: '内容', publishedAt: null }],
      });
      const instance = createInstance();
      await instance.loadNotice();
      expect(visibleMessage(instance)?.title).toBe('队内公告');
      expect(visibleMessage(instance)?.content).toBe('内容');
    }
  });

  it('关闭后本次进入隐藏，再次进入页面重新展示', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValue({
      items: [{ id: 11, title: '公告 A', content: '内容 A', publishedAt: null }],
    });

    const instance = createInstance();
    await instance.loadNotice();
    instance.closeNotice();
    expect(visibleMessage(instance)).toBeNull();
    expect(instance.data.hidden).toBe(true);

    await instance.loadNotice();
    expect(instance.data.hidden).toBe(false);
    expect(visibleMessage(instance)?.content).toBe('内容 A');
    expect(mocks.listHomeMessages).toHaveBeenCalledTimes(2);
  });

  it('无已发布消息时隐藏', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValue({ items: [] });

    const instance = createInstance();
    await instance.loadNotice();

    expect(instance.data.messages).toEqual([]);
    expect(visibleMessage(instance)).toBeNull();
  });

  it('加载失败静默', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockRejectedValue(new Error('network'));

    const instance = createInstance();
    await instance.loadNotice();

    expect(visibleMessage(instance)).toBeNull();
    expect(instance.data.hidden).toBe(false);
  });

  it('退出登录后再次显示页面立即清空旧公告且不请求', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValue({
      items: [{ id: 11, title: '公告 A', content: '内容 A', publishedAt: null }],
    });

    const instance = createInstance();
    await instance.loadNotice();
    expect(visibleMessage(instance)?.content).toBe('内容 A');

    mocks.getUser.mockReturnValue(null);
    mocks.listHomeMessages.mockClear();
    config.pageLifetimes.show.call(instance);
    expect(instance.data.messages).toEqual([]);
    await vi.waitFor(() => expect(instance.data.hidden).toBe(false));
    await Promise.resolve();
    expect(visibleMessage(instance)).toBeNull();
    expect(mocks.listHomeMessages).not.toHaveBeenCalled();
  });

  it('页面再次显示时刷新公告并重新展示', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValue({
      items: [{ id: 11, title: '公告 A', content: '内容 A', publishedAt: null }],
    });

    const instance = createInstance();
    config.pageLifetimes.show.call(instance);
    await vi.waitFor(() => expect(visibleMessage(instance)?.content).toBe('内容 A'));
    instance.closeNotice();
    expect(visibleMessage(instance)).toBeNull();

    config.pageLifetimes.show.call(instance);
    await vi.waitFor(() => expect(visibleMessage(instance)?.content).toBe('内容 A'));
    expect(instance.data.hidden).toBe(false);
    expect(mocks.listHomeMessages).toHaveBeenCalledTimes(2);
  });

  it('切页再次显示时先用缓存渲染，刷新返回前不清空公告条', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValueOnce({
      items: [{ id: 11, title: '公告 A', content: '内容 A', publishedAt: null }],
    });

    const instance = createInstance();
    await instance.loadNotice();
    expect(visibleMessage(instance)?.content).toBe('内容 A');

    let resolveNext!: (value: { items: MessagePublic[] }) => void;
    mocks.listHomeMessages.mockReturnValueOnce(
      new Promise((resolve) => {
        resolveNext = resolve;
      }),
    );
    config.pageLifetimes.show.call(instance);
    // 首帧同步渲染缓存，公告条不消失
    expect(visibleMessage(instance)?.content).toBe('内容 A');

    resolveNext({ items: [{ id: 12, title: '公告 B', content: '内容 B', publishedAt: null }] });
    await vi.waitFor(() => expect(visibleMessage(instance)?.content).toBe('内容 B'));
  });

  it('刷新失败时保留已展示的缓存公告', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValueOnce({
      items: [{ id: 11, title: '公告 A', content: '内容 A', publishedAt: null }],
    });

    const instance = createInstance();
    await instance.loadNotice();
    expect(visibleMessage(instance)?.content).toBe('内容 A');

    mocks.listHomeMessages.mockRejectedValueOnce(new Error('network'));
    await instance.loadNotice();

    expect(visibleMessage(instance)?.content).toBe('内容 A');
  });

  it('请求返回前已登出则丢弃结果、不回填缓存且不渲染', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    storeNotice(1, [{ id: 10, title: '旧公告', content: '旧内容', publishedAt: null }]);
    let resolveNext!: (value: { items: MessagePublic[] }) => void;
    mocks.listHomeMessages.mockReturnValueOnce(
      new Promise((resolve) => {
        resolveNext = resolve;
      }),
    );

    const instance = createInstance();
    const pending = instance.loadNotice();
    await Promise.resolve();
    mocks.getUser.mockReturnValue(null);
    clearNoticeCache();
    resolveNext({ items: [{ id: 12, title: '新公告', content: '新内容', publishedAt: null }] });
    await pending;

    expect(visibleMessage(instance)).toBeNull();
    expect(cachedNoticeFor(1)).toEqual([]);
  });

  it('登录页不展示公告且不请求', async () => {
    vi.stubGlobal('getCurrentPages', () => [{ route: 'pages/login/index' }]);
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    storeNotice(1, [{ id: 10, title: '旧公告', content: '旧内容', publishedAt: null }]);

    const instance = createInstance();
    await instance.loadNotice();

    expect(visibleMessage(instance)).toBeNull();
    expect(mocks.listHomeMessages).not.toHaveBeenCalled();
  });
});

describe('公共消息公告条页面覆盖', () => {
  const miniprogramRoot = fileURLToPath(new URL('../miniprogram', import.meta.url));
  const appJson = JSON.parse(readFileSync(resolve(miniprogramRoot, 'app.json'), 'utf8')) as {
    pages: string[];
    subPackages?: Array<{ root: string; pages: string[] }>;
  };
  const pages = [
    ...appJson.pages,
    ...(appJson.subPackages ?? []).flatMap((sub) => sub.pages.map((page) => `${sub.root}/${page}`)),
  ];

  it('所有已注册页面均注册并使用公告条组件', () => {
    for (const page of pages) {
      const jsonPath = resolve(miniprogramRoot, `${page}.json`);
      const json = JSON.parse(readFileSync(jsonPath, 'utf8')) as {
        usingComponents?: Record<string, string>;
      };
      const componentPath = json.usingComponents?.['notice-bar'];
      expect(componentPath, `${page}.json 未注册 notice-bar`).toBeTruthy();
      const resolved = resolve(dirname(jsonPath), `${componentPath}.json`);
      expect(existsSync(resolved), `${page}.json notice-bar 路径无效`).toBe(true);

      const wxml = readFileSync(resolve(miniprogramRoot, `${page}.wxml`), 'utf8');
      expect(wxml, `${page}.wxml 未使用 notice-bar`).toContain('<notice-bar');
    }
  });
});
