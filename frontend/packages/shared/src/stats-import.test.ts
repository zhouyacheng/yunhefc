import { describe, expect, it } from 'vitest';

import { statsImportPlayerText, statsImportSeasonText } from './stats-import';

describe('stats import display', () => {
  it('labels HIST as the merged 2024–2025 history season', () => {
    expect(statsImportSeasonText('HIST')).toBe('HIST（2024–2025 合并历史）');
    expect(statsImportSeasonText('2026')).toBe('2026');
  });

  it('falls back when the player profile is missing', () => {
    expect(statsImportPlayerText({ playerId: 7, playerName: '张三', playerJersey: 9 })).toBe(
      '张三 #9',
    );
    expect(statsImportPlayerText({ playerId: 7, playerName: '张三', playerJersey: null })).toBe(
      '张三',
    );
    expect(statsImportPlayerText({ playerId: 7, playerName: null, playerJersey: null })).toBe(
      '球员 #7',
    );
  });
});
