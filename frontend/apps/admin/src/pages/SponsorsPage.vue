<script setup lang="ts">
import type { SponsorAdminSummary } from '@yunhefc/shared';
import { creatorDisplayText, sponsorTierName } from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onMounted, reactive, ref } from 'vue';

import {
  createSponsor,
  deleteSponsor,
  listSponsors,
  moveSponsor,
  updateSponsor,
  uploadSponsorLogo,
} from '../features/sponsor/api';
import {
  SPONSOR_TIER_OPTIONS,
  createSponsorBody,
  emptySponsorForm,
  sponsorFormErrors,
  sponsorFormOf,
  updateSponsorBody,
  validateSponsorLogo,
} from '../features/sponsor/form';

const rows = ref<SponsorAdminSummary[]>([]);
const loading = ref(true);
const error = ref('');
const tierFilter = ref<number | ''>('');
const keyword = ref('');

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', id: 0 });
const form = reactive(emptySponsorForm());
const fieldErrors = reactive<Record<string, string>>({});
const logoPreview = ref('');
const logoObjectKey = ref<string | null>(null);
const uploading = ref(false);
const saving = ref(false);
const fileInput = ref<HTMLInputElement | null>(null);
let previewBlob: string | null = null;

const hasKeyword = computed(() => keyword.value.trim().length > 0);

const filteredRows = computed(() => {
  const key = keyword.value.trim();
  return rows.value.filter((row) => {
    if (tierFilter.value !== '' && row.tier !== tierFilter.value) {
      return false;
    }
    return !key || row.name.includes(key);
  });
});

function descriptionText(row: SponsorAdminSummary): string {
  const text = row.description ?? '';
  return text ? (text.length > 30 ? `${text.slice(0, 30)}…` : text) : '—';
}

function tierPeers(row: SponsorAdminSummary): SponsorAdminSummary[] {
  return rows.value
    .filter((item) => item.tier === row.tier)
    .slice()
    .sort((a, b) => a.sortOrder - b.sortOrder || a.id - b.id);
}

function canMove(row: SponsorAdminSummary, direction: 'up' | 'down'): boolean {
  if (hasKeyword.value) {
    return false;
  }
  const peers = tierPeers(row);
  const index = peers.findIndex((item) => item.id === row.id);
  return direction === 'up' ? index > 0 : index >= 0 && index < peers.length - 1;
}

async function load(): Promise<void> {
  loading.value = true;
  error.value = '';
  try {
    rows.value = (await listSponsors()).items;
  } catch {
    error.value = '赞助商加载失败，请稍后重试';
  } finally {
    loading.value = false;
  }
}

function clearPreview(): void {
  if (previewBlob) {
    URL.revokeObjectURL(previewBlob);
    previewBlob = null;
  }
}

function resetForm(): void {
  Object.assign(form, emptySponsorForm());
  Object.keys(fieldErrors).forEach((key) => delete fieldErrors[key]);
  clearPreview();
  logoPreview.value = '';
  logoObjectKey.value = null;
}

function openCreate(): void {
  dialog.mode = 'create';
  dialog.id = 0;
  resetForm();
  dialog.visible = true;
}

function openEdit(row: SponsorAdminSummary): void {
  dialog.mode = 'edit';
  dialog.id = row.id;
  resetForm();
  Object.assign(form, sponsorFormOf(row));
  logoPreview.value = row.logoUrl;
  dialog.visible = true;
}

function pickLogo(): void {
  if (!uploading.value) {
    fileInput.value?.click();
  }
}

async function onFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file) {
    return;
  }
  const invalid = validateSponsorLogo(file);
  if (invalid) {
    ElMessage.warning(invalid);
    return;
  }
  clearPreview();
  previewBlob = URL.createObjectURL(file);
  logoPreview.value = previewBlob;
  logoObjectKey.value = null;
  uploading.value = true;
  try {
    const uploaded = await uploadSponsorLogo(file);
    logoObjectKey.value = uploaded.objectKey;
    logoPreview.value = uploaded.signedUrl || previewBlob;
  } catch {
    clearPreview();
    logoPreview.value = dialog.mode === 'edit' ? (rows.value.find((row) => row.id === dialog.id)?.logoUrl ?? '') : '';
    ElMessage.error('上传失败，请稍后重试');
  } finally {
    uploading.value = false;
  }
}

async function save(): Promise<void> {
  Object.keys(fieldErrors).forEach((key) => delete fieldErrors[key]);
  const errors = sponsorFormErrors(form, Boolean(logoPreview.value));
  Object.assign(fieldErrors, errors);
  if (Object.keys(errors).length > 0) {
    return;
  }
  saving.value = true;
  try {
    if (dialog.mode === 'create') {
      if (!logoObjectKey.value) {
        fieldErrors.logo = '请上传 Logo';
        return;
      }
      await createSponsor(createSponsorBody(form, logoObjectKey.value));
      ElMessage.success('已新增');
    } else {
      await updateSponsor(dialog.id, updateSponsorBody(form, logoObjectKey.value));
      ElMessage.success('已保存');
    }
    dialog.visible = false;
    await load();
  } catch (caught) {
    ElMessage.error((caught as { message?: string }).message || '保存失败，请稍后重试');
  } finally {
    saving.value = false;
  }
}

async function move(row: SponsorAdminSummary, direction: 'up' | 'down'): Promise<void> {
  if (!canMove(row, direction)) {
    return;
  }
  try {
    await moveSponsor(row.id, direction);
    await load();
  } catch {
    ElMessage.error('调整顺序失败，请稍后重试');
  }
}

async function remove(row: SponsorAdminSummary): Promise<void> {
  const confirmed = await ElMessageBox.confirm(
    `伪删除「${row.name}」？删除后赞助墙与管理列表不再展示，Logo 对象将 best-effort 清理。`,
    '删除赞助商',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  )
    .then(() => true)
    .catch(() => false);
  if (!confirmed) {
    return;
  }
  try {
    await deleteSponsor(row.id);
    ElMessage.success('已删除');
    await load();
  } catch {
    ElMessage.error('删除失败，请稍后重试');
  }
}

onMounted(load);
</script>

<template>
  <section>
    <div class="page-head">
      <div>
        <h2>赞助管理</h2>
        <p class="muted">创建与维护三级赞助商；组内上移/下移调整展示顺序，改等级后位于新等级末尾。</p>
      </div>
      <el-button type="primary" @click="openCreate">新增赞助商</el-button>
    </div>

    <div class="toolbar">
      <el-select v-model="tierFilter" placeholder="全部等级" style="width: 160px">
        <el-option label="全部等级" value="" />
        <el-option
          v-for="tier in SPONSOR_TIER_OPTIONS"
          :key="tier.value"
          :label="tier.label"
          :value="tier.value"
        />
      </el-select>
      <el-input
        v-model="keyword"
        placeholder="按名称搜索"
        clearable
        style="width: 240px"
      />
      <span v-if="hasKeyword" class="muted small">搜索生效时禁用上移/下移</span>
    </div>

    <el-table v-loading="loading" :data="filteredRows" row-key="id">
      <el-table-column label="Logo" width="120">
        <template #default="{ row }">
          <img v-if="row.logoUrl" :src="row.logoUrl" :alt="row.name" class="sponsor-logo-img" />
        </template>
      </el-table-column>
      <el-table-column prop="name" label="名称" min-width="150" />
      <el-table-column label="等级" width="120">
        <template #default="{ row }">
          <el-tag>{{ sponsorTierName(row.tier) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="简介" min-width="220">
        <template #default="{ row }">
          <span class="muted">{{ descriptionText(row) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="创建人" min-width="110">
        <template #default="{ row }">
          {{ creatorDisplayText({ name: row.createdByName, userId: row.createdBy }) }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="260">
        <template #default="{ row }">
          <el-button link :disabled="!canMove(row, 'up')" @click="move(row, 'up')">上移</el-button>
          <el-button link :disabled="!canMove(row, 'down')" @click="move(row, 'down')">下移</el-button>
          <el-button link @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-empty v-if="!loading && !filteredRows.length" description="暂无赞助商" />
    <div v-if="error" class="page-error">
      {{ error }}
      <el-button link type="primary" @click="load">重试</el-button>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增赞助商' : '编辑赞助商'"
      width="560px"
    >
      <el-form label-width="88px">
        <el-form-item label="名称" :error="fieldErrors.name">
          <el-input v-model="form.name" maxlength="50" show-word-limit />
        </el-form-item>
        <el-form-item label="等级">
          <el-select v-model="form.tier" style="width: 100%">
            <el-option
              v-for="tier in SPONSOR_TIER_OPTIONS"
              :key="tier.value"
              :label="tier.label"
              :value="tier.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="简介" :error="fieldErrors.description">
          <el-input v-model="form.description" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
        <el-form-item label="Logo" :error="fieldErrors.logo">
          <div class="sponsor-logo-field">
            <img v-if="logoPreview" :src="logoPreview" alt="Logo" class="sponsor-logo-preview" />
            <span v-else class="muted">未选择 Logo</span>
            <el-button size="small" :loading="uploading" @click="pickLogo">
              {{ logoPreview ? '更换 Logo' : '选择 Logo' }}
            </el-button>
            <input
              ref="fileInput"
              type="file"
              accept="image/jpeg,image/png,image/webp"
              hidden
              @change="onFileChange"
            />
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="uploading" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.page-head {
  margin-bottom: 16px;
}

.toolbar {
  flex-wrap: wrap;
  margin-bottom: 16px;
}
</style>
