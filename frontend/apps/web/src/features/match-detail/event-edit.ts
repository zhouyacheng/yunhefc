import type { MatchEvent } from '@yunhefc/shared';

export interface EventEditGateInput {
  closed: boolean;
  hasEditAny: boolean;
  hasEditOwn: boolean;
  ownPlayerId: number | null;
  windowOpen: boolean;
}

/**
 * C03 时间线编辑门禁，与小程序 MP04 `utils/event-form.ts` 的 `eventEditAllowed` 同口径（修改需同步）。
 * 持 event:edit:any 可编辑任意事件、不限赛后 24h（P-203）；其余球员仅本人非换人事件且在窗口内；
 * 已取消/已延期统一不可编辑。
 */
export function eventEditAllowed(
  event: Pick<MatchEvent, 'type' | 'player'>,
  input: EventEditGateInput,
): boolean {
  if (input.closed) {
    return false;
  }
  if (input.hasEditAny) {
    return true;
  }
  return (
    input.hasEditOwn &&
    event.type !== 2 &&
    event.player?.id === input.ownPlayerId &&
    input.windowOpen
  );
}

export interface EventDeleteGateInput {
  closed: boolean;
  hasDeleteAny: boolean;
}

/**
 * C03 时间线删除门禁，与小程序 MP04 `utils/event-form.ts` 的 `eventDeleteAllowed` 同口径（修改需同步）。
 * 持 event:delete:any 可删除任意事件（P-194 起正式球员默认持有）；已取消/已延期统一不可删除。
 */
export function eventDeleteAllowed(input: EventDeleteGateInput): boolean {
  return !input.closed && input.hasDeleteAny;
}
