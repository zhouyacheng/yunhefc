import { describe, expect, it } from 'vitest';

import {
  MESSAGE_CONTENT_MAX,
  MESSAGE_STATUS_TEXT,
  MESSAGE_TITLE_MAX,
  messageStatusText,
} from './message';

describe('message presentation', () => {
  it('maps status codes to Chinese labels', () => {
    expect(MESSAGE_STATUS_TEXT[0]).toBe('草稿');
    expect(MESSAGE_STATUS_TEXT[1]).toBe('已发布');
    expect(MESSAGE_STATUS_TEXT[2]).toBe('已下架');
    expect(messageStatusText(1)).toBe('已发布');
    expect(messageStatusText(9)).toBe('未知状态');
  });

  it('keeps the frozen limits', () => {
    expect(MESSAGE_TITLE_MAX).toBe(128);
    expect(MESSAGE_CONTENT_MAX).toBe(2000);
  });
});
