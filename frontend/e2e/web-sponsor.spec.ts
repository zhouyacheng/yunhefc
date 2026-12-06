import { Buffer } from 'node:buffer';

import { expect, test, type Page } from '@playwright/test';

import { collectConsoleErrors } from './support';

const VALID_PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAAXNSR0IArs4c6QAAAERlWElmTU0AKgAAAAgAAYdpAAQAAAABAAAAGgAAAAAAA6ABAAMAAAABAAEAAKACAAQAAAABAAAAAqADAAQAAAABAAAAAgAAAADtGLyqAAAAFElEQVQIHWP4z8DAAMIM////ZwAAHu8E/CH5t8cAAAAASUVORK5CYII=',
  'base64',
);

const GROUPS = {
  groups: [
    {
      tier: 0,
      tierLabel: 'PLATINUM',
      items: [
        {
          id: 1,
          name: '云河体育',
          tier: 0,
          tierLabel: 'PLATINUM',
          logoUrl: '/mock/platinum.png',
          description: '长期支持球队装备与训练保障。',
        },
      ],
    },
    {
      tier: 1,
      tierLabel: 'GOLD',
      items: [
        {
          id: 2,
          name: '海港建设',
          tier: 1,
          tierLabel: 'GOLD',
          logoUrl: '/mock/gold.png',
          description: '',
        },
      ],
    },
    {
      tier: 2,
      tierLabel: 'SPECIAL_SUPPORT',
      items: [
        {
          id: 3,
          name: '老街咖啡',
          tier: 2,
          tierLabel: 'SPECIAL_SUPPORT',
          logoUrl: '/mock/support.png',
          description: '比赛日补给。',
        },
      ],
    },
  ],
};

async function mockSponsors(page: Page, groups: unknown): Promise<void> {
  await page.route('**/mock/**', (route) =>
    route.fulfill({ status: 200, contentType: 'image/png', body: VALID_PNG }),
  );
  await page.route('**/api/v1/c/sponsors', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ code: 0, message: 'success', data: groups, requestId: 'e2e' }),
    }),
  );
}

test('C16 赞助墙：公开访问、三级顺序、简介非空即展示且无外链', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSponsors(page, GROUPS);

  await page.goto('/sponsors');
  await expect(page.getByRole('heading', { level: 1, name: '赞助商' })).toBeVisible();

  await expect(page.locator('.sponsor-tier')).toHaveText(['白金赞助', '黄金赞助', '特别支持']);
  await expect(page.locator('.sponsor-card')).toHaveCount(3);

  const platinum = page.locator('.sponsor-card').filter({ hasText: '云河体育' });
  await expect(platinum).toContainText('长期支持球队装备与训练保障。');
  const gold = page.locator('.sponsor-card').filter({ hasText: '海港建设' });
  await expect(gold.locator('.sponsor-desc')).toHaveCount(0);
  const support = page.locator('.sponsor-card').filter({ hasText: '老街咖啡' });
  await expect(support).toContainText('比赛日补给。');

  // 纯展示：无外链、无详情跳转。
  await expect(page.locator('.sponsor-card a')).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('C16 赞助墙：Logo 加载失败显示名称占位与空态', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route('**/api/v1/c/sponsors', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        requestId: 'e2e',
        data: {
          groups: [
            {
              tier: 0,
              tierLabel: 'PLATINUM',
              items: [
                {
                  id: 9,
                  name: '断图赞助商',
                  tier: 0,
                  tierLabel: 'PLATINUM',
                  logoUrl: '/mock/broken.png',
                  description: '',
                },
              ],
            },
          ],
        },
      }),
    }),
  );
  // 返回 200 的非图片内容，让浏览器解码失败而不产生网络错误日志。
  await page.route('**/mock/broken.png', (route) =>
    route.fulfill({ status: 200, contentType: 'text/plain', body: 'not-an-image' }),
  );

  await page.goto('/sponsors');
  const card = page.locator('.sponsor-card').filter({ hasText: '断图赞助商' });
  await expect(card.locator('.sponsor-logo span')).toHaveText('断图赞助商');

  await page.unroute('**/api/v1/c/sponsors');
  await page.route('**/api/v1/c/sponsors', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        requestId: 'e2e',
        data: { groups: [] },
      }),
    }),
  );
  await page.reload();
  await expect(page.getByText('暂无赞助商')).toBeVisible();

  expect(errors).toEqual([]);
});
