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
