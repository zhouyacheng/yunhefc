<script setup lang="ts">
import type { ContentPost } from '@yunhefc/shared';
import {
  avatarPlaceholder,
  contentOwnerText,
  formatDateTime,
  isDisplayableAvatarUrl,
} from '@yunhefc/shared';
import { computed, ref } from 'vue';
import { RouterLink } from 'vue-router';

import { markCoverBroken, showCover, type BrokenCovers } from '../features/content/cover-broken';

const props = defineProps<{
  post: ContentPost;
  /** 首页最近动态的紧凑行：正文 2 行，相册仅展示封面与名称。 */
  compact?: boolean;
}>();

const brokenCovers = ref<BrokenCovers>({});

/** 紧凑行本身是整行链接，相册渲染为普通块以避免嵌套 `<a>`；其余展示差异集中在此处。 */
const presentation = computed(() => {
  const compact = !!props.compact;
  const album = props.post.album;
  return {
    compact,
    albumTag: compact ? 'div' : RouterLink,
    albumAttrs: compact || !album ? {} : { to: `/posts/albums/${album.id}` },
    coverFallback: compact ? '相册' : album?.coverThumbnailUrl ? '图片加载失败' : '暂无封面',
  };
});
</script>

<template>
  <div class="content-post-item" :class="{ 'content-post-item--compact': presentation.compact }">
    <header class="content-post__head">
      <span class="content-avatar">
        <img
          v-if="isDisplayableAvatarUrl(props.post.author.avatarUrl)"
          :src="props.post.author.avatarUrl ?? ''"
          alt=""
          loading="lazy"
          decoding="async"
        />
        <template v-else>{{ avatarPlaceholder(props.post.author.name) }}</template>
      </span>
      <div class="content-post__meta">
        <strong>{{ props.post.author.name }}</strong>
        <p class="muted small">{{ formatDateTime(props.post.createdAt) }}</p>
      </div>
    </header>

    <p class="content-post__text">{{ props.post.content }}</p>

    <component
      :is="presentation.albumTag"
      v-if="props.post.album"
      class="content-post__album"
      v-bind="presentation.albumAttrs"
    >
      <span class="content-post__cover">
        <img
          v-if="showCover(brokenCovers, props.post.album.coverThumbnailUrl)"
          :src="props.post.album.coverThumbnailUrl ?? ''"
          alt=""
          @error="markCoverBroken(brokenCovers, props.post.album.coverThumbnailUrl)"
        />
        <span v-else class="muted small">{{ presentation.coverFallback }}</span>
      </span>
      <span class="content-post__album-main">
        <b>{{ props.post.album.title }}</b>
        <small v-if="!presentation.compact">
          {{ contentOwnerText(props.post.album) }} · {{ props.post.album.photoCount }} 张
        </small>
      </span>
    </component>
  </div>
</template>

<style scoped>
.content-post__head {
  display: flex;
  gap: 10px;
  align-items: center;
  margin-bottom: 10px;
}

.content-avatar {
  display: grid;
  flex: 0 0 40px;
  place-items: center;
  width: 40px;
  height: 40px;
  overflow: hidden;
  font-weight: 700;
  color: var(--yh-green-ink);
  background: var(--yh-green-soft);
  border-radius: 50%;
}

.content-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.content-post__meta p {
  margin: 2px 0 0;
}

.content-post__text {
  margin: 0 0 12px;
  line-height: 1.65;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.content-post__album {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 10px;
  margin-bottom: 12px;
  color: inherit;
  text-decoration: none;
  background: var(--yh-surface-soft);
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius-sm);
}

.content-post__cover {
  display: grid;
  flex: 0 0 64px;
  place-items: center;
  width: 64px;
  height: 48px;
  overflow: hidden;
  background: var(--yh-slate-soft);
  border-radius: 8px;
}

.content-post__cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.content-post__album-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.content-post__album-main small {
  color: var(--yh-muted);
}

.content-post-item--compact .content-post__head {
  gap: 8px;
  margin-bottom: 6px;
}

.content-post-item--compact .content-avatar {
  flex-basis: 24px;
  width: 24px;
  height: 24px;
  font-size: 12px;
}

.content-post-item--compact .content-post__meta {
  display: flex;
  flex: 1;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  min-width: 0;
}

.content-post-item--compact .content-post__meta strong {
  font-size: 13px;
}

.content-post-item--compact .content-post__meta p {
  margin: 0;
  font-size: 12px;
  white-space: nowrap;
}

.content-post-item--compact .content-post__text {
  display: -webkit-box;
  max-width: 78ch;
  margin: 0;
  overflow: hidden;
  font-size: 14px;
  line-height: 1.6;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.content-post-item--compact .content-post__album {
  gap: 8px;
  max-width: 78ch;
  padding: 0;
  margin: 8px 0 0;
  background: none;
  border: 0;
  border-radius: 0;
}

.content-post-item--compact .content-post__cover {
  flex-basis: 40px;
  width: 40px;
  height: 30px;
  font-size: 10px;
  border-radius: 6px;
}

.content-post-item--compact .content-post__album-main {
  gap: 0;
}

.content-post-item--compact .content-post__album-main b {
  overflow: hidden;
  font-size: 12px;
  font-weight: 400;
  color: var(--yh-muted);
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
