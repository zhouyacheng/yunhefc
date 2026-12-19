import type { WriteConflict } from '@yunhefc/api-client';
import { describeError, writeConflict } from '@yunhefc/api-client';
import type { PlayerAdmin, Registration } from '@yunhefc/shared';
import { reactive } from 'vue';

import { collectAllPages } from '../paging/collect-pages';
import { pickSignupCandidates } from '../players/candidates';
import { addRegistration, listActiveFormalPlayers } from './api';

type CreatedRegistration = Pick<Registration, 'id' | 'status'>;

interface AddRegistrationOptions {
  canOpen: () => boolean;
  matchId: () => number | null;
  /** 当前已确认/候补报名的球员 id，候选需排除。 */
  registeredPlayerIds: () => ReadonlySet<number>;
  onAdded: (registration: CreatedRegistration) => Promise<void> | void;
  onConflictRefresh: (conflict: WriteConflict) => Promise<void> | void;
}

/** 管理端补录球员报名（REG-08）共用弹窗与写编排：B02 名单抽屉与 B03 报名/考勤。 */
export function useAddRegistrationDialog(options: AddRegistrationOptions) {
  const dialog = reactive({
    visible: false,
    playerId: null as number | null,
    players: [] as PlayerAdmin[],
    loading: false,
    submitting: false,
    error: '',
  });

  async function loadCandidates(): Promise<void> {
    const players = await collectAllPages((page, pageSize) =>
      listActiveFormalPlayers(page, pageSize),
    );
    dialog.players = pickSignupCandidates(players, options.registeredPlayerIds());
    if (
      dialog.playerId !== null &&
      !dialog.players.some((player) => player.id === dialog.playerId)
    ) {
      dialog.playerId = null;
    }
  }

  async function open(): Promise<void> {
    if (!options.canOpen()) {
      return;
    }
    dialog.visible = true;
    dialog.playerId = null;
    dialog.players = [];
    dialog.error = '';
    dialog.loading = true;
    try {
      await loadCandidates();
    } catch (caught) {
      dialog.error = describeError(caught, '球员列表加载失败');
    } finally {
      dialog.loading = false;
    }
  }

  async function submit(): Promise<void> {
    const matchId = options.matchId();
    if (matchId === null || dialog.playerId === null || dialog.submitting) {
      return;
    }
    dialog.submitting = true;
    dialog.error = '';
    try {
      const result = await addRegistration(matchId, dialog.playerId);
      dialog.visible = false;
      await options.onAdded(result.registration);
    } catch (caught) {
      const conflict = writeConflict(caught, 'match');
      if (conflict) {
        await options.onConflictRefresh(conflict);
        try {
          await loadCandidates();
        } catch {
          // 候选刷新失败不覆盖冲突提示。
        }
      }
      dialog.error = describeError(caught, '补录失败，请稍后重试');
    } finally {
      dialog.submitting = false;
    }
  }

  return { dialog, open, submit };
}
