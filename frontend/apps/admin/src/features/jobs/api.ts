/** JOB-01/JOB-02 接口封装（05 §3.12）；页面不直接拼请求。写接口统一带 Idempotency-Key。 */
import { newIdempotencyKey } from '@yunhefc/api-client';
import type { ScheduledJob, ScheduledJobList, ScheduledJobUpdateRequest } from '@yunhefc/shared';

import { api } from '../../api/client';

/** JOB-01：内置任务清单，固定 10 项、不分页。 */
export function listJobs(): Promise<ScheduledJobList> {
  return api.get<ScheduledJobList>('/jobs');
}

/** JOB-02：编辑 cron 或启用/停用；至少提供一项。 */
export function updateJob(jobName: string, body: ScheduledJobUpdateRequest): Promise<ScheduledJob> {
  return api.patch<ScheduledJob>(`/jobs/${encodeURIComponent(jobName)}`, body, {
    idempotencyKey: newIdempotencyKey(),
  });
}
