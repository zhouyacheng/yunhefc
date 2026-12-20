import { expect, test } from '@playwright/test';

import { collectConsoleErrors } from './support';

test('B18：公共消息新建、编辑、发布、下架与删除', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const title = `E2E公告${Date.now()}`;

  await page.goto('/admin/login');
  await page.getByPlaceholder('请输入手机号').fill('13910000001');
  await page.getByPlaceholder('请输入密码').fill('Passw0rd!');
  await page.getByRole('button', { name: '登录' }).click();
  await expect(page).toHaveURL(/\/admin\/matches$/);

  await page.goto('/admin/messages');
  await expect(page.locator('.messages-page h2')).toHaveText('消息中心');
  await expect(page.getByRole('columnheader', { name: '创建人' })).toBeVisible();

  await page.getByRole('button', { name: '新建消息' }).click();
  const dialog = page.locator('.el-dialog');
  await expect(dialog.getByText('新建消息')).toBeVisible();
  await dialog.getByPlaceholder('消息标题').fill(title);
  await dialog
    .getByPlaceholder('消息正文，首页公告条展示标题与正文摘要')
    .fill('E2E 公共消息正文，用于验证发布与下架。');
  await dialog.getByRole('button', { name: '保存' }).click();
  await expect(dialog).toBeHidden();

  const row = page.locator('.el-table__row').filter({ hasText: title });
  await expect(row).toBeVisible();
  await expect(row).toContainText('草稿');
  await expect(row).toContainText('测试门将01');

  // 编辑正文（状态不变），验证已下架/同状态编辑不会 42201。
  await row.getByRole('button', { name: '编辑' }).click();
  const editDialog = page.locator('.el-dialog');
  await expect(editDialog.getByText('编辑消息')).toBeVisible();
  await editDialog
    .getByPlaceholder('消息正文，首页公告条展示标题与正文摘要')
    .fill('E2E 编辑后的公共消息正文。');
  await editDialog.getByRole('button', { name: '保存' }).click();
  await expect(editDialog).toBeHidden();
  await expect(row).toContainText('E2E 编辑后的公共消息正文。');

  await row.getByRole('button', { name: '发布' }).click();
  await expect(row).toContainText('已发布');

  await row.getByRole('button', { name: '下架' }).click();
  const confirm = page.locator('.el-message-box');
  await expect(confirm).toBeVisible();
  await confirm.getByRole('button', { name: '下架' }).click();
  await expect(row).toContainText('已下架');

  // 已下架状态下编辑正文（状态不变）不应 42201。
  await row.getByRole('button', { name: '编辑' }).click();
  const offlineEdit = page.locator('.el-dialog');
  await expect(offlineEdit.getByText('编辑消息')).toBeVisible();
  await offlineEdit
    .getByPlaceholder('消息正文，首页公告条展示标题与正文摘要')
    .fill('E2E 下架后编辑的正文。');
  await offlineEdit.getByRole('button', { name: '保存' }).click();
  await expect(offlineEdit).toBeHidden();
  await expect(row).toContainText('E2E 下架后编辑的正文。');

  await row.getByRole('button', { name: '删除' }).click();
  const deleteConfirm = page.locator('.el-message-box');
  await expect(deleteConfirm).toBeVisible();
  await deleteConfirm.getByRole('button', { name: '删除' }).click();
  await expect(page.locator('.el-table__row').filter({ hasText: title })).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('B18：无 message:manage:any 的账号被拒绝', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.goto('/admin/login');
  await page.getByPlaceholder('请输入手机号').fill('13910000002');
  await page.getByPlaceholder('请输入密码').fill('Passw0rd!');
  await page.getByRole('button', { name: '登录' }).click();
  await expect(page).not.toHaveURL(/\/admin\/login$/);

  await page.goto('/admin/messages');
  await expect(page.locator('.forbidden-gate')).toBeVisible();
  await expect(page.locator('.forbidden-gate')).toContainText('消息中心');

  expect(errors).toEqual([]);
});
