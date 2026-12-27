import { safeRedirectPath } from '@yunhefc/api-client';
import { toBrowserPath as withBase, toRoutePath as withoutBase } from '@yunhefc/shared';
import { createRouter, createWebHistory } from 'vue-router';

import { useSessionStore } from '../stores/session';

const appBase = import.meta.env.BASE_URL;
const loginPath = `${appBase}login`;

export function toRoutePath(browserPath: string): string {
  return withoutBase(browserPath, appBase);
}

export function toBrowserPath(routePath: string): string {
  return withBase(routePath, appBase);
}

export function safeRouteRedirect(value: unknown): string | undefined {
  const raw = Array.isArray(value) ? value[0] : value;
  const safe = safeRedirectPath(typeof raw === 'string' ? raw : undefined, {
    basePath: appBase,
    loginPath,
  });
  return safe ? toRoutePath(safe) : undefined;
}

export const router = createRouter({
  history: createWebHistory(appBase),
  scrollBehavior(_to, _from, savedPosition) {
    return savedPosition ?? { top: 0 };
  },
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('../pages/LoginPage.vue'),
    },
    {
      path: '/',
      component: () => import('../components/AppShell.vue'),
      children: [
        { path: '', name: 'home', component: () => import('../pages/HomePage.vue') },
        { path: 'matches', name: 'matches', component: () => import('../pages/SchedulePage.vue') },
        {
          path: 'matches/:id',
          name: 'match-detail',
          component: () => import('../pages/MatchDetailPage.vue'),
        },
        { path: 'team', name: 'team', component: () => import('../pages/TeamPage.vue') },
        {
          path: 'team/:playerId',
          name: 'team-player',
          component: () => import('../pages/TeamPlayerPage.vue'),
        },
        {
          path: 'leaderboards',
          name: 'leaderboards',
          component: () => import('../pages/LeaderboardPage.vue'),
        },
        {
          path: 'cooperation',
          name: 'cooperation',
          component: () => import('../pages/CooperationPage.vue'),
        },
        {
          path: 'fixed-groups',
          name: 'fixed-groups',
          component: () => import('../pages/FixedGroupsPage.vue'),
        },
        {
          path: 'grouping-rules',
          name: 'grouping-rules',
          component: () => import('../pages/GroupingRulesPage.vue'),
        },
        {
          path: 'dashboard',
          name: 'dashboard',
          component: () => import('../pages/DashboardPage.vue'),
        },
        {
          path: 'activities',
          name: 'activities',
          component: () => import('../pages/ActivitiesPage.vue'),
        },
        {
          path: 'activities/:id',
          name: 'activity-detail',
          component: () => import('../pages/ActivityDetailPage.vue'),
        },
        {
          path: 'ledger',
          name: 'ledger',
          component: () => import('../pages/LedgerPage.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'posts',
          name: 'posts',
          component: () => import('../pages/PostsPage.vue'),
        },
        {
          path: 'posts/albums/:id',
          name: 'album-detail',
          component: () => import('../pages/AlbumDetailPage.vue'),
        },
        { path: 'votes', name: 'votes', component: () => import('../pages/VotesPage.vue') },
        { path: 'sponsors', name: 'sponsors', component: () => import('../pages/SponsorsPage.vue') },
        {
          path: 'votes/:id',
          name: 'vote-detail',
          component: () => import('../pages/VoteDetailPage.vue'),
        },
        {
          path: 'profile',
          name: 'profile',
          component: () => import('../pages/ProfilePage.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'invite/:token',
          name: 'invite',
          component: () => import('../pages/InvitePage.vue'),
        },
        {
          path: '403',
          name: 'forbidden',
          component: () => import('../pages/ForbiddenPage.vue'),
        },
        {
          path: '404',
          name: 'not-found',
          component: () => import('../pages/NotFoundPage.vue'),
        },
        { path: 'account', redirect: '/profile' },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/404' },
  ],
});

router.beforeEach(async (to) => {
  const session = useSessionStore();

  if (to.name === 'login') {
    // 登录页不做会话探测，避免未登录时必然产生的 401。
    if (session.loaded && session.isAuthenticated) {
      return safeRouteRedirect(to.query.redirect) ?? '/matches';
    }
    return true;
  }

  if (to.meta.requiresAuth) {
    await session.ensureLoaded().catch(() => undefined);
    if (!session.isAuthenticated) {
      return { name: 'login', query: { redirect: toBrowserPath(to.fullPath) } };
    }
  }

  return true;
});
