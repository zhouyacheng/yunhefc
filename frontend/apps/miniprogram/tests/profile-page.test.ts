import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { describe, expect, it } from 'vitest';

const read = (relative: string): string =>
  readFileSync(fileURLToPath(new URL(relative, import.meta.url)), 'utf8');

describe('MP07 我的页版本号展示', () => {
  it('页脚展示当前版本号', () => {
    const wxml = read('../miniprogram/pages/profile/index.wxml');
    expect(wxml).toContain('class="version-footer"');
    expect(wxml).toContain('当前版本 {{appVersion}}');
  });

  it('版本号来自 currentAppVersion', () => {
    const ts = read('../miniprogram/pages/profile/index.ts');
    expect(ts).toMatch(/import \{[^}]*currentAppVersion[^}]*\} from '\.\.\/\.\.\/utils\/version';/);
    expect(ts).toContain('appVersion: currentAppVersion()');
  });
});
