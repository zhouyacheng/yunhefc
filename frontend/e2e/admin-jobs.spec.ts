import { expect, test } from '@playwright/test';

import { collectConsoleErrors } from './support';

test('B17：定时任务列表、编辑弹窗与新建提示', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.goto('/admin/login');
  await page.getByPlaceholder('请输入手机号').fill('13910000001');
  await page.getByPlaceholder('请输入密码').fill('Passw0rd!');
  await page.getByRole('button', { name: '登录' }).click();
  await expect(page).toHaveURL(/\/admin\/matches$/);

  await page.goto('/admin/jobs');
  await expect(page.locator('.jobs-page h2')).toHaveText('定时任务');
  await expect(page.getByRole('columnheader', { name: '创建人' })).toBeVisible();
  await expect(page.locator('.el-table__row').first()).toContainText('系统');

  const rows = page.locator('.el-table__row');
  await expect(rows).toHaveCount(13);
  await expect(page.getByText('比赛状态自动流转')).toBeVisible();
  await expect(page.getByText('Outbox 事件分发')).toBeVisible();
  await expect(page.getByText('固定间隔', { exact: true })).toBeVisible();
  await expect(page.getByText('相互配合统计刷新')).toBeVisible();
  await expect(page.getByText('自动分组', { exact: true })).toBeVisible();
  await expect(page.getByText('活动状态自动流转')).toBeVisible();

  const autoCreateRow = rows.filter({ hasText: '自动创建周赛' });
  await autoCreateRow.getByRole('button', { name: '编辑' }).click();
  const dialog = page.locator('.el-dialog');
  await expect(dialog.getByText('编辑执行计划')).toBeVisible();
  await expect(dialog.locator('input').first()).toHaveValue('0 0 9 ? * MON');
  await dialog.getByRole('button', { name: '取消' }).click();
  await expect(dialog).toBeHidden();

  // 测试数据下所有 cron 任务均已启用，新建按钮只给出提示，不打开空弹窗。
  await page.getByRole('button', { name: '新建任务' }).click();
  await expect(page.getByText('没有可启用的 cron 任务')).toBeVisible();

  expect(errors).toEqual([]);
});
