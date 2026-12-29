<script setup lang="ts">
import { hasBackendPermission } from '@yunhefc/permissions';
import { Tabbar, TabbarItem } from 'vant';
import { computed, onMounted } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import logoUrl from '../assets/logo.png';
import { useNotificationPolling } from '../composables/useNotificationPolling';
import { adminUrl, openAdmin } from '../features/admin-handoff/admin-handoff';
import { useSessionStore } from '../stores/session';
import { hasSessionHint } from '../stores/session-hint';
import SiteNoticeBar from './SiteNoticeBar.vue';
import SiteFooter from './SiteFooter.vue';

type TabName = 'home' | 'matches' | 'team' | 'profile';

interface TabEntry {
  name: TabName;
  path: string;
  icon: string;
  label: string;
  exact?: boolean;
  badge?: boolean;
}

const TABS: readonly TabEntry[] = [
  { name: 'home', path: '/', icon: 'home-o', label: '首页', exact: true },
  { name: 'matches', path: '/matches', icon: 'calendar-o', label: '比赛' },
  { name: 'team', path: '/team', icon: 'friends-o', label: '球队' },
  { name: 'profile', path: '/profile', icon: 'user-o', label: '我的', badge: true },
];

/** 桌面顶部导航只放内容入口；「我的」由右侧用户入口承担（02 §2.4）。 */
const NAV_TABS = TABS.filter((tab) => tab.name !== 'profile');

/** 四个 Tab 页保活：快速切页时恢复已渲染页面，避免每次重挂载回到加载态闪白。 */
const KEEP_ALIVE_PAGES = ['HomePage', 'SchedulePage', 'TeamPage', 'ProfilePage'];

const session = useSessionStore();
const route = useRoute();
const router = useRouter();

useNotificationPolling();

/** 后台入口仅对具备任一后台权限的账号显示（02 §2.4）。 */
const canEnterAdmin = computed(
  () => session.isAuthenticated && hasBackendPermission(session.permissions, session.user?.roles),
);
const adminEntryUrl = computed(() => adminUrl({ path: '/' }));

function onAdminEntry(event: MouseEvent): void {
  event.preventDefault();
  void openAdmin({ path: '/' });
}

const unreadBadge = computed<string | number | undefined>(() => {
  const count = session.unreadCount;
  if (count <= 0) {
    return undefined;
  }
  return count > 99 ? '99+' : count;
});

// Vant route 模式按 $route.matched 判断激活，首页子路由 '' 的父记录 '/' 会匹配所有页面；
// 改用受控模式：首页精确匹配，其余按 path 前缀。
const activeTab = computed<string>(
  () =>
    TABS.find((tab) => (tab.exact ? route.path === tab.path : route.path.startsWith(tab.path)))
      ?.name ?? '',
);

function onTabChange(name: string | number): void {
  const tab = TABS.find((item) => item.name === name);
  if (tab && tab.path !== route.path) {
    void router.replace(tab.path);
  }
}

onMounted(() => {
  // 访客不探测 /c/me；只有本地会话提示或受保护路由才恢复登录态。
  if (hasSessionHint() || route.meta.requiresAuth) {
    void session.ensureLoaded().catch(() => undefined);
  }
});
</script>

<template>
  <div class="c-shell">
    <header class="c-header">
      <RouterLink class="c-brand" to="/">
        <img class="c-brand__logo" :src="logoUrl" alt="" />
        <span>云河FC</span>
      </RouterLink>
      <nav class="c-nav" aria-label="主导航">
        <RouterLink
          v-for="tab in NAV_TABS"
          :key="tab.name"
          class="c-nav__link"
          :class="{ 'c-nav__link--active': activeTab === tab.name }"
          :to="tab.path"
        >
          {{ tab.label }}
        </RouterLink>
        <a
          v-if="canEnterAdmin"
          class="c-nav__link"
          data-testid="admin-entry"
          :href="adminEntryUrl"
          @click="onAdminEntry"
        >
          管理后台
        </a>
      </nav>
      <RouterLink v-if="session.isAuthenticated" class="c-user" to="/profile">
        {{ session.user?.name }}
      </RouterLink>
      <RouterLink v-else class="c-user" to="/login">登录</RouterLink>
    </header>

    <SiteNoticeBar />

    <main class="c-main">
      <RouterView v-slot="{ Component }">
        <KeepAlive :include="KEEP_ALIVE_PAGES">
          <component :is="Component" />
        </KeepAlive>
      </RouterView>
    </main>

    <SiteFooter />

    <Tabbar :model-value="activeTab" fixed placeholder @change="onTabChange">
      <TabbarItem
        v-for="tab in TABS"
        :key="tab.name"
        :name="tab.name"
        :icon="tab.icon"
        :badge="tab.badge ? unreadBadge : undefined"
      >
        {{ tab.label }}
      </TabbarItem>
    </Tabbar>
  </div>
</template>
