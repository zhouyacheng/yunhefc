import type { SponsorAdminSummary } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import {
  createSponsorBody,
  emptySponsorForm,
  sponsorFormErrors,
  sponsorFormOf,
  updateSponsorBody,
  validateSponsorLogo,
} from './form';

const ROW: SponsorAdminSummary = {
  id: 1,
  name: '云河体育',
  tier: 0,
  tierLabel: 'PLATINUM',
  logoUrl: 'mock://oss/sponsor/1/a.jpg',
  description: '长期支持',
  sortOrder: 0,
  createdBy: 1,
  createdByName: '管理员',
  createdAt: '2026-12-06T10:00:00+08:00',
  updatedAt: '2026-12-06T10:00:00+08:00',
};

function file(type: string, size: number): File {
  return new File([new Uint8Array(size)], 'logo', { type });
}

describe('sponsor form', () => {
  it('round-trips a row into the form', () => {
    expect(sponsorFormOf(ROW)).toEqual({ name: '云河体育', tier: 0, description: '长期支持' });
    expect(emptySponsorForm()).toEqual({ name: '', tier: 0, description: '' });
  });

  it('requires name, limits lengths and requires a logo', () => {
    expect(sponsorFormErrors(emptySponsorForm(), true)).toMatchObject({
      name: '请输入赞助商名称',
    });
    expect(
      sponsorFormErrors({ name: '名'.repeat(51), tier: 0, description: '' }, true),
    ).toMatchObject({ name: '名称不能超过 50 字' });
    expect(
      sponsorFormErrors(
        { name: '云河体育', tier: 0, description: '简'.repeat(501) },
        true,
      ),
    ).toMatchObject({ description: '简介不能超过 500 字' });
    expect(sponsorFormErrors({ name: '云河体育', tier: 0, description: '' }, false)).toMatchObject({
      logo: '请上传 Logo',
    });
    expect(sponsorFormErrors(emptySponsorForm(), true).logo).toBeUndefined();
  });

  it('validates logo type and size', () => {
    expect(validateSponsorLogo(file('image/gif', 10))).toBe('Logo 仅支持 JPEG/PNG/WebP');
    expect(validateSponsorLogo(file('image/png', 5_242_881))).toBe('Logo 不能超过 5MB');
    expect(validateSponsorLogo(file('image/webp', 5_242_880))).toBeNull();
  });

  it('builds create and update payloads', () => {
    expect(createSponsorBody({ name: ' 云河体育 ', tier: 1, description: '  支持 ' }, 'k')).toEqual({
      name: '云河体育',
      tier: 1,
      description: '支持',
      logoObjectKey: 'k',
    });
    expect(
      updateSponsorBody({ name: '云河体育', tier: 2, description: '   ' }, null),
    ).toEqual({ name: '云河体育', tier: 2, description: null });
    expect(
      updateSponsorBody({ name: '云河体育', tier: 2, description: '支持' }, 'new-key'),
    ).toEqual({ name: '云河体育', tier: 2, description: '支持', logoObjectKey: 'new-key' });
  });
});
