import { afterAll, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from '../miniprogram/utils/request';

const mocks = vi.hoisted(() => ({
  loginWithPassword: vi.fn(),
  loginWithWechat: vi.fn(),
  refreshUnreadBadge: vi.fn(),
  hasAgreedToAgreements: vi.fn(),
  recordAgreementConsent: vi.fn(),
  navigateAfterAuth: vi.fn(),
}));

vi.mock('../miniprogram/utils/agreement', async () => {
  const actual = await vi.importActual<typeof import('../miniprogram/utils/agreement')>(
    '../miniprogram/utils/agreement',
  );
  return {
    ...actual,
    hasAgreedToAgreements: mocks.hasAgreedToAgreements,
    recordAgreementConsent: mocks.recordAgreementConsent,
  };
});

vi.mock('../miniprogram/utils/session', () => ({
  loginWithPassword: mocks.loginWithPassword,
  loginWithWechat: mocks.loginWithWechat,
}));

vi.mock('../miniprogram/utils/notifications', () => ({
  refreshUnreadBadge: mocks.refreshUnreadBadge,
}));

vi.mock('../miniprogram/utils/invite', () => ({
  inviteBindPath: vi.fn(() => '/pages/phone-bind/index'),
  inviteTokenFromQuery: vi.fn(() => ''),
  navigateAfterAuth: mocks.navigateAfterAuth,
}));

interface LoginPage {
  data: Record<string, unknown> & {
    agreed: boolean;
    error: string;
    phone: string;
    password: string;
  };
  setData(patch: Record<string, unknown>): void;
  onLoad(query: Record<string, string | undefined>): void;
  submit(): Promise<void>;
  wechatLogin(): Promise<void>;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/login/index');
});

afterAll(() => {
  vi.unstubAllGlobals();
});

beforeEach(() => {
  vi.clearAllMocks();
  mocks.hasAgreedToAgreements.mockReturnValue(false);
  mocks.loginWithPassword.mockResolvedValue({});
  mocks.loginWithWechat.mockResolvedValue({ needBindPhone: false, user: {} });
});

function pageInstance(): LoginPage {
  const page = Object.create(pageConfig) as LoginPage;
  page.data = { ...pageConfig.data } as LoginPage['data'];
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

describe('MP01 登录页协议同意', () => {
  it('未勾选时手机号密码登录被拦截，不记录同意', async () => {
    const page = pageInstance();
    page.onLoad({});
    page.data.phone = '13800138000';
    page.data.password = 'abc12345';

    await page.submit();

    expect(mocks.loginWithPassword).not.toHaveBeenCalled();
    expect(mocks.recordAgreementConsent).not.toHaveBeenCalled();
    expect(page.data.error).toContain('请先阅读并同意');
  });

  it('未勾选时微信登录被拦截', async () => {
    const page = pageInstance();
    page.onLoad({});

    await page.wechatLogin();

    expect(mocks.loginWithWechat).not.toHaveBeenCalled();
    expect(mocks.recordAgreementConsent).not.toHaveBeenCalled();
  });

  it('勾选后记录同意并继续登录', async () => {
    const page = pageInstance();
    page.onLoad({});
    page.data.agreed = true;
    page.data.phone = '13800138000';
    page.data.password = 'abc12345';

    await page.submit();

    expect(mocks.recordAgreementConsent).toHaveBeenCalledOnce();
    expect(mocks.loginWithPassword).toHaveBeenCalledWith('13800138000', 'abc12345');
  });

  it('已同意当前版本的用户进入页面时默认勾选', () => {
    mocks.hasAgreedToAgreements.mockReturnValue(true);
    const page = pageInstance();
    page.onLoad({});
    expect(page.data.agreed).toBe(true);
  });

  it('手机号密码登录命中已注销账号时提示重新注册入队', async () => {
    mocks.loginWithPassword.mockRejectedValue(new ApiError(40104, '账号已注销', 401));
    const page = pageInstance();
    page.onLoad({});
    page.data.agreed = true;
    page.data.phone = '13800138000';
    page.data.password = 'abc12345';

    await page.submit();

    expect(page.data.error).toBe('账号已注销，可通过手机号重新注册入队');
  });

  it('微信登录命中已注销账号时提示重新注册入队', async () => {
    mocks.loginWithWechat.mockRejectedValue(new ApiError(40104, '账号已注销', 401));
    const page = pageInstance();
    page.onLoad({});
    page.data.agreed = true;

    await page.wechatLogin();

    expect(page.data.error).toBe('账号已注销，可通过手机号重新注册入队');
  });

  it('其他登录错误仍展示服务端文案', async () => {
    mocks.loginWithPassword.mockRejectedValue(new ApiError(40102, '手机号或密码错误', 401));
    const page = pageInstance();
    page.onLoad({});
    page.data.agreed = true;
    page.data.phone = '13800138000';
    page.data.password = 'wrong-pass';

    await page.submit();

    expect(page.data.error).toBe('手机号或密码错误');
  });
});
