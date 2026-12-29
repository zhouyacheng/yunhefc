import type { MessagePublic } from '../../types/api';
import { listHomeMessages } from '../../utils/api-client';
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

// 全站公共消息公告条：每个页面顶部复用，仅登录可见；关闭仅本次进入当前页生效，不落本地。
Component({
  data: {
    messages: [] as MessagePublic[],
    index: 0,
    hidden: false,
  },

  lifetimes: {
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
      // 进入页面先清空旧消息，避免退出登录后返回缓存页面时短暂展示旧公告。
      this.setData({ hidden: false, messages: [], index: 0 });
      try {
        await sessionReady();
        if (seq !== runtime.seq) {
          return;
        }
        if (!getUser()) {
          return;
        }
        const { items } = await listHomeMessages();
        if (seq !== runtime.seq) {
          return;
        }
        const messages = items ?? [];
        this.setData({ messages, index: 0 });
        startTimer(this);
      } catch {
        // 公告条失败静默，不影响页面其余内容。
        if (seq === runtime.seq) {
          this.setData({ messages: [], index: 0 });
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
