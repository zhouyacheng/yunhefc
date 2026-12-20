import { expect, test, type Page } from '@playwright/test';

import { collectConsoleErrors } from './support';

const ITEMS = [
  {
    id: 1,
    name: '云河体育',
    tier: 0,
    tierLabel: 'PLATINUM',
    logoUrl: '',
    description: '长期支持',
    sortOrder: 0,
    createdBy: 1,
    createdByName: '管理员甲',
    createdAt: '2026-12-06T10:00:00+08:00',
    updatedAt: '2026-12-06T10:00:00+08:00',
  },
  {
    id: 2,
    name: '海港建设',
    tier: 0,
    tierLabel: 'PLATINUM',
    logoUrl: '',
    description: '',
    sortOrder: 1,
    createdBy: 1,
    createdByName: '管理员甲',
    createdAt: '2026-12-06T10:05:00+08:00',
    updatedAt: '2026-12-06T10:05:00+08:00',
  },
];

async function loginAdmin(page: Page): Promise<void> {
  await page.goto('/admin/login');
  await page.getByPlaceholder('请输入手机号').fill('13910000001');
  await page.getByPlaceholder('请输入密码').fill('Passw0rd!');
  await page.getByRole('button', { name: '登录' }).click();
  await expect(page).toHaveURL(/\/admin\/matches$/);
}

test('B15 赞助管理：列表、搜索禁用移动、上移与删除', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAdmin(page);

  let movedDirection = '';
  await page.route('**/api/v1/b/sponsors', (route) => {
    if (route.request().method() === 'GET') {
      return route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'success', requestId: 'e2e', data: { items: ITEMS } }),
      });
    }
    return route.continue();
  });
  await page.route('**/api/v1/b/sponsors/2/move', (route) => {
    movedDirection = JSON.parse(route.request().postData() ?? '{}').direction;
    return route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        requestId: 'e2e',
        data: { ...ITEMS[1], sortOrder: 0 },
      }),
    });
  });
  await page.route('**/api/v1/b/sponsors/1', (route) => {
    if (route.request().method() === 'DELETE') {
      return route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'success', requestId: 'e2e', data: { deleted: true } }),
      });
    }
    return route.continue();
  });

  await page.goto('/admin/sponsors');
  await expect(page.getByRole('heading', { level: 2, name: '赞助管理' })).toBeVisible();
  await expect(page.getByRole('columnheader', { name: '创建人' })).toBeVisible();
  const firstRow = page.locator('.el-table__body tr').filter({ hasText: '云河体育' });
  await expect(firstRow).toContainText('管理员甲');
  const secondRow = page.locator('.el-table__body tr').filter({ hasText: '海港建设' });
  await expect(firstRow).toBeVisible();
  await expect(firstRow.getByRole('button', { name: '上移' })).toBeDisabled();
  await expect(secondRow.getByRole('button', { name: '下移' })).toBeDisabled();

  await secondRow.getByRole('button', { name: '上移' }).click();
  await expect.poll(() => movedDirection).toBe('up');

  // 名称搜索生效时禁用上移/下移，避免隐藏邻居造成歧义。
  await page.getByPlaceholder('按名称搜索').fill('云河');
  await expect(page.locator('.el-table__body tr')).toHaveCount(1);
  await expect(firstRow.getByRole('button', { name: '上移' })).toBeDisabled();
  await expect(firstRow.getByRole('button', { name: '下移' })).toBeDisabled();

  await page.getByPlaceholder('按名称搜索').fill('');
  await firstRow.getByRole('button', { name: '删除' }).click();
  await page.getByRole('button', { name: '删除', exact: true }).last().click();
  await expect(page.getByText('已删除')).toBeVisible();

  expect(errors).toEqual([]);
});
