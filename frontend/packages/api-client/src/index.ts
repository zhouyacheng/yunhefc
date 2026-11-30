export { emptyPage, isPage, readLabel } from '@yunhefc/shared';

export { resolveWriteConflict, writeConflict } from './conflict';
export type { WriteConflict, WriteConflictDomain, WriteConflictKind } from './conflict';
export { ApiClient, createApiClient } from './client';
export type {
  ApiClientOptions,
  Namespace,
  QueryParams,
  QueryValue,
  RequestOptions,
} from './client';
export {
  ApiError,
  ERROR_CODES,
  describeError,
  isApiError,
  isObjectForbidden,
  isSectionForbidden,
  isUnauthorized,
  isVersionConflict,
} from './errors';
export { newIdempotencyKey } from './idempotency';
export { buildLoginUrl, safeRedirectPath } from './redirect';
export type { RedirectOptions } from './redirect';
