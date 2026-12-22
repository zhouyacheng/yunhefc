// 真机调试改为 'prod'，并确保域名已加入小程序后台 request 合法域名。
const ENV: 'local' | 'prod' = 'prod';

const URLS = {
  local: {
    base: 'http://localhost:8080/api/v1/c',
    admin: 'http://localhost:5274/admin/',
    site: 'http://localhost:5273',
  },
  prod: {
    base: 'https://www.yunhefc.com/api/v1/c',
    admin: 'https://www.yunhefc.com/admin/',
    site: 'https://www.yunhefc.com',
  },
} as const;

export const BASE_URL: string = URLS[ENV].base;
export const ADMIN_URL: string = URLS[ENV].admin;
// 朋友圈分享封面需 HTTPS 直链，由 Web 端 public/share/ 静态资源提供。
export const SHARE_ASSET_BASE: string = `${URLS[ENV].site}/share`;
export function shareAsset(name: string): string {
  return `${SHARE_ASSET_BASE}/${name}`;
}
