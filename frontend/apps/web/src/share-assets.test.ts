import { existsSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { describe, expect, it } from 'vitest';

/** 小程序朋友圈/分享兜底封面依赖这些站点静态资源，缺失会导致生产封面 404。 */
const SHARE_ASSETS = [
  'logo-1x1.png',
  'share-match-invite-5x4.png',
  'share-match-invite-1x1.png',
  'share-activity-invite-5x4.png',
  'share-activity-invite-1x1.png',
];

describe('public/share 静态分享封面', () => {
  it.each(SHARE_ASSETS)('%s 存在且为 PNG', (name) => {
    const file = fileURLToPath(new URL(`../public/share/${name}`, import.meta.url));
    expect(existsSync(file), name).toBe(true);
    expect(readFileSync(file).subarray(0, 8)).toEqual(
      Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    );
  });
});
