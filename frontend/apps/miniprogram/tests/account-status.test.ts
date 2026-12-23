import { describe, expect, it } from 'vitest';

import {
  ACCOUNT_STATUS_ACTIVE,
  ACCOUNT_STATUS_DISABLED,
  ACCOUNT_STATUS_PENDING,
  isActiveAccount,
} from '../miniprogram/utils/account-status';

describe('account status', () => {
  it('only treats ACTIVE as active', () => {
    expect(isActiveAccount({ status: ACCOUNT_STATUS_ACTIVE })).toBe(true);
    expect(isActiveAccount({ status: ACCOUNT_STATUS_PENDING })).toBe(false);
    expect(isActiveAccount({ status: ACCOUNT_STATUS_DISABLED })).toBe(false);
    expect(isActiveAccount(null)).toBe(false);
    expect(isActiveAccount(undefined)).toBe(false);
  });
});
