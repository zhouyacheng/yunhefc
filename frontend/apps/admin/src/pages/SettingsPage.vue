<script setup lang="ts">
import { isApiError, newIdempotencyKey } from '@yunhefc/api-client';
import { SETTINGS_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type {
  DashboardChartKey,
  DashboardChartVisibility,
  SettingsErrors,
  SettingsForm,
  SystemSettings,
} from '@yunhefc/shared';
import {
  AUTO_CREATE_MATCH_SCORE_MAX,
  AUTO_CREATE_MATCH_SCORE_MIN,
  AUTO_CREATE_MATCH_TEMPLATE_LABELS,
  AUTO_CREATE_MATCH_TEXT_KEYS,
  AUTO_CREATE_MATCH_TEXT_LIMITS,
  AUTO_CREATE_MATCH_TYPE_OPTIONS,
  DASHBOARD_CHART_KEYS,
  DASHBOARD_CHART_LABELS,
  DEFAULT_CANCEL_LOCK_TIME,
  DEFAULT_AUTO_CREATE_MATCH_TEMPLATE,
  DEFAULT_SIGNUP_DEADLINE_TIME,
  HOME_MENU_KEYS,
  HOME_MENU_LABELS,
  SETTINGS_FIELD_RULES,
  SETTINGS_KEYS,
  SETTINGS_REGISTRATION_KEYS,
  SETTINGS_TIME_LABELS,
  allHomeMenusVisible,
  autoCreateMatchTemplateOf,
  settingsErrors,
  toSettingsPayload,
} from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { onBeforeRouteLeave } from 'vue-router';

import { api } from '../api/client';
import { settingsSnapshot } from '../features/settings/snapshot';
import { useSessionStore } from '../stores/session';

interface SettingsResponse {
  settings: SystemSettings;
}

const session = useSessionStore();
const canManage = computed(() => hasPermission(session.permissions, SETTINGS_MANAGE_ANY));

function chartVisibility(isVisible: (key: DashboardChartKey) => boolean): DashboardChartVisibility {
  const charts = {} as DashboardChartVisibility;
  for (const key of DASHBOARD_CHART_KEYS) {
    charts[key] = isVisible(key);
  }
  return charts;
}

function allChartsVisible(): DashboardChartVisibility {
  return chartVisibility(() => true);
}

function emptyForm(): SettingsForm {
  return {
    maxPlayers: null,
    maxGuests: null,
    maxWaitlist: null,
    autoCreateMatch: true,
    autoGrouping: true,
    ...DEFAULT_AUTO_CREATE_MATCH_TEMPLATE,
    signupDeadlineTime: DEFAULT_SIGNUP_DEADLINE_TIME,
    cancelLockTime: DEFAULT_CANCEL_LOCK_TIME,
    dashboardCharts: allChartsVisible(),
    homeMenus: allHomeMenusVisible(),
    miniprogramMinVersion: '',
  };
}

const form = reactive<SettingsForm>(emptyForm());
const errors = ref<SettingsErrors>({});
const loading = ref(false);
const saving = ref(false);
const error = ref('');
const savedSnapshot = ref('');
let requestSeq = 0;

const dirty = computed(
  () =>
    savedSnapshot.value !== '' &&
    !loading.value &&
    savedSnapshot.value !== settingsSnapshot(form),
);

function applySettings(settings: SystemSettings): void {
  for (const key of SETTINGS_KEYS) {
    form[key] = settings[key];
  }
  form.autoCreateMatch = settings.autoCreateMatch;
  form.autoGrouping = settings.autoGrouping;
  Object.assign(form, autoCreateMatchTemplateOf(settings));
  form.signupDeadlineTime = settings.signupDeadlineTime ?? DEFAULT_SIGNUP_DEADLINE_TIME;
  form.cancelLockTime = settings.cancelLockTime ?? DEFAULT_CANCEL_LOCK_TIME;
  form.dashboardCharts = chartVisibility((key) => settings.dashboardCharts[key] !== false);
  form.homeMenus = { ...settings.homeMenus };
  form.miniprogramMinVersion = settings.miniprogramMinVersion ?? '';
  errors.value = {};
  savedSnapshot.value = settingsSnapshot(form);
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

async function confirmLeave(): Promise<boolean> {
  if (!dirty.value || !session.isAuthenticated) {
    return true;
  }
  try {
    await ElMessageBox.confirm(
      '有未保存的修改，确定离开？未保存的修改将丢失。',
      '有未保存的修改',
      {
        confirmButtonText: '放弃修改并离开',
        cancelButtonText: '留在本页',
        type: 'warning',
      },
    );
    return true;
  } catch {
    return false;
  }
}

onBeforeRouteLeave(() => confirmLeave());

function handleBeforeUnload(event: BeforeUnloadEvent): void {
  if (!dirty.value) {
    return;
  }
  event.preventDefault();
  event.returnValue = '';
}

onMounted(() => {
  window.addEventListener('beforeunload', handleBeforeUnload);
  void load();
});

onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', handleBeforeUnload);
});
</script>

<template>
  <section class="settings-page">
    <div class="page-head">
      <div>
        <h2>系统设置</h2>
        <p class="muted">报名默认参数、比赛报名截止/锁定时刻、自动建赛与模板字段、自动分组、首页功能菜单、球队看板图表显隐与小程序最低版本；报名默认值在新建比赛时自动带入，可在比赛里覆盖。</p>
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

    <el-alert
      v-if="dirty && !error"
      class="page-dirty"
      type="warning"
      title="系统设置已修改，尚未保存"
      :closable="false"
      show-icon
    />

    <el-form
      v-if="!error"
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

      <el-card header="比赛报名截止与锁定" class="settings-card">
        <el-form-item :label="SETTINGS_TIME_LABELS.signupDeadlineTime" :error="errors.signupDeadlineTime">
          <el-time-picker
            v-model="form.signupDeadlineTime"
            format="HH:mm"
            value-format="HH:mm"
            step="00:01"
            :clearable="false"
            :disabled="!canManage"
            placeholder="HH:mm"
          />
          <span class="muted small time-hint">开赛前一天</span>
        </el-form-item>
        <el-form-item :label="SETTINGS_TIME_LABELS.cancelLockTime" :error="errors.cancelLockTime">
          <el-time-picker
            v-model="form.cancelLockTime"
            format="HH:mm"
            value-format="HH:mm"
            step="00:01"
            :clearable="false"
            :disabled="!canManage"
            placeholder="HH:mm"
          />
          <span class="muted small time-hint">开赛前一天</span>
        </el-form-item>
        <p class="muted small auto-hint">
          报名截止与锁定均取开赛前一天这两个时刻（默认 20:00 / 20:01，截止不得晚于锁定）；修改只影响之后新建比赛与调整开赛时间后的重算，不回算已创建比赛；单场比赛可在编辑中单独覆盖。
        </p>
      </el-card>

      <el-card header="自动建赛" class="settings-card">
        <el-form-item label="每周一自动创建周六比赛">
          <el-switch v-model="form.autoCreateMatch" :disabled="!canManage" />
        </el-form-item>
        <el-form-item label="比赛类型" :error="errors.autoCreateMatchType">
          <el-select v-model="form.autoCreateMatchType" :disabled="!canManage">
            <el-option
              v-for="option in AUTO_CREATE_MATCH_TYPE_OPTIONS"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          v-for="key in AUTO_CREATE_MATCH_TEXT_KEYS"
          :key="key"
          :label="AUTO_CREATE_MATCH_TEMPLATE_LABELS[key]"
          :error="errors[key]"
        >
          <el-input
            v-model="form[key]"
            :maxlength="AUTO_CREATE_MATCH_TEXT_LIMITS[key]"
            show-word-limit
            :disabled="!canManage"
          />
        </el-form-item>
        <el-form-item label="含外挂">
          <el-switch v-model="form.autoCreateMatchIncludeGuests" :disabled="!canManage" />
        </el-form-item>
        <el-form-item label="主队比分" :error="errors.autoCreateMatchScoreHome">
          <el-input-number
            v-model="form.autoCreateMatchScoreHome"
            :min="AUTO_CREATE_MATCH_SCORE_MIN"
            :max="AUTO_CREATE_MATCH_SCORE_MAX"
            :precision="0"
            :step="1"
            :disabled="!canManage"
            controls-position="right"
          />
        </el-form-item>
        <el-form-item label="客队比分" :error="errors.autoCreateMatchScoreAway">
          <el-input-number
            v-model="form.autoCreateMatchScoreAway"
            :min="AUTO_CREATE_MATCH_SCORE_MIN"
            :max="AUTO_CREATE_MATCH_SCORE_MAX"
            :precision="0"
            :step="1"
            :disabled="!canManage"
            controls-position="right"
          />
        </el-form-item>
        <p class="muted small auto-hint">
          每周一 09:00 创建本周六 16:00–18:00 的比赛，字段取以上配置（赛季取周六年份、报名默认值取本页配置）；该开赛时间已有比赛或补跑时已过开赛时间则跳过；修改只影响之后自动创建的比赛，不回改已创建比赛。
        </p>
      </el-card>

      <el-card header="自动分组" class="settings-card">
        <el-form-item label="每周六自动分组">
          <el-switch v-model="form.autoGrouping" :disabled="!canManage" />
        </el-form-item>
        <p class="muted small auto-hint">
          开启后每周六 12:00 为已锁定且未分组的队内赛/训练赛按「按球员星级均衡」规则自动生成并保存分组；已有分组不覆盖，候选不足 2 人的比赛跳过；关闭后定时任务不再自动分组，已生成分组不受影响。
        </p>
      </el-card>

      <el-card header="小程序版本" class="settings-card">
        <el-form-item label="小程序最低版本" :error="errors.miniprogramMinVersion">
          <el-input
            v-model="form.miniprogramMinVersion"
            placeholder="如 1.2.0，留空表示不限制"
            maxlength="11"
            clearable
            :disabled="!canManage"
          />
        </el-form-item>
        <p class="muted small auto-hint">
          低于该版本的小程序启动时会提示强制更新；格式为三段版本号（如 1.2.0），留空表示不限制。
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
          控制 Web 用户端与小程序首页入口的展示/隐藏（「动态」开关控制首页最近动态区块）；小程序不提供投票入口，该开关仅影响 Web；隐藏仅影响首页展示，不改变页面直达与接口权限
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
          人员统计与 6 张图表独立开关；6 张图表全部关闭时图表区显示「管理员暂未开放看板图表」空态，首页入口保留。
        </p>
      </el-card>

      <p class="muted small boundary">
        修改只影响新建比赛及调整开赛时间后的比赛重算；已创建比赛的报名参数与截止/锁定不回算。分组直接使用球员星级，不再配置权重。
      </p>

      <div class="settings-actions">
        <el-button
          type="primary"
          :class="{ 'is-unsaved': dirty }"
          :disabled="!canManage || loading"
          :loading="saving"
          @click="save"
        >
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

.page-dirty {
  margin-bottom: 16px;
}

.settings-form {
  max-width: 640px;
}

.settings-card + .settings-card {
  margin-top: 16px;
}

.time-hint {
  margin-left: 12px;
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

.settings-actions .is-unsaved {
  box-shadow: 0 0 0 3px rgba(230, 162, 60, 0.35);
}

@media (max-width: 760px) {
  .time-hint {
    display: block;
    margin: 4px 0 0;
  }

  .settings-actions {
    flex-wrap: wrap;
  }
}
</style>
