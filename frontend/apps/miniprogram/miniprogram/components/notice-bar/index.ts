import type { MessagePublic } from '../../types/api';
import { listHomeMessages } from '../../utils/api-client';
import { cachedNoticeFor, storeNotice } from '../../utils/notice-cache';
import { getUser, sessionReady } from '../../utils/session';

const ROTATE_INTERVAL_MS = 5_000;

interface NoticeRuntime {
  timer: ReturnType<typeof setInterval> | null;
  seq: number;
}

interface NoticeInstance {
  data: { messages: MessagePublic[]; index: number; hidden: boolean };
  setData(patch: Partial<NoticeInstance['data']>): void;
  rotateNotice(): void;
}

const runtimes = new WeakMap<object, NoticeRuntime>();

function runtimeOf(instance: object): NoticeRuntime {
  let runtime = runtimes.get(instance);
  if (!runtime) {
    runtime = { timer: null, seq: 0 };
    runtimes.set(instance, runtime);
  }
  return runtime;
}

function stopTimer(instance: NoticeInstance): void {
  const runtime = runtimeOf(instance);
  if (runtime.timer !== null) {
    clearInterval(runtime.timer);
    runtime.timer = null;
  }
}

function startTimer(instance: NoticeInstance): void {
  stopTimer(instance);
  if (instance.data.messages.length <= 1) {
    return;
  }
  runtimeOf(instance).timer = setInterval(() => {
    instance.rotateNotice();
  }, ROTATE_INTERVAL_MS);
}

/** 登录页不展示公告条（与 Web 登录路由同口径）。 */
function isLoginRoute(): boolean {
  if (typeof getCurrentPages !== 'function') {
    return false;
  }
  const pages = getCurrentPages();
  const current = pages[pages.length - 1] as { route?: string } | undefined;
  return current?.route === 'pages/login/index';
}

// 全站公共消息公告条：每个页面顶部复用，仅登录可见；关闭仅本次进入当前页生效，不落本地。
Component({
  data: {
    messages: [] as MessagePublic[],
    index: 0,
    hidden: false,
  },

  lifetimes: {
    attached() {
      // 首帧直接渲染缓存公告，避免切页后公告条晚一帧出现露出页面浅色背景。
      if (isLoginRoute()) {
        return;
      }
      const rendered = cachedNoticeFor(getUser()?.id ?? null);
      if (rendered.length > 0) {
        this.setData({ messages: rendered, index: 0, hidden: false });
      }
    },
    detached() {
      const runtime = runtimeOf(this);
      runtime.seq += 1;
      stopTimer(this);
    },
  },

  pageLifetimes: {
    show() {
      void this.loadNotice();
    },
    hide() {
      stopTimer(this);
    },
  },

  methods: {
    async loadNotice(): Promise<void> {
      const runtime = runtimeOf(this);
      const seq = ++runtime.seq;
      stopTimer(this);
      if (isLoginRoute()) {
        stopTimer(this);
        this.setData({ hidden: false, messages: [], index: 0 });
        return;
      }
      // 先用缓存渲染首帧，请求返回后再静默更新；登出清理由 session.clearSession 负责。
      const entryUserId = getUser()?.id ?? null;
      const rendered = cachedNoticeFor(entryUserId);
      this.setData({ hidden: false, messages: rendered, index: 0 });
      startTimer(this);
      try {
        await sessionReady();
        if (seq !== runtime.seq) {
          return;
        }
        const user = getUser();
        if (!user) {
          stopTimer(this);
          this.setData({ messages: [], index: 0 });
          return;
        }
        const { items } = await listHomeMessages();
        if (seq !== runtime.seq) {
          return;
        }
        const latest = getUser();
        if (!latest || latest.id !== user.id) {
          // 请求期间已登出或切换账号：丢弃结果，避免回填缓存或渲染旧公告。
          stopTimer(this);
          this.setData({ messages: [], index: 0 });
          return;
        }
        const messages = items ?? [];
        storeNotice(user.id, messages);
        this.setData({ messages, index: 0 });
        startTimer(this);
      } catch {
        // 公告条失败静默，不影响页面其余内容；同一用户保留进入页面时已渲染的缓存快照。
        if (seq === runtime.seq) {
          if ((getUser()?.id ?? null) === entryUserId) {
            this.setData({ messages: rendered, index: 0 });
            startTimer(this);
          } else {
            stopTimer(this);
            this.setData({ messages: [], index: 0 });
          }
        }
      }
    },

    rotateNotice(): void {
      const { messages, index } = this.data;
      if (messages.length <= 1) {
        return;
      }
      this.setData({ index: (index + 1) % messages.length });
    },

    closeNotice(): void {
      const runtime = runtimeOf(this);
      runtime.seq += 1;
      stopTimer(this);
      this.setData({ hidden: true, messages: [], index: 0 });
    },
  },
});
