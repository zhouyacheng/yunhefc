import { expect, test } from '@playwright/test';

import { collectConsoleErrors } from './support';

test('C21 分组规则：公开只读展示三种分组规则说明', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.goto('/grouping-rules');
  await expect(page.getByRole('heading', { name: '分组规则' })).toBeVisible();
  await expect(page.getByTestId('grouping-rules-note')).toContainText('不看出场率、进球、助攻');

  const cards = page.locator('.grouping-rule');
  await expect(cards).toHaveCount(3);
  await expect(cards.nth(0).locator('h2')).toHaveText('按球员星级均衡');
  await expect(cards.nth(0)).toContainText('默认');
  await expect(cards.nth(1).locator('h2')).toHaveText('按位置均衡');
  await expect(cards.nth(2).locator('h2')).toHaveText('按固定小组');
  for (const [index, card] of (await cards.all()).entries()) {
    await expect(card.locator('.grouping-rule__summary')).not.toBeEmpty();
    await expect(card.locator('.grouping-rule__points li')).toHaveCount(index === 2 ? 4 : 3);
    await expect(card.locator('.grouping-rule__step')).toHaveCount(4);
  }

  expect(errors).toEqual([]);
});
