import { expect, type Page } from '@playwright/test';

/** 冒烟用例统一断言无 console error / 未捕获异常。 */
export function collectConsoleErrors(page: Page): string[] {
  const errors: string[] = [];
  page.on('console', (message) => {
    if (message.type() === 'error') {
      errors.push(message.text());
    }
  });
  page.on('pageerror', (error) => {
    errors.push(error.message);
  });
  return errors;
}

/**
 * C01 Hero 队徽已加载且位于文案区右侧；动作区仅在有后台权限时渲染，
 * 唯一操作为「管理后台」，不再提供查看比赛/球队名单。
 */
export async function expectHomeHeroCrestAndAdminAction(
  page: Page,
  { adminAction }: { adminAction: boolean },
): Promise<void> {
  const copy = page.locator('.home-hero__copy');
  const crest = copy.locator('.home-hero__crest');
  await expect(crest).toBeVisible();
  expect(await crest.evaluate((img) => (img as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
  const mainBox = await copy.locator('.home-hero__copy-main').boundingBox();
  const crestBox = await crest.boundingBox();
  expect(mainBox && crestBox).toBeTruthy();
  expect(crestBox!.x).toBeGreaterThanOrEqual(mainBox!.x + mainBox!.width - 1);
  await expect(page.getByRole('button', { name: '查看比赛', exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '球队名单', exact: true })).toHaveCount(0);
  const actions = page.locator('.home-hero__actions');
  if (adminAction) {
    await expect(actions).toHaveCount(1);
    const buttons = actions.getByRole('button');
    await expect(buttons).toHaveCount(1);
    await expect(buttons).toHaveText('管理后台');
  } else {
    await expect(actions).toHaveCount(0);
  }
}

/** 登录并等待默认落点 /matches；测试数据账号默认 1002 / Passw0rd!。 */
export async function loginAs(
  page: Page,
  phone = '13910000002',
  password = 'Passw0rd!',
): Promise<void> {
  await page.goto('/login');
  await page.getByPlaceholder('请输入手机号').fill(phone);
  await page.getByPlaceholder('请输入密码').fill(password);
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await expect(page).toHaveURL(/\/matches$/);
}
