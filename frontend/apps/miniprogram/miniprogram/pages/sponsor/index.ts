import { listSponsors } from '../../utils/api-client';
import { enableShareMenu, staticPageShare } from '../../utils/share';
import { PAGE_PATHS } from '../../utils/routes';
import { toSponsorGroups, type SponsorGroupView } from '../../utils/sponsor';

/** MP18 公开赞助墙（02 §5.8、05 §3.20 SPA-01）：免登录、纯展示，支持转发与朋友圈分享。 */
Page({
  ...staticPageShare('赞助商 · 云河FC', PAGE_PATHS.sponsor),

  data: {
    loading: true,
    error: '',
    groups: [] as SponsorGroupView[],
  },

  onLoad() {
    enableShareMenu();
    void this.load(false);
  },

  onPullDownRefresh() {
    void this.load(true).then(() => wx.stopPullDownRefresh());
  },

  async load(silent: boolean) {
    if (!silent) {
      this.setData({ loading: true, error: '' });
    }
    try {
      const data = await listSponsors();
      this.setData({ groups: toSponsorGroups(data), loading: false, error: '' });
    } catch {
      if (silent) {
        wx.showToast({ title: '加载失败，请稍后重试', icon: 'none' });
      } else {
        this.setData({ loading: false, error: '赞助商加载失败，请稍后重试' });
      }
    }
  },

  retry() {
    void this.load(false);
  },

  onLogoError(event: WechatMiniprogram.CustomEvent) {
    const groupIndex = Number(event.currentTarget.dataset.group);
    const id = Number(event.currentTarget.dataset.id);
    const groups = this.data.groups.map((group, index) =>
      index === groupIndex
        ? {
            ...group,
            items: group.items.map((item) =>
              item.id === id ? { ...item, logoBroken: true } : item,
            ),
          }
        : group,
    );
    this.setData({ groups });
  },
});
