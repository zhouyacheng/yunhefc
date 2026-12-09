/** B17 定时任务共享类型与展示口径（05 §3.12 JOB-01/02、02 §6.19、P-209）。 */

export type ScheduledJobState = 'NORMAL' | 'PAUSED' | 'BLOCKED' | 'ERROR' | 'COMPLETE' | 'NONE';

export interface ScheduledJob {
  jobName: string;
  title: string;
  description: string;
  jobClass: string;
  cron: string | null;
  timeZone: string;
  state: ScheduledJobState;
  stateLabel: string;
  enabled: boolean;
  nextFireTime: string | null;
  previousFireTime: string | null;
  cronEditable: boolean;
}

export interface ScheduledJobList {
  items: ScheduledJob[];
}

export interface ScheduledJobUpdateRequest {
  cron?: string;
  enabled?: boolean;
}

/** 状态标签以后端 `stateLabel` 为准，这里仅作兜底。 */
export const SCHEDULED_JOB_STATE_TEXT: Readonly<Record<ScheduledJobState, string>> = {
  NORMAL: '正常',
  PAUSED: '已停用',
  BLOCKED: '阻塞',
  ERROR: '异常',
  COMPLETE: '已完成',
  NONE: '未注册',
};

export function scheduledJobStateText(
  state: ScheduledJobState,
  stateLabel?: string | null,
): string {
  return stateLabel?.trim() || SCHEDULED_JOB_STATE_TEXT[state] || '—';
}

export function scheduledJobStateTone(
  state: ScheduledJobState,
): 'success' | 'info' | 'warning' | 'danger' {
  if (state === 'NORMAL') {
    return 'success';
  }
  if (state === 'PAUSED') {
    return 'info';
  }
  if (state === 'ERROR') {
    return 'danger';
  }
  return 'warning';
}
