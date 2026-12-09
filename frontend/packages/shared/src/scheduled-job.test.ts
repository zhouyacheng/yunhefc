import { describe, expect, it } from 'vitest';

import {
  SCHEDULED_JOB_STATE_TEXT,
  scheduledJobStateText,
  scheduledJobStateTone,
} from './scheduled-job';

describe('scheduledJobStateText', () => {
  it('prefers the backend label and falls back to the local table', () => {
    expect(scheduledJobStateText('NORMAL', '正常')).toBe('正常');
    expect(scheduledJobStateText('PAUSED')).toBe('已停用');
    expect(scheduledJobStateText('ERROR', '')).toBe('异常');
    expect(scheduledJobStateText('NORMAL', '  ')).toBe('正常');
  });

  it('covers every state', () => {
    expect(Object.keys(SCHEDULED_JOB_STATE_TEXT)).toHaveLength(6);
  });
});

describe('scheduledJobStateTone', () => {
  it('maps running, paused and error states to tag tones', () => {
    expect(scheduledJobStateTone('NORMAL')).toBe('success');
    expect(scheduledJobStateTone('PAUSED')).toBe('info');
    expect(scheduledJobStateTone('ERROR')).toBe('danger');
    expect(scheduledJobStateTone('BLOCKED')).toBe('warning');
  });
});
