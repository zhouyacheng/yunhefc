import { describe, expect, it } from 'vitest';

import {
  CONTENT_ALBUM_FULL_ERROR,
  CONTENT_ALBUM_MAX_PHOTOS,
  CONTENT_ALBUM_TITLE_MAX_LENGTH,
  CONTENT_ALBUM_TITLE_REQUIRED,
  CONTENT_PHOTO_JPEG_QUALITY,
  CONTENT_PHOTO_MAX_BYTES,
  CONTENT_PHOTO_MAX_EDGE,
  CONTENT_PHOTO_SIZE_ERROR,
  CONTENT_PHOTO_TYPE_ERROR,
  CONTENT_POST_MAX_LENGTH,
  contentAlbumTitleError,
  contentOwnerText,
  contentPhotoSizeError,
  contentPhotoTypeError,
  contentPostTextError,
  matchAlbumTitle,
} from './content';

describe('content photo rules', () => {
  it('accepts JPEG and PNG only', () => {
    for (const type of ['image/jpeg', 'image/png']) {
      expect(contentPhotoTypeError(type)).toBeNull();
    }
    expect(contentPhotoTypeError('image/webp')).toBe(CONTENT_PHOTO_TYPE_ERROR);
    expect(contentPhotoTypeError('image/gif')).toBe(CONTENT_PHOTO_TYPE_ERROR);
    expect(CONTENT_PHOTO_TYPE_ERROR).toBe('仅支持 JPG/PNG');
  });

  it('rejects compressed files above 5MiB', () => {
    expect(contentPhotoSizeError(CONTENT_PHOTO_MAX_BYTES)).toBeNull();
    expect(contentPhotoSizeError(CONTENT_PHOTO_MAX_BYTES + 1)).toBe(CONTENT_PHOTO_SIZE_ERROR);
    expect(CONTENT_PHOTO_SIZE_ERROR).toBe('图片不能超过 5MB');
    expect(CONTENT_ALBUM_MAX_PHOTOS).toBe(200);
    expect(CONTENT_ALBUM_FULL_ERROR).toContain('200');
  });

  it('compresses to a 2048px long edge at JPEG q80', () => {
    expect(CONTENT_PHOTO_MAX_EDGE).toBe(2048);
    expect(CONTENT_PHOTO_JPEG_QUALITY).toBe(0.8);
  });
});

describe('content text rules', () => {
  it('requires 1-2000 characters after trimming', () => {
    expect(CONTENT_POST_MAX_LENGTH).toBe(2000);
    expect(contentPostTextError('  ')).toBe('请输入动态内容');
    expect(contentPostTextError(' 今天赢球了\n明天继续 ')).toBeNull();
    expect(contentPostTextError('x'.repeat(2000))).toBeNull();
    expect(contentPostTextError('x'.repeat(2001))).toContain('2000');
  });

  it('requires a 1-64 character album title after trimming', () => {
    expect(CONTENT_ALBUM_TITLE_MAX_LENGTH).toBe(64);
    expect(contentAlbumTitleError(' ')).toBe(CONTENT_ALBUM_TITLE_REQUIRED);
    expect(contentAlbumTitleError(' 周末比赛 ')).toBeNull();
    expect(contentAlbumTitleError('x'.repeat(65))).toContain('64');
  });
});

describe('matchAlbumTitle', () => {
  const match = { season: '2026', seasonMatchNo: 6, totalMatchNo: 6 };

  it('prefixes the season match text and trims the title', () => {
    expect(matchAlbumTitle(match, '报名满员联调赛')).toBe(
      '2026赛季第6场（累计6场）报名满员联调赛',
    );
    expect(matchAlbumTitle(match, '  报名满员联调赛 ')).toBe(
      '2026赛季第6场（累计6场）报名满员联调赛',
    );
  });

  it('truncates to the server UTF-16 limit without splitting surrogates', () => {
    expect(matchAlbumTitle(match, 'x'.repeat(80)).length).toBe(64);
    // 前缀 15 个 UTF-16 单元，余 49；每个 emoji 占 2 个单元，截到第 24 个为止。
    expect(matchAlbumTitle(match, '😀'.repeat(80))).toBe(
      `2026赛季第6场（累计6场）${'😀'.repeat(24)}`,
    );
  });
});

describe('content owner text', () => {
  it('falls back to the team album label when unowned', () => {
    expect(contentOwnerText({ matchId: null, activityId: null, ownerName: null })).toBe(
      '球队通用相册',
    );
  });

  it('uses the owner title and handles deleted owners', () => {
    expect(contentOwnerText({ matchId: 1, activityId: null, ownerName: '第3场 vs 对手' })).toBe(
      '第3场 vs 对手',
    );
    expect(contentOwnerText({ matchId: null, activityId: 5, ownerName: null })).toBe('归属已删除');
  });
});
