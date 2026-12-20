<script setup lang="ts">
import { isApiError } from '@yunhefc/api-client';
import { JOB_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type { ScheduledJob } from '@yunhefc/shared';
import {
  creatorDisplayText,
  formatDateTime,
  scheduledJobStateText,
  scheduledJobStateTone,
} from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onMounted, reactive, ref } from 'vue';

import { listJobs, updateJob } from '../features/jobs/api';
import { useSessionStore } from '../stores/session';

const session = useSessionStore();
const canManage = computed(() => hasPermission(session.permissions, JOB_MANAGE_ANY));

const rows = ref<ScheduledJob[]>([]);
const loading = ref(false);
const error = ref('');
const busyJob = ref<string | null>(null);
let requestSeq = 0;

const dialog = reactive({
  visible: false,
  mode: 'edit' as 'edit' | 'enable',
  jobName: '',
  title: '',
  cron: '',
  submitting: false,
});

const dialogTitle = computed(() => (dialog.mode === 'edit' ? '编辑执行计划' : '新建任务'));
const disabledJobs = computed(() => rows.value.filter((row) => row.cronEditable && !row.enabled));

function jobBy(name: string): ScheduledJob | undefined {
  return rows.value.find((row) => row.jobName === name);
}

function replaceRow(updated: ScheduledJob): void {
  const index = rows.value.findIndex((row) => row.jobName === updated.jobName);
  if (index >= 0) {
    rows.value.splice(index, 1, updated);
  }
}

async function load(): Promise<void> {
  const seq = ++requestSeq;
  loading.value = true;
  error.value = '';
  try {
    const result = await listJobs();
    if (seq === requestSeq) {
      rows.value = result.items;
    }
  } catch (caught) {
    if (seq === requestSeq) {
      error.value = isApiError(caught) ? caught.message : '加载失败，请稍后重试';
    }
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

function openDialog(mode: 'edit' | 'enable', job: ScheduledJob): void {
  dialog.mode = mode;
  dialog.visible = true;
  dialog.jobName = job.jobName;
  dialog.title = job.title;
  dialog.cron = job.cron ?? '';
  dialog.submitting = false;
}

function openEdit(row: ScheduledJob): void {
  if (!canManage.value || !row.cronEditable) {
    return;
  }
  openDialog('edit', row);
}

function openEnableTask(): void {
  if (!canManage.value) {
    return;
  }
  const first = disabledJobs.value[0];
  if (!first) {
    ElMessage.info('没有可启用的 cron 任务');
    return;
  }
  openDialog('enable', first);
}

function onCandidateChange(jobName: string): void {
  const job = jobBy(jobName);
  if (job) {
    dialog.title = job.title;
    dialog.cron = job.cron ?? '';
  }
}

async function submitDialog(): Promise<void> {
  const cron = dialog.cron.trim();
  if (dialog.mode === 'enable' && !dialog.jobName) {
    ElMessage.warning('请选择任务类型');
    return;
  }
  if (!cron) {
    ElMessage.warning('请输入 cron 表达式');
    return;
  }
  if (dialog.submitting) {
    return;
  }
  dialog.submitting = true;
  try {
    const updated = await updateJob(
      dialog.jobName,
      dialog.mode === 'edit' ? { cron } : { cron, enabled: true },
    );
    replaceRow(updated);
    dialog.visible = false;
    ElMessage.success(dialog.mode === 'edit' ? '执行计划已更新' : '任务已启用');
  } catch (caught) {
    const fallback = dialog.mode === 'edit' ? '保存失败，请稍后重试' : '启用失败，请稍后重试';
    ElMessage.error(isApiError(caught) ? caught.message : fallback);
  } finally {
    dialog.submitting = false;
  }
}

async function setEnabled(row: ScheduledJob, enabled: boolean): Promise<void> {
  if (!canManage.value || busyJob.value) {
    return;
  }
  if (!enabled) {
    try {
      await ElMessageBox.confirm(
        `停用后「${row.title}」将不再触发，可随时启用；不会删除任务定义。`,
        '停用定时任务',
        { type: 'warning', confirmButtonText: '停用', cancelButtonText: '取消' },
      );
    } catch {
      return;
    }
  }
  busyJob.value = row.jobName;
  try {
    const updated = await updateJob(row.jobName, { enabled });
    replaceRow(updated);
    ElMessage.success(enabled ? '任务已启用' : '任务已停用');
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '操作失败，请稍后重试');
  } finally {
    busyJob.value = null;
  }
}

onMounted(load);
</script>

<template>
  <section class="jobs-page">
    <div class="page-head">
      <div>
        <h2>定时任务</h2>
        <p class="muted">系统内置任务按设定时间自动执行。可调整执行时间，或暂停/恢复任务；暂停只暂时停止执行，可随时重新开启。</p>
      </div>
      <div class="page-actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" @click="openEnableTask">新建任务</el-button>
      </div>
    </div>

    <el-alert
      v-if="error"
      class="page-error"
      type="error"
      :title="error"
      :closable="false"
      show-icon
    >
      <el-button size="small" @click="load">重试</el-button>
    </el-alert>

    <template v-else>
      <p v-if="!canManage" class="muted readonly-hint">只读：没有管理定时任务的权限。</p>

      <el-table v-loading="loading" :data="rows" row-key="jobName" empty-text="暂无任务">
        <el-table-column label="任务" min-width="260">
          <template #default="{ row }">
            <div class="job-title">{{ row.title }}</div>
            <div class="job-meta">{{ row.description }}</div>
            <div class="job-meta mono">{{ row.jobName }} · {{ row.jobClass }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="scheduledJobStateTone(row.state)">
              {{ scheduledJobStateText(row.state, row.stateLabel) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="cron" min-width="180">
          <template #default="{ row }">
            <code v-if="row.cron" class="cron">{{ row.cron }}</code>
            <span v-else class="muted">固定间隔</span>
            <div class="job-meta">{{ row.timeZone }}</div>
          </template>
        </el-table-column>
        <el-table-column label="创建人" width="100">
          <template #default>{{ creatorDisplayText({ system: true }) }}</template>
        </el-table-column>
        <el-table-column label="上次执行" min-width="150">
          <template #default="{ row }">{{ formatDateTime(row.previousFireTime) }}</template>
        </el-table-column>
        <el-table-column label="下次执行" min-width="150">
          <template #default="{ row }">{{ formatDateTime(row.nextFireTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="canManage && row.cronEditable"
              link
              type="primary"
              @click="openEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-if="canManage && row.enabled"
              link
              type="danger"
              :loading="busyJob === row.jobName"
              @click="setEnabled(row, false)"
            >
              停用
            </el-button>
            <el-button
              v-if="canManage && !row.enabled"
              link
              type="success"
              :loading="busyJob === row.jobName"
              @click="setEnabled(row, true)"
            >
              启用
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </template>

    <el-dialog v-model="dialog.visible" :title="dialogTitle" width="520px">
      <p v-if="dialog.mode === 'edit'" class="dialog-subject">{{ dialog.title }}</p>
      <el-form label-position="top" @submit.prevent>
        <el-form-item v-if="dialog.mode === 'enable'" label="任务类型">
          <el-select
            v-model="dialog.jobName"
            placeholder="选择停用的 cron 任务"
            @change="onCandidateChange"
          >
            <el-option
              v-for="job in disabledJobs"
              :key="job.jobName"
              :label="job.title"
              :value="job.jobName"
            />
          </el-select>
          <p class="field-hint">
            仅可从当前停用的 cron 任务中选择；Outbox 等固定间隔任务请在行内启用。
          </p>
        </el-form-item>
        <el-form-item label="cron 表达式">
          <el-input v-model="dialog.cron" placeholder="0 0 9 ? * MON" />
          <p class="field-hint">
            Quartz 6 段式（秒 分 时 日 月 周），时区 Asia/Shanghai；执行间隔不得小于 1 分钟。
          </p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="dialog.submitting" @click="submitDialog">
          {{ dialog.mode === 'edit' ? '保存' : '启用' }}
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.jobs-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.page-head h2 {
  margin: 0 0 4px;
}

.page-actions {
  display: flex;
  gap: 8px;
}

.job-title {
  font-weight: 600;
}

.job-meta {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.mono {
  font-family: var(--el-font-family-mono, monospace);
}

.cron {
  font-family: var(--el-font-family-mono, monospace);
}

.field-hint {
  margin: 6px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.dialog-subject {
  margin: 0 0 12px;
  font-weight: 600;
}

.readonly-hint {
  margin: 0;
}
</style>
