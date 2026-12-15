import { defineConfig, devices } from '@playwright/test';

/**
 * 打真实本地后端：先启动 backend（dev profile）并在 dev 库执行 scripts/sql/test-data.sql。
 * Vite dev server 由本配置拉起；后端不在本配置内启动。
 */
export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  workers: 1,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  // CI 额外产出 HTML 报告，供失败时上传；本地保持轻量 list。
  reporter: process.env.CI
    ? [['list'], ['html', { outputFolder: 'playwright-report', open: 'never' }]]
    : [['list']],
  use: {
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    {
      name: 'web',
      testMatch: /web.*\.spec\.ts/,
      use: { ...devices['Desktop Chrome'], baseURL: 'http://localhost:5273' },
    },
    {
      name: 'admin',
      // admin-vote 为票 04 B14 冒烟；admin-fixedgroup 为 P-191 B16/B06 冒烟；显式列举避免误匹配 web-admin-handoff.spec.ts。
      testMatch: [
        /admin\.spec\.ts/,
        /admin-vote\.spec\.ts/,
        /admin-sponsor\.spec\.ts/,
        /admin-fixedgroup\.spec\.ts/,
        /admin-jobs\.spec\.ts/,
        /admin-message\.spec\.ts/,
        /admin-stats-import\.spec\.ts/,
      ],
      use: { ...devices['Desktop Chrome'], baseURL: 'http://localhost:5274' },
    },
  ],
  webServer: [
    {
      command: 'pnpm --filter @yunhefc/web dev',
      url: 'http://localhost:5273',
      reuseExistingServer: !process.env.CI,
      timeout: 120_000,
    },
    {
      command: 'pnpm --filter @yunhefc/admin dev',
      url: 'http://localhost:5274/admin/',
      reuseExistingServer: !process.env.CI,
      timeout: 120_000,
    },
  ],
});
