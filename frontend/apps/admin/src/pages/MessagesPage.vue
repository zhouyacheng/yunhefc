<script setup lang="ts">
import { isApiError } from '@yunhefc/api-client';
import { MESSAGE_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type { MessageAdminSummary } from '@yunhefc/shared';
import {
  MESSAGE_CONTENT_MAX,
  MESSAGE_TITLE_MAX,
  creatorDisplayText,
  formatDateTime,
  messageStatusText,
} from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onMounted, reactive, ref } from 'vue';

import {
  createMessage,
  deleteMessage,
  listMessages,
  updateMessage,
} from '../features/message/api';
import {
  MESSAGE_STATUS_OPTIONS,
  createMessageBody,
  emptyMessageForm,
  messageFormErrors,
  messageFormOf,
  updateMessageBody,
} from '../features/message/form';
import { useSessionStore } from '../stores/session';

const session = useSessionStore();
const canManage = computed(() => hasPermission(session.permissions, MESSAGE_MANAGE_ANY));

const rows = ref<MessageAdminSummary[]>([]);
const total = ref(0);
const page = ref(1);
const pageSize = ref(10);
const loading = ref(false);
const error = ref('');
const statusFilter = ref<number | ''>('');
const keyword = ref('');
const busyId = ref<number | null>(null);
let requestSeq = 0;

const dialog = reactive({
  visible: false,
  mode: 'create' as 'create' | 'edit',
  id: 0,
  originalStatus: 0,
  submitting: false,
});
const form = reactive(emptyMessageForm());
const fieldErrors = reactive<Record<string, string>>({});

const dialogTitle = computed(() => (dialog.mode === 'create' ? '新建消息' : '编辑消息'));
const statusOptions = computed(() => {
  if (dialog.mode === 'create') {
    return MESSAGE_STATUS_OPTIONS.filter((option) => option.value !== 2);
  }
  const allowed =
    dialog.originalStatus === 0 ? [0, 1] : dialog.originalStatus === 1 ? [1, 2] : [2, 1];
  return allowed.flatMap((value) => {
    const option = MESSAGE_STATUS_OPTIONS.find((item) => item.value === value);
    return option ? [option] : [];
  });
});

function statusTone(status: number): 'info' | 'success' | 'warning' {
  if (status === 1) {
    return 'success';
  }
  return status === 2 ? 'warning' : 'info';
}

function summaryText(content: string): string {
  return content.length > 40 ? `${content.slice(0, 40)}…` : content;
}

async function load(): Promise<void> {
  const seq = ++requestSeq;
  loading.value = true;
  error.value = '';
  try {
    const result = await listMessages({
      status: statusFilter.value === '' ? undefined : statusFilter.value,
      keyword: keyword.value,
      page: page.value,
      pageSize: pageSize.value,
    });
    if (seq === requestSeq) {
      rows.value = result.items;
      total.value = result.total;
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

function reload(): void {
  page.value = 1;
  void load();
}

function clearErrors(): void {
  Object.keys(fieldErrors).forEach((key) => delete fieldErrors[key]);
}

function openCreate(): void {
  dialog.mode = 'create';
  dialog.id = 0;
  dialog.originalStatus = 0;
  Object.assign(form, emptyMessageForm());
  clearErrors();
  dialog.visible = true;
}

function openEdit(row: MessageAdminSummary): void {
  dialog.mode = 'edit';
  dialog.id = row.id;
  dialog.originalStatus = row.status;
  Object.assign(form, messageFormOf(row));
  clearErrors();
  dialog.visible = true;
}

async function submitDialog(): Promise<void> {
  clearErrors();
  const errors = messageFormErrors(form, dialog.mode, dialog.originalStatus);
  if (Object.keys(errors).length > 0) {
    Object.assign(fieldErrors, errors);
    return;
  }
  if (dialog.submitting) {
    return;
  }
  dialog.submitting = true;
  try {
    await (dialog.mode === 'create'
      ? createMessage(createMessageBody(form))
      : updateMessage(dialog.id, updateMessageBody(form, dialog.originalStatus)));
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '保存失败，请稍后重试');
    return;
  } finally {
    dialog.submitting = false;
  }
  dialog.visible = false;
  ElMessage.success(dialog.mode === 'create' ? '消息已创建' : '消息已更新');
  await load();
}

async function togglePublished(row: MessageAdminSummary): Promise<void> {
  if (!canManage.value || busyId.value !== null) {
    return;
  }
  const target = row.status === 1 ? 2 : 1;
  if (target === 2) {
    try {
      await ElMessageBox.confirm(`下架后「${row.title}」将从首页公告条移除。`, '下架消息', {
        type: 'warning',
        confirmButtonText: '下架',
        cancelButtonText: '取消',
      });
    } catch {
      return;
    }
  }
  busyId.value = row.id;
  try {
    await updateMessage(row.id, { status: target });
    ElMessage.success(target === 1 ? '消息已发布' : '消息已下架');
    await load();
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '操作失败，请稍后重试');
    await load();
  } finally {
    busyId.value = null;
  }
}

async function remove(row: MessageAdminSummary): Promise<void> {
  if (!canManage.value || busyId.value !== null) {
    return;
  }
  try {
    await ElMessageBox.confirm(`删除后「${row.title}」将从首页与列表移除。`, '删除消息', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    });
  } catch {
    return;
  }
  busyId.value = row.id;
  try {
    await deleteMessage(row.id);
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '删除失败，请稍后重试');
    return;
  } finally {
    busyId.value = null;
  }
  ElMessage.success('消息已删除');
  await load();
}

onMounted(load);
</script>

<template>
  <section class="messages-page">
    <div class="page-head">
      <div>
        <h2>消息中心</h2>
        <p class="muted">公共消息发布后会出现在 C 端与小程序首页顶部公告条；仅登录用户可见，不弹窗、不记录已读。</p>
      </div>
      <div class="page-actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" @click="openCreate">新建消息</el-button>
      </div>
    </div>

    <el-alert v-if="error" class="page-error" type="error" :title="error" :closable="false" show-icon>
      <el-button size="small" @click="load">重试</el-button>
    </el-alert>

    <template v-else>
      <p v-if="!canManage" class="muted readonly-hint">只读：没有管理公共消息的权限。</p>

      <div class="filters">
        <el-select v-model="statusFilter" placeholder="全部状态" clearable @change="reload">
          <el-option label="全部状态" value="" />
          <el-option
            v-for="option in MESSAGE_STATUS_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
        <el-input
          v-model="keyword"
          class="keyword"
          placeholder="搜索标题或正文"
          clearable
          @keyup.enter="reload"
        />
        <el-button type="primary" plain @click="reload">搜索</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" row-key="id" empty-text="暂无消息">
        <el-table-column prop="title" label="标题" min-width="200" />
        <el-table-column label="正文摘要" min-width="260">
          <template #default="{ row }">{{ summaryText(row.content) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusTone(row.status)">{{ messageStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="发布时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.publishedAt) }}</template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="创建人" width="120">
          <template #default="{ row }">
            {{ creatorDisplayText({ name: row.createdByName, userId: row.createdBy }) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canManage" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button
              v-if="canManage"
              link
              :type="row.status === 1 ? 'warning' : 'success'"
              :loading="busyId === row.id"
              @click="togglePublished(row)"
            >
              {{ row.status === 1 ? '下架' : '发布' }}
            </el-button>
            <el-button v-if="canManage" link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @current-change="load"
          @size-change="reload"
        />
      </div>
    </template>

    <el-dialog v-model="dialog.visible" :title="dialogTitle" width="620px">
      <el-form label-position="top" @submit.prevent>
        <el-form-item label="标题" :error="fieldErrors.title">
          <el-input
            v-model="form.title"
            :maxlength="MESSAGE_TITLE_MAX"
            show-word-limit
            placeholder="消息标题"
          />
        </el-form-item>
        <el-form-item label="正文" :error="fieldErrors.content">
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="6"
            :maxlength="MESSAGE_CONTENT_MAX"
            show-word-limit
            placeholder="消息正文，首页公告条展示标题与正文摘要"
          />
        </el-form-item>
        <el-form-item label="状态" :error="fieldErrors.status">
          <el-select v-model="form.status">
            <el-option
              v-for="option in statusOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
          <p class="field-hint">新建可保存为草稿或直接发布；已发布消息可在列表页下架。</p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="dialog.submitting" @click="submitDialog">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.messages-page {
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

.filters {
  display: flex;
  gap: 8px;
  align-items: center;
}

.filters .keyword {
  max-width: 280px;
}

.pagination {
  display: flex;
  justify-content: flex-end;
}

.field-hint {
  margin: 6px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.readonly-hint {
  margin: 0;
}
</style>
