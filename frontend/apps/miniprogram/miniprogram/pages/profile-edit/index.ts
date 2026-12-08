import type { PlayerProfileUpdate, PlayerView } from '../../types/api';
import { listTeamPlayers, saveMyPlayer, uploadAvatar } from '../../utils/api-client';
import { errorMessage } from '../../utils/api-errors';
import { avatarInitial, avatarSrc } from '../../utils/avatar';
import {
  MAX_REMARK_LENGTH,
  normalizePositions,
  optionIndexOf,
  optionalPositionOptions,
  POSITION_CODES,
  POSITION_LABELS,
  validateAvatar,
  validatePositions,
  validateProfile,
} from '../../utils/profile-edit';
import { getPlayer, getUser, setPlayer } from '../../utils/session';

interface ValueEvent {
  detail: { value: string };
}

function pickerState(primary: number, secondary: number | null, third: number | null) {
  const normalized = normalizePositions(primary, secondary, third);
  const secondaryOptions = optionalPositionOptions([primary, normalized.third]);
  const thirdOptions = optionalPositionOptions([primary, normalized.secondary]);
  return {
    secondaryPosition: normalized.secondary,
    thirdPosition: normalized.third,
    secondaryOptions,
    secondaryIndex: optionIndexOf(secondaryOptions, normalized.secondary),
    thirdOptions,
    thirdIndex: optionIndexOf(thirdOptions, normalized.third),
  };
}

Page({
  data: {
    loading: true,
    name: '',
    initial: '云',
    region: '',
    remark: '',
    maxRemarkLength: MAX_REMARK_LENGTH,
    position: 0,
    positionIndex: 0,
    positionLabels: POSITION_LABELS,
    secondaryPosition: null as number | null,
    thirdPosition: null as number | null,
    secondaryOptions: optionalPositionOptions([0]),
    secondaryIndex: 0,
    thirdOptions: optionalPositionOptions([0]),
    thirdIndex: 0,
    avatarPreview: '',
    avatarObjectKey: '',
    uploading: false,
    saving: false,
    warning: '',
    error: '',
    profileLoading: false,
    profileError: '',
  },

  onLoad() {
    const user = getUser();
    if (!user) {
      wx.showToast({ title: '请先登录', icon: 'none' });
      void wx.navigateBack();
      return;
    }
    if (user.status === 0) {
      wx.showToast({ title: '账号待审核，暂不能编辑资料', icon: 'none' });
      void wx.navigateBack();
      return;
    }
    void this.load();
  },

  async load() {
    const player = getPlayer();
    if (!player) {
      this.setData({ loading: false, error: '未找到球员资料' });
      return;
    }
    this.setData({
      loading: true,
      name: player.name,
      initial: avatarInitial(player.name),
      region: player.region ?? '',
      remark: player.remark ?? '',
      position: player.position,
      positionIndex: Math.max(0, POSITION_CODES.indexOf(player.position)),
      ...pickerState(
        player.position,
        player.secondaryPosition ?? null,
        player.thirdPosition ?? null,
      ),
      avatarPreview: avatarSrc(player.avatarUrl) ?? '',
      warning: '',
      error: '',
      profileError: '',
    });

    try {
      await this.fetchFullProfile(player);
    } catch (error) {
      this.setData({
        warning: '资料加载失败，请重新填写地区与位置',
        profileError: errorMessage(error, '资料加载失败，请重试'),
      });
    } finally {
      this.setData({ loading: false });
    }
  },

  async fetchFullProfile(player: PlayerView): Promise<void> {
    const players = await listTeamPlayers({ all: true });
    const self = players.find((item) => item.id === player.id);
    if (!self) {
      this.setData({ warning: '未能加载完整资料，请重新填写地区与位置' });
      return;
    }
    this.setData({
      region: self.region ?? '',
      remark: self.remark ?? '',
      ...pickerState(player.position, self.secondaryPosition ?? null, self.thirdPosition ?? null),
      warning: '',
    });
  },

  async retryProfile() {
    const player = getPlayer();
    if (!player || this.data.profileLoading) {
      return;
    }
    this.setData({ profileLoading: true, warning: '', profileError: '' });
    try {
      await this.fetchFullProfile(player);
    } catch (error) {
      this.setData({
        warning: '资料加载失败，请重新填写地区与位置',
        profileError: errorMessage(error, '资料加载失败，请重试'),
      });
    } finally {
      this.setData({ profileLoading: false });
    }
  },

  onNameInput(event: ValueEvent) {
    const name = event.detail.value;
    this.setData({ name, initial: avatarInitial(name) });
  },

  onRegionInput(event: ValueEvent) {
    this.setData({ region: event.detail.value });
  },

  onRemarkInput(event: ValueEvent) {
    this.setData({ remark: event.detail.value });
  },

  onPositionChange(event: ValueEvent) {
    const position = POSITION_CODES[Number(event.detail.value)] ?? 0;
    this.setData({
      position,
      positionIndex: Number(event.detail.value),
      ...pickerState(position, this.data.secondaryPosition, this.data.thirdPosition),
    });
  },

  onSecondaryChange(event: ValueEvent) {
    const option = this.data.secondaryOptions[Number(event.detail.value)];
    const secondary = option ? option.code : null;
    this.setData(pickerState(this.data.position, secondary, this.data.thirdPosition));
  },

  onThirdChange(event: ValueEvent) {
    const option = this.data.thirdOptions[Number(event.detail.value)];
    const third = option ? option.code : null;
    this.setData(pickerState(this.data.position, this.data.secondaryPosition, third));
  },

  chooseAvatar() {
    if (this.data.uploading) {
      return;
    }
    wx.chooseMedia({
      count: 1,
      mediaType: ['image'],
      sizeType: ['compressed'],
      sourceType: ['album', 'camera'],
      success: (res) => {
        const file = res.tempFiles[0];
        if (!file) {
          return;
        }
        const invalid = validateAvatar(file.size, file.tempFilePath);
        if (invalid) {
          this.setData({ error: invalid });
          return;
        }
        void this.upload(file.tempFilePath);
      },
      fail: (error) => {
        if (error.errMsg && error.errMsg.includes('cancel')) {
          return;
        }
        this.setData({ error: '选择图片失败，请重试' });
      },
    });
  },

  async upload(filePath: string) {
    this.setData({ uploading: true, error: '' });
    try {
      const uploaded = await uploadAvatar(filePath);
      // mock OSS 返回 mock://，无法渲染；回落到本地临时文件预览。
      this.setData({
        avatarPreview: avatarSrc(uploaded.signedUrl) ?? filePath,
        avatarObjectKey: uploaded.objectKey,
      });
    } catch (error) {
      this.setData({ error: errorMessage(error, '头像上传失败，请重试') });
    } finally {
      this.setData({ uploading: false });
    }
  },

  async save() {
    if (this.data.saving || this.data.uploading) {
      return;
    }
    const name = this.data.name.trim();
    const region = this.data.region.trim();
    const remark = this.data.remark.trim();
    const invalid = validateProfile(name, region, remark);
    if (invalid) {
      this.setData({ error: invalid });
      return;
    }

    const positionsInvalid = validatePositions(
      this.data.position,
      this.data.secondaryPosition,
      this.data.thirdPosition,
    );
    if (positionsInvalid) {
      this.setData({ error: positionsInvalid });
      return;
    }

    this.setData({ saving: true, error: '' });
    try {
      const payload: PlayerProfileUpdate = {
        name,
        region,
        remark,
        position: this.data.position,
        secondaryPosition: this.data.secondaryPosition,
        thirdPosition: this.data.thirdPosition,
      };
      if (this.data.avatarObjectKey) {
        payload.avatarUrl = this.data.avatarObjectKey;
      }
      const saved = await saveMyPlayer(payload);
      setPlayer(saved);
      wx.showToast({ title: '资料已保存', icon: 'none' });
      void wx.navigateBack();
    } catch (error) {
      this.setData({ error: errorMessage(error, '保存失败，请稍后重试') });
    } finally {
      this.setData({ saving: false });
    }
  },
});
