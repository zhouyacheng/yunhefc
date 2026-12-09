import { computed, ref } from 'vue';

import { useSessionStore } from '../../stores/session';
import { hasSessionHint } from '../../stores/session-hint';
import { isPending } from '../auth/user-status';
import { dashboardVisible } from './access';

/** C19 页面访问态：加载中、加载失败、登录引导、待审核/无权限不可见、正常可见。 */
export type DashboardAccess = 'loading' | 'error' | 'guest' | 'pending' | 'blocked' | 'ok';

export function useDashboardAccess() {
  const session = useSessionStore();
  const probeFailed = ref(false);

  const state = computed<DashboardAccess>(() => {
    if (!session.loaded) {
      if (!hasSessionHint()) {
        return 'guest';
      }
      return probeFailed.value ? 'error' : 'loading';
    }
    if (!session.isAuthenticated) {
      return 'guest';
    }
    if (isPending(session.user?.status ?? 1)) {
      return 'pending';
    }
    return dashboardVisible(session.user, session.permissions) ? 'ok' : 'blocked';
  });

  async function ensureLoaded(): Promise<void> {
    if (session.loaded || !hasSessionHint()) {
      return;
    }
    probeFailed.value = false;
    try {
      await session.ensureLoaded();
    } catch {
      probeFailed.value = true;
    }
  }

  return { state, ensureLoaded };
}
