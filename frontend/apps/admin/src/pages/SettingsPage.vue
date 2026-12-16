<script setup lang="ts">
import { isApiError, newIdempotencyKey } from '@yunhefc/api-client';
import { SETTINGS_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type {
  DashboardChartVisibility,
  SettingsErrors,
  SettingsForm,
  SystemSettings,
} from '@yunhefc/shared';
import {
  DASHBOARD_CHART_KEYS,
  DASHBOARD_CHART_LABELS,
  HOME_MENU_KEYS,
  HOME_MENU_LABELS,
  SETTINGS_FIELD_RULES,
  SETTINGS_KEYS,
  SETTINGS_REGISTRATION_KEYS,
  allHomeMenusVisible,
  settingsErrors,
  toSettingsPayload,
} from '@yunhefc/shared';
import { ElMessage } from 'element-plus';
import { computed, onMounted, reactive, ref } from 'vue';

import { api } from '../api/client';
import { useSessionStore } from '../stores/session';

interface SettingsResponse {
  settings: SystemSettings;
}

const session = useSessionStore();
const canManage = computed(() => hasPermission(session.permissions, SETTINGS_MANAGE_ANY));

function allChartsVisible(): DashboardChartVisibility {
  const charts = {} as DashboardChartVisibility;
  for (const key of DASHBOARD_CHART_KEYS) {
    charts[key] = true;
  }
  return charts;
}

function emptyForm(): SettingsForm {
  return {
    maxPlayers: null,
    maxGuests: null,
    maxWaitlist: null,
    autoCreateMatch: true,
    dashboardCharts: allChartsVisible(),
    homeMenus: allHomeMenusVisible(),
  };
}

const form = reactive<SettingsForm>(emptyForm());
const errors = ref<SettingsErrors>({});
const loading = ref(false);
const saving = ref(false);
const error = ref('');
let requestSeq = 0;

function applySettings(settings: SystemSettings): void {
  for (const key of SETTINGS_KEYS) {
    form[key] = settings[key];
  }
  form.autoCreateMatch = settings.autoCreateMatch;
  form.dashboardCharts = { ...settings.dashboardCharts };
  form.homeMenus = { ...settings.homeMenus };
  errors.value = {};
}

async function load(): Promise<void> {
  const seq = ++requestSeq;
  loading.value = true;
  error.value = '';
  try {
    const result = await api.get<SettingsResponse>('/settings');
    if (seq === requestSeq) {
      applySettings(result.settings);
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

async function save(): Promise<void> {
  if (!canManage.value || saving.value) {
    return;
  }
  const nextErrors = settingsErrors(form);
  errors.value = nextErrors;
  if (Object.keys(nextErrors).length > 0) {
    ElMessage.warning('请先修正标红的设置项');
    return;
  }

  saving.value = true;
  try {
    const result = await api.patch<SettingsResponse>(
      '/settings',
      { settings: toSettingsPayload(form) },
      { idempotencyKey: newIdempotencyKey() },
    );
    applySettings(result.settings);
    ElMessage.success('设置已保存');
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '保存失败，请稍后重试');
  } finally {
    saving.value = false;
  }
}

onMounted(load);
</script>

<template>
  <section class="settings-page">
    <div class="page-head">
      <div>
        <h2>系统设置</h2>
        <p class="muted">报名默认参数、自动建赛、首页功能菜单与球队看板图表显隐；报名参数新建比赛时自动带入，可在比赛里覆盖。</p>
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

    <el-form
      v-else
      v-loading="loading"
      class="settings-form"
      label-width="160px"
      @submit.prevent="save"
    >
      <el-card header="报名默认值" class="settings-card">
        <el-form-item
          v-for="key in SETTINGS_REGISTRATION_KEYS"
          :key="key"
          :label="SETTINGS_FIELD_RULES[key].label"
          :error="errors[key]"
        >
          <el-input-number
            v-model="form[key]"
            :min="SETTINGS_FIELD_RULES[key].min"
            :max="SETTINGS_FIELD_RULES[key].max"
            :precision="0"
            :step="1"
            :disabled="!canManage"
            controls-position="right"
          />
        </el-form-item>
      </el-card>

      <el-card header="自动建赛" class="settings-card">
        <el-form-item label="每周一自动创建周六比赛">
          <el-switch v-model="form.autoCreateMatch" :disabled="!canManage" />
        </el-form-item>
        <p class="muted small auto-hint">
          每周一 09:00 创建本周六 16:00–18:00 的「橙队VS兰队」队内赛；该开赛时间已有比赛或补跑时已过开赛时间则跳过。
        </p>
      </el-card>

      <el-card header="首页功能菜单" class="settings-card">
        <el-form-item
          v-for="key in HOME_MENU_KEYS"
          :key="key"
          :label="HOME_MENU_LABELS[key]"
        >
          <el-switch v-model="form.homeMenus[key]" :disabled="!canManage" />
        </el-form-item>
        <p class="muted small auto-hint">
          控制 Web 用户端与小程序首页入口的展示/隐藏；小程序不提供投票入口，该开关仅影响 Web；隐藏仅影响首页入口，不改变页面直达与接口权限
        </p>
      </el-card>

      <el-card header="球队看板图表" class="settings-card">
        <el-form-item
          v-for="key in DASHBOARD_CHART_KEYS"
          :key="key"
          :label="DASHBOARD_CHART_LABELS[key]"
        >
          <el-switch v-model="form.dashboardCharts[key]" :disabled="!canManage" />
        </el-form-item>
        <p class="muted small auto-hint">
          全部关闭时页面显示空态，首页入口保留。
        </p>
      </el-card>

      <p class="muted small boundary">
        修改只影响新建比赛；已创建比赛的报名参数不回算。分组直接使用球员星级，不再配置权重。
      </p>

      <div class="settings-actions">
        <el-button type="primary" :disabled="!canManage || loading" :loading="saving" @click="save">
          保存设置
        </el-button>
        <span v-if="!canManage" class="muted small">只读：没有管理系统设置的权限。</span>
      </div>
    </el-form>
  </section>
</template>

<style scoped>
.page-head {
  margin-bottom: 16px;
}

.settings-form {
  max-width: 640px;
}

.settings-card + .settings-card {
  margin-top: 16px;
}

.boundary {
  margin: 16px 0 0;
}

.auto-hint {
  margin: 0;
}

.settings-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
}
</style>
