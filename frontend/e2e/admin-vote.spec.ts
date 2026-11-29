import { Buffer } from 'node:buffer';

import { expect, test, type Locator, type Page } from '@playwright/test';

import { collectConsoleErrors } from './support';

/** 2×2 PNG；上传响应走 route mock，不触达真实 OSS。 */
const VALID_PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAAXNSR0IArs4c6QAAAERlWElmTU0AKgAAAAgAAYdpAAQAAAABAAAAGgAAAAAAA6ABAAMAAAABAAEAAKACAAQAAAABAAAAAqADAAQAAAABAAAAAgAAAADtGLyqAAAAFElEQVQIHWP4z8DAAMIM////ZwAAHu8E/CH5t8cAAAAASUVORK5CYII=',
  'base64',
);

async function loginAdmin(page: Page): Promise<void> {
  await page.goto('/admin/login');
  await page.getByPlaceholder('请输入手机号').fill('13910000001');
  await page.getByPlaceholder('请输入密码').fill('Passw0rd!');
  await page.getByRole('button', { name: '登录' }).click();
  await expect(page).toHaveURL(/\/admin\/matches$/);
}

const shanghaiInputFormatter = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
});

/** 表单统一按上海墙钟填写，与页面的 Asia/Shanghai 展示一致。 */
function shanghaiDateTimeInput(date: Date): string {
  return shanghaiInputFormatter.format(date);
}

async function fillDialogDateTime(dialog: Locator, label: string, date: Date): Promise<void> {
  const input = dialog.locator('.el-form-item').filter({ hasText: label }).locator('input').first();
  await input.click();
  await input.fill(shanghaiDateTimeInput(date));
  await input.press('Enter');
  await input.blur();
  await expect(input).toHaveValue(shanghaiDateTimeInput(date));
}

function futureDate(daysAhead: number): Date {
  return new Date(Date.now() + daysAhead * 24 * 60 * 60 * 1000);
}

function voteRow(page: Page, title: string): Locator {
  return page.locator('.el-table__row').filter({ hasText: title });
}

async function openCreateDialog(page: Page): Promise<Locator> {
  await page.getByRole('button', { name: '新建投票' }).click();
  const dialog = page.locator('.el-dialog').filter({ hasText: '创建投票' });
  await expect(dialog).toBeVisible();
  return dialog;
}

function fillTitle(dialog: Locator, title: string): Promise<void> {
  return dialog.getByPlaceholder('例如 春季队服选型').fill(title);
}

async function fillTwoOptions(dialog: Locator, a = '甲款', b = '乙款'): Promise<void> {
  await dialog.getByPlaceholder('选项 1（必填）').fill(a);
  await dialog.getByPlaceholder('选项 2（必填）').fill(b);
}

function maxChoicesInput(dialog: Locator): Locator {
  return dialog.locator('.el-form-item').filter({ hasText: '最多可选' }).locator('input').first();
}

/** 点击「传图」并接管 filechooser（B14 每选项共用一个隐藏 input，需先点击定位行）。 */
async function uploadOptionImage(
  page: Page,
  dialog: Locator,
  file: { name: string; mimeType: string; buffer: Buffer },
): Promise<void> {
  const [chooser] = await Promise.all([
    page.waitForEvent('filechooser'),
    dialog.locator('.option-row').first().getByRole('button', { name: '传图' }).click(),
  ]);
  await chooser.setFiles(file);
}

test('B 端：B14 投票管理列表渲染与创建校验链', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAdmin(page);

  await page.getByRole('menuitem', { name: '投票管理' }).click();
  await expect(page).toHaveURL(/\/admin\/votes$/);
  await expect(page.getByRole('heading', { name: '投票管理', level: 2 })).toBeVisible();
  for (const column of ['标题', '状态', '选项数', '已投/应投', '截止时间', '创建人']) {
    await expect(page.getByRole('columnheader', { name: column })).toBeVisible();
  }
  await expect(page.getByRole('button', { name: '新建投票' })).toBeVisible();

  const title = `E2E配色选型${Date.now()}`;
  const dialog = await openCreateDialog(page);

  // 校验链①：全空提交 → 标题必填。
  await dialog.getByRole('button', { name: '创建并发布' }).click();
  await expect(
    dialog.locator('.el-form-item__error').filter({ hasText: '请输入标题' }),
  ).toBeVisible();

  // 校验链②：选项文字缺失 → options 字段级提示。
  await fillTitle(dialog, title);
  await fillDialogDateTime(dialog, '截止时间', futureDate(2));
  await dialog.getByRole('button', { name: '创建并发布' }).click();
  await expect(
    dialog.locator('.el-form-item__error').filter({ hasText: '请填写全部选项文字' }),
  ).toBeVisible();

  // 校验链③：过去时间截止 → deadlineAt 字段级提示。
  await fillTwoOptions(dialog);
  await fillDialogDateTime(dialog, '截止时间', futureDate(-1));
  await dialog.getByRole('button', { name: '创建并发布' }).click();
  await expect(
    dialog.locator('.el-form-item__error').filter({ hasText: '截止时间必须晚于当前时间' }),
  ).toBeVisible();

  // 校验链④：maxChoices 超选项数 → 字段级提示。
  await fillDialogDateTime(dialog, '截止时间', futureDate(2));
  await maxChoicesInput(dialog).fill('5');
  await dialog.getByRole('button', { name: '创建并发布' }).click();
  await expect(
    dialog.locator('.el-form-item__error').filter({ hasText: '最多可选数不能大于选项数' }),
  ).toBeVisible();

  // 选项图本地校验：超 5MiB 弹窗拒绝、不进入上传。
  await uploadOptionImage(page, dialog, {
    name: 'oversize.png',
    mimeType: 'image/png',
    buffer: Buffer.alloc(5 * 1024 * 1024 + 1),
  });
  await expect(page.getByText('图片不能超过 5MB')).toBeVisible();
  await page.getByRole('button', { name: '知道了' }).click();

  // 上传预览与移除（上传响应 mock；签名 URL 为空时保留本地预览）。
  await page.route('**/api/v1/b/votes/images', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        data: { objectKey: 'vote/1001/01ARZ3NDEKTSV4RRFFQ69G5FAV.png', signedUrl: null },
        requestId: 'e2e-vote-image',
      }),
    }),
  );
  await uploadOptionImage(page, dialog, {
    name: 'option.png',
    mimeType: 'image/png',
    buffer: VALID_PNG,
  });
  await expect(dialog.locator('.option-row').first().locator('img')).toBeVisible();
  await dialog.locator('.option-row').first().getByRole('button', { name: '移除' }).click();
  await expect(dialog.locator('.option-row').first().locator('img')).toHaveCount(0);
  await page.unroute('**/api/v1/b/votes/images');

  // maxChoices 复位后合法创建：行渲染标题/状态/选项数/已投应投。
  await maxChoicesInput(dialog).fill('1');
  await dialog.getByRole('button', { name: '创建并发布' }).click();
  await expect(page.getByText('投票已创建，已通知全体可见成员')).toBeVisible();
  const row = voteRow(page, title);
  await expect(row).toBeVisible();
  await expect(row.getByText('进行中')).toBeVisible();
  await expect(row.locator('td').nth(2)).toHaveText('2');
  await expect(row.locator('td').nth(3)).toContainText(' / ');

  expect(errors).toEqual([]);
});

test('B 端：B14 改文字、取消终态与明细/删除', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAdmin(page);
  await page.goto('/admin/votes');

  const title = `E2E时间聚合${Date.now()}`;
  const dialog = await openCreateDialog(page);
  await fillTitle(dialog, title);
  await fillTwoOptions(dialog, '周六', '周日');
  await fillDialogDateTime(dialog, '截止时间', futureDate(3));
  await dialog.getByRole('button', { name: '创建并发布' }).click();
  const row = voteRow(page, title);
  await expect(row).toBeVisible();

  // 进行中行操作齐全。
  await expect(row.getByRole('button', { name: '改文字' })).toBeVisible();
  await expect(row.getByRole('button', { name: '改截止' })).toBeVisible();
  await expect(row.getByRole('button', { name: '取消' })).toBeVisible();
  await expect(row.getByRole('button', { name: '明细' })).toBeVisible();
  await expect(row.getByRole('button', { name: '删除' })).toBeVisible();

  // 改文字（VOT-07）：改标题与选项文字；发布后选项不可增删、图只读。
  const renamed = `${title}改`;
  await row.getByRole('button', { name: '改文字' }).click();
  const editDialog = page.locator('.el-dialog').filter({ hasText: '改文字' });
  await expect(editDialog).toBeVisible();
  await expect(editDialog.getByRole('button', { name: '添加选项' })).toHaveCount(0);
  await expect(editDialog.getByRole('button', { name: '删除行' })).toHaveCount(0);
  await expect(editDialog.getByPlaceholder('选项 2（必填）')).toHaveValue('周日');
  await editDialog.getByPlaceholder('例如 春季队服选型').fill(renamed);
  await editDialog.getByPlaceholder('选项 2（必填）').fill('周日晚上');
  await editDialog.getByRole('button', { name: '保存文字' }).click();
  await expect(page.getByText('文字已更新')).toBeVisible();
  const renamedRow = voteRow(page, renamed);
  await expect(renamedRow).toBeVisible();

  // 取消：二次确认提示通知 16；终态后只剩明细/删除。
  await renamedRow.getByRole('button', { name: '取消' }).click();
  const confirm = page.locator('.el-message-box');
  await expect(confirm.getByText('通知 16')).toBeVisible();
  await confirm.getByRole('button', { name: '确认取消' }).click();
  await expect(page.getByText('投票已取消，已发送取消通知')).toBeVisible();
  const cancelledRow = voteRow(page, renamed);
  await expect(cancelledRow.getByText('已取消')).toBeVisible();
  await expect(cancelledRow.getByRole('button', { name: '改文字' })).toHaveCount(0);
  await expect(cancelledRow.getByRole('button', { name: '改截止' })).toHaveCount(0);
  await expect(cancelledRow.getByRole('button', { name: '取消' })).toHaveCount(0);
  await expect(cancelledRow.getByRole('button', { name: '明细' })).toBeVisible();
  await expect(cancelledRow.getByRole('button', { name: '删除' })).toBeVisible();

  // 实名明细抽屉：无人投票时空态。
  await cancelledRow.getByRole('button', { name: '明细' }).click();
  const drawer = page.locator('.el-drawer').filter({ hasText: '实名明细' });
  await expect(drawer).toBeVisible();
  await expect(drawer.getByText('暂无投票记录')).toBeVisible();
  await drawer.getByRole('button', { name: '关闭此对话框' }).click();
  await expect(drawer).toBeHidden();

  // 删除：二次确认后行消失。
  await voteRow(page, renamed).getByRole('button', { name: '删除' }).click();
  await page.locator('.el-message-box').getByRole('button', { name: '删除' }).click();
  await expect(page.getByText('投票已删除')).toBeVisible();
  await expect(voteRow(page, renamed)).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('B 端：B14 改文字遇 40901 关对话框、固定文案并刷新列表', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAdmin(page);
  await page.goto('/admin/votes');

  const title = `E2E文字冲突${Date.now()}`;
  const dialog = await openCreateDialog(page);
  await fillTitle(dialog, title);
  await fillTwoOptions(dialog, '方案甲', '方案乙');
  await fillDialogDateTime(dialog, '截止时间', futureDate(2));
  await dialog.getByRole('button', { name: '创建并发布' }).click();
  const row = voteRow(page, title);
  await expect(row).toBeVisible();

  // 改文字对话框：仅改选项文字即可触发 VOT-07 PATCH。
  await row.getByRole('button', { name: '改文字' }).click();
  const editDialog = page.locator('.el-dialog').filter({ hasText: '改文字' });
  await expect(editDialog).toBeVisible();
  await editDialog.getByPlaceholder('选项 2（必填）').fill('方案乙改');

  // 一次生效：PATCH 返回 40901 冲突 envelope（200 不落浏览器资源错误），其余请求放行真实后端。
  const voteDetailPath = (url: URL) => /^\/api\/v1\/b\/votes\/\d+$/.test(url.pathname);
  let intercepted = false;
  await page.route(voteDetailPath, async (route) => {
    if (route.request().method() === 'PATCH' && !intercepted) {
      intercepted = true;
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 40901,
          message: '数据已被他人修改',
          data: { currentVersion: 1 },
          requestId: 'e2e-vote-conflict',
        }),
      });
      return;
    }
    await route.fallback();
  });

  const listReload = page.waitForResponse(
    (response) => new URL(response.url()).pathname === '/api/v1/b/votes',
  );
  await editDialog.getByRole('button', { name: '保存文字' }).click();

  // resolveWriteConflict（vote 域）口径：关对话框 + 固定文案 + 恰好一次列表重取。
  await expect(page.getByText('已被他人修改，请刷新后重新填写')).toBeVisible();
  await expect(editDialog).toBeHidden();
  await listReload;
  await expect(voteRow(page, title)).toBeVisible();

  // 清理：删除本次创建的投票，避免本地库残留。
  await page.unroute(voteDetailPath);
  await voteRow(page, title).getByRole('button', { name: '删除' }).click();
  await page.locator('.el-message-box').getByRole('button', { name: '删除' }).click();
  await expect(page.getByText('投票已删除')).toBeVisible();

  expect(errors).toEqual([]);
});
