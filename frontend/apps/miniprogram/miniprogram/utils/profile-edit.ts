import { POSITION_TEXT } from './presentation';

export const MAX_AVATAR_BYTES = 5 * 1024 * 1024;
export const MAX_REMARK_LENGTH = 200;

export const POSITION_CODES = Object.keys(POSITION_TEXT).map(Number);
export const POSITION_LABELS = POSITION_CODES.map((code) => POSITION_TEXT[code]);

const AVATAR_EXTENSIONS = new Set(['jpg', 'jpeg', 'png', 'webp']);

export interface PositionOption {
  code: number | null;
  label: string;
}

/** 可选位置：首项「无」，其余排除已占用 code。 */
export function optionalPositionOptions(excluded: Array<number | null>): PositionOption[] {
  return [
    { code: null, label: '无' },
    ...POSITION_CODES.filter((code) => !excluded.includes(code)).map((code) => ({
      code,
      label: POSITION_TEXT[code],
    })),
  ];
}

export function optionIndexOf(options: PositionOption[], code: number | null): number {
  const index = options.findIndex((option) => option.code === code);
  return index < 0 ? 0 : index;
}

/** 保证第一/第二/第三位置互异且第三位置依赖第二位置。 */
export function normalizePositions(
  primary: number,
  secondary: number | null,
  third: number | null,
): { secondary: number | null; third: number | null } {
  const nextSecondary = secondary === primary ? null : secondary;
  let nextThird = third;
  if (
    nextThird !== null &&
    (nextSecondary === null || nextThird === primary || nextThird === nextSecondary)
  ) {
    nextThird = null;
  }
  return { secondary: nextSecondary, third: nextThird };
}

export function validatePositions(
  primary: number,
  secondary: number | null,
  third: number | null,
): string {
  if (secondary !== null && (!POSITION_CODES.includes(secondary) || secondary === primary)) {
    return '第二位置不能与第一位置相同';
  }
  if (third === null) {
    return '';
  }
  if (secondary === null) {
    return '设置第三位置前请先设置第二位置';
  }
  if (!POSITION_CODES.includes(third) || third === primary) {
    return '第三位置不能与第一位置相同';
  }
  if (third === secondary) {
    return '第三位置不能与第二位置相同';
  }
  return '';
}

/** 头像格式与大小校验；无法识别扩展名时交给服务端最终校验。 */
export function validateAvatar(size: number, filePath: string): string {
  if (size > MAX_AVATAR_BYTES) {
    return '图片不能超过 5MB';
  }
  const matched = /\.([a-z0-9]+)(?:\?|$)/i.exec(filePath);
  if (matched && !AVATAR_EXTENSIONS.has(matched[1].toLowerCase())) {
    return '头像仅支持 JPG/PNG/WebP';
  }
  return '';
}

export function validateProfile(name: string, region: string, remark = ''): string {
  const trimmed = name.trim();
  if (!trimmed) {
    return '请输入姓名';
  }
  if (trimmed.length > 32) {
    return '姓名最多 32 个字符';
  }
  if (region.trim().length > 64) {
    return '地区最多 64 个字符';
  }
  if (remark.trim().length > MAX_REMARK_LENGTH) {
    return `备注最多 ${MAX_REMARK_LENGTH} 个字符`;
  }
  return '';
}
