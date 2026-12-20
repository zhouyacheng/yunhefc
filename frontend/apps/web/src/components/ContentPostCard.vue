<script setup lang="ts">
import type { ContentPost } from '@yunhefc/shared';
import {
  avatarPlaceholder,
  contentOwnerText,
  formatDateTime,
  isDisplayableAvatarUrl,
} from '@yunhefc/shared';
import { ref } from 'vue';
import { RouterLink } from 'vue-router';

import { markCoverBroken, showCover, type BrokenCovers } from '../features/content/cover-broken';

const props = withDefaults(
  defineProps<{
    post: ContentPost;
    /** 首页整卡是链接时关闭相册嵌套链接，避免嵌套 a 标签。 */
    albumLink?: boolean;
  }>(),
  { albumLink: true },
);

const brokenCovers = ref<BrokenCovers>({});
</script>

<template>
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
    :is="props.albumLink && props.post.album ? RouterLink : 'div'"
    v-if="props.post.album"
    class="content-post__album"
    v-bind="props.albumLink ? { to: `/posts/albums/${props.post.album.id}` } : {}"
  >
    <span class="content-post__cover">
      <img
        v-if="showCover(brokenCovers, props.post.album.coverThumbnailUrl)"
        :src="props.post.album.coverThumbnailUrl ?? ''"
        alt=""
        @error="markCoverBroken(brokenCovers, props.post.album.coverThumbnailUrl)"
      />
      <span v-else class="muted small">
        {{ props.post.album.coverThumbnailUrl ? '图片加载失败' : '暂无封面' }}
      </span>
    </span>
    <span class="content-post__album-main">
      <b>{{ props.post.album.title }}</b>
      <small>{{ contentOwnerText(props.post.album) }} · {{ props.post.album.photoCount }} 张</small>
    </span>
  </component>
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
</style>
