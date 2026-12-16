import { describe, expect, it } from 'vitest';

import { ACCOUNT_DISABLED, errorMessage } from '../miniprogram/utils/api-errors';
import { ApiError } from '../miniprogram/utils/request';

describe('小程序错误文案映射', () => {
  it('已注销账号固定提示重新注册入队，不采用服务端文案', () => {
    expect(errorMessage(new ApiError(ACCOUNT_DISABLED, '账号已注销', 401), '兜底')).toBe(
      '账号已注销，可通过手机号重新注册入队',
    );
  });

  it('其他错误码与未知错误行为不变', () => {
    expect(errorMessage(new ApiError(40103, '账号已锁定，请稍后再试', 401), '兜底')).toBe(
      '账号已锁定，请稍后再试',
    );
    expect(errorMessage(new Error(''), '兜底')).toBe('兜底');
    expect(errorMessage('unknown', '兜底')).toBe('兜底');
  });
});
