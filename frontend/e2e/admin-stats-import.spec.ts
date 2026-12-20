import { expect, test } from '@playwright/test';

import { collectConsoleErrors } from './support';

test('B19：历史排行榜数据新增、编辑、筛选与删除', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const source = `e2e_stats_${Date.now()}`;
  const legacyId = `E2E${Date.now()}`;

  await page.goto('/admin/login');
  await page.getByPlaceholder('请输入手机号').fill('13910000001');
  await page.getByPlaceholder('请输入密码').fill('Passw0rd!');
  await page.getByRole('button', { name: '登录' }).click();
  await expect(page).toHaveURL(/\/admin\/matches$/);

  await page.goto('/admin/stats-imports');
  await expect(page.locator('.stats-imports-page h2')).toHaveText('历史排行榜');
  await expect(page.getByRole('columnheader', { name: '创建人' })).toBeVisible();

  await page.getByRole('button', { name: '新增数据' }).click();
  const dialog = page.locator('.el-dialog');
  await expect(dialog.getByText('新增历史排行榜数据')).toBeVisible();
  await dialog.locator('.el-select').click();
  await page.locator('.el-select__popper:visible .el-select-dropdown__item').first().click();
  await dialog.getByPlaceholder('2026 或 HIST').fill('2026');
  await dialog.getByPlaceholder('legacy_leaderboard_2024_2026').fill(source);
  await dialog.getByPlaceholder('多个旧系统球员 ID 用逗号分隔').fill(legacyId);
  const counts = dialog.locator('input[type="number"]');
  await counts.nth(0).fill('10');
  await counts.nth(1).fill('5');
  await counts.nth(2).fill('3');
  await dialog.getByRole('button', { name: '保存' }).click();
  await expect(dialog).toBeHidden();

  const row = page.locator('.el-table__row').filter({ hasText: source });
  await expect(row).toBeVisible();
  await expect(row).toContainText(legacyId);
  await expect(row).toContainText('测试门将01');

  await row.getByRole('button', { name: '编辑' }).click();
  const editDialog = page.locator('.el-dialog');
  await expect(editDialog.getByText('编辑历史排行榜数据')).toBeVisible();
  await editDialog.locator('input[type="number"]').nth(1).fill('8');
  await editDialog.getByRole('button', { name: '保存' }).click();
  await expect(editDialog).toBeHidden();
  await expect(row).toContainText('8');

  await page.getByPlaceholder('球员姓名或旧系统球员 ID').fill(legacyId);
  await page.getByRole('button', { name: '搜索' }).click();
  await expect(page.locator('.el-table__row').filter({ hasText: source })).toHaveCount(1);

  await row.getByRole('button', { name: '删除' }).click();
  const confirm = page.locator('.el-message-box');
  await expect(confirm).toBeVisible();
  await confirm.getByRole('button', { name: '删除' }).click();
  await expect(page.locator('.el-table__row').filter({ hasText: source })).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('B19：无 stats:manage:any 的账号被拒绝', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.goto('/admin/login');
  await page.getByPlaceholder('请输入手机号').fill('13910000002');
  await page.getByPlaceholder('请输入密码').fill('Passw0rd!');
  await page.getByRole('button', { name: '登录' }).click();
  await expect(page).not.toHaveURL(/\/admin\/login$/);

  await page.goto('/admin/stats-imports');
  await expect(page.locator('.forbidden-gate')).toBeVisible();
  await expect(page.locator('.forbidden-gate')).toContainText('历史排行榜');

  expect(errors).toEqual([]);
});
