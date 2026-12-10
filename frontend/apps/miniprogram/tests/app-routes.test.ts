import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { describe, expect, it } from 'vitest';

// P-212：投票列表与详情页已取消注册；页面文件暂保留，防止误恢复路由。
describe('app 路由注册', () => {
  const appJson = JSON.parse(
    readFileSync(fileURLToPath(new URL('../miniprogram/app.json', import.meta.url)), 'utf8'),
  ) as { pages: string[] };

  it('不注册投票列表页与投票详情页', () => {
    expect(appJson.pages).not.toContain('pages/votes/index');
    expect(appJson.pages).not.toContain('pages/vote-detail/index');
  });
});
