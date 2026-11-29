/**
 * Web/Admin 分页 Feed module 的对外 interface（Vue composable）。
 * 经子路径 `@yunhefc/shared/use-paged-feed` 引用：不进 barrel，
 * 避免依赖 shared barrel 的 api-client 传递解析 vue。
 * 页面消费只读 refs + actions；URL query 同步、boot 门禁留在页面。
 *
 * 只读约定：refs 顶层只读（.value 重赋值运行时告警）；items 条目按可变 T 暴露，
 * 以兼容既有 features 纯函数签名（deep readonly 会产出 readonly[]）。
 * 数据变更一律走 update() 与各 set/reload action——就地改条目虽可写但绕过 core 状态机，属违规用法。
 */
import { onScopeDispose, reactive, shallowReadonly, toRefs } from 'vue';

import type { Page } from './api';
import {
  createPagedFeed,
  emptyPagedFeedState,
  type PagedFeedFetchInput,
  type PagedFeedState,
} from './paged-feed';

export interface UsePagedFeedOptions<T> {
  fetchPage: (input: PagedFeedFetchInput) => Promise<Page<T>>;
  initialKey?: string;
  pageSize?: number;
  pageSizes?: number[];
  errorText?: string;
}

export function usePagedFeed<T>(options: UsePagedFeedOptions<T>) {
  const state = reactive(
    emptyPagedFeedState<T>(options.initialKey ?? '', options.pageSize ?? 10),
  ) as PagedFeedState<T>;
  const feed = createPagedFeed<T>({
    fetchPage: options.fetchPage,
    initialKey: options.initialKey,
    pageSize: options.pageSize,
    pageSizes: options.pageSizes,
    errorText: options.errorText,
    onChange: (next) => Object.assign(state, next),
  });
  onScopeDispose(() => feed.dispose());

  // shallowReadonly：ref 顶层只读（.value 重赋值告警），条目保持 T 类型——
  // deep readonly 会把数组变 readonly[]，与既有 features 纯函数签名不兼容。
  return {
    ...toRefs(shallowReadonly(state)),
    reload: feed.reload,
    reloadFromFirst: feed.reloadFromFirst,
    setPage: feed.setPage,
    setPageSize: feed.setPageSize,
    setKey: feed.setKey,
    refreshKey: feed.refreshKey,
    update: feed.update,
    locate: feed.locate,
    dispose: feed.dispose,
  };
}
