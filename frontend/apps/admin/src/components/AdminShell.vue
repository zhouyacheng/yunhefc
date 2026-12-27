<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import beianUrl from '../assets/beian.png';
import { ADMIN_NAV_GROUPS, SECTION_LABELS, adminSectionPath, type AdminNavGroupView } from '../sections';
import { useSessionStore } from '../stores/session';
import AdminNav from './AdminNav.vue';

const session = useSessionStore();
const route = useRoute();
const router = useRouter();
const navOpen = ref(false);

const copyrightYears = `2026-${new Date().getFullYear()}`;

const navGroups = computed<AdminNavGroupView[]>(() =>
  ADMIN_NAV_GROUPS.map((group) => ({
    label: group.label,
    items: group.sections
      .filter((section) => session.sections.includes(section))
      .map((section) => ({
        section,
        label: SECTION_LABELS[section],
        path: adminSectionPath(section),
      })),
  })).filter((group) => group.items.length > 0),
);

const currentLabel = computed(() => {
  const section = route.meta.section;
  return section ? SECTION_LABELS[section] : '无权限';
});

async function onCommand(command: string): Promise<void> {
  if (command !== 'logout') {
    return;
  }
  await session.logout();
  await router.replace('/login');
}
</script>

<template>
  <el-container class="admin-shell">
    <el-aside class="admin-sidebar admin-sidebar--desktop">
      <AdminNav :groups="navGroups" :active-path="route.path" />
    </el-aside>

    <el-container>
      <el-header class="admin-header">
        <div class="admin-header__start">
          <button
            type="button"
            class="admin-icon-button admin-nav-trigger"
            aria-label="打开导航"
            :aria-expanded="navOpen"
            @click="navOpen = true"
          >
            <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
              <path
                d="M4 6h16M4 12h16M4 18h16"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
              />
            </svg>
          </button>
          <h1>{{ currentLabel }}</h1>
        </div>
        <el-dropdown @command="onCommand">
          <span class="admin-user">{{ session.user?.name }} ▾</span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="logout">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-header>

      <el-main class="admin-main">
        <RouterView />
      </el-main>

      <el-footer class="admin-footer">
        <p class="admin-footer__copyright">© {{ copyrightYears }} 云河FC All Rights Reserved</p>
        <p class="admin-footer__beian">
          <a
            href="https://beian.mps.gov.cn/#/query/webSearch?code=32028102004219"
            target="_blank"
            rel="noopener noreferrer"
          >
            <img :src="beianUrl" alt="" />
            苏公网安备32028102004219号
          </a>
          <a href="https://beian.miit.gov.cn/" target="_blank" rel="noopener noreferrer">
            苏ICP备2026090382号
          </a>
        </p>
      </el-footer>
    </el-container>

    <el-drawer
      v-model="navOpen"
      direction="ltr"
      size="300px"
      :with-header="false"
      class="admin-nav-drawer el-drawer--keep-width"
    >
      <aside class="admin-sidebar admin-sidebar--drawer">
        <AdminNav
          :groups="navGroups"
          :active-path="route.path"
          closable
          @select="navOpen = false"
          @close="navOpen = false"
        />
      </aside>
    </el-drawer>
  </el-container>
</template>
