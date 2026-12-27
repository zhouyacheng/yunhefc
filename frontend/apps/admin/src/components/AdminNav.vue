<script setup lang="ts">
import logoUrl from '../assets/logo.png';
import type { AdminNavGroupView } from '../sections';
import { webUrl } from '../web-url';

defineProps<{
  groups: ReadonlyArray<AdminNavGroupView>;
  activePath: string;
  closable?: boolean;
}>();

const emit = defineEmits<{
  select: [index: string];
  close: [];
}>();
</script>

<template>
  <div class="admin-brand">
    <img class="admin-brand-logo" :src="logoUrl" alt="云河FC" />
    <div class="admin-brand-text">
      <strong>云河FC</strong>
      <span>管理后台</span>
    </div>
    <button
      v-if="closable"
      type="button"
      class="admin-icon-button admin-drawer-close"
      aria-label="关闭导航"
      @click="emit('close')"
    >
      <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true">
        <path
          d="M6 6l12 12M18 6L6 18"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
        />
      </svg>
    </button>
  </div>
  <el-menu :default-active="activePath" router class="admin-menu" @select="emit('select', $event)">
    <el-menu-item-group v-for="group in groups" :key="group.label" :title="group.label">
      <el-menu-item v-for="item in group.items" :key="item.section" :index="item.path">
        {{ item.label }}
      </el-menu-item>
    </el-menu-item-group>
  </el-menu>
  <div v-if="webUrl" class="admin-side-foot">
    <el-button tag="a" :href="webUrl">返回前台</el-button>
  </div>
</template>
