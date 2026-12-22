<script setup lang="ts">
import {
  cooperationPlayerLabel,
  type CooperationColumnChunk,
  type CooperationMatrixBlockRow,
  type CooperationPlayer,
} from '@yunhefc/shared';

/**
 * 相互配合矩阵：复刻截图分块布局（每块最多 11×11），
 * 行「从」= 助攻者，列「到」= 进球者，单元格按配合次数着顺序单色（热力），行列各带「总计」。
 */
defineProps<{
  rowChunks: CooperationMatrixBlockRow[];
  columnChunks: CooperationColumnChunk[];
  totalAssists: number;
}>();

/** 与小程序 utils/cooperation.ts 的 cooperationCellTitle 保持同口径。 */
function cellTitle(
  rowLabel: string,
  column: CooperationPlayer | undefined,
  self: boolean,
  text: string,
): string | undefined {
  if (self || !text || !column) {
    return undefined;
  }
  return `${rowLabel} 助攻 ${cooperationPlayerLabel(column)} ${text} 次`;
}
</script>

<template>
  <div class="cooperation-matrix" data-testid="cooperation-matrix-grid">
    <div
      v-for="(chunk, chunkIndex) in rowChunks"
      :key="chunkIndex"
      class="cooperation-block-row"
      data-testid="cooperation-block-row"
    >
      <div class="cooperation-axis-label" aria-hidden="true">从</div>

      <table
        v-for="(block, blockIndex) in chunk.blocks"
        :key="blockIndex"
        class="cooperation-block"
        :aria-label="`相互配合矩阵第 ${chunkIndex + 1} 行块第 ${blockIndex + 1} 列块`"
        data-testid="cooperation-block"
      >
        <thead>
          <tr v-if="chunkIndex === 0">
            <th v-if="blockIndex === 0" class="cooperation-corner" scope="col"></th>
            <th
              class="cooperation-band cooperation-band--to"
              :colspan="block.columns.length"
              scope="colgroup"
            >
              到<span class="cooperation-band__hint">进球者</span>
            </th>
          </tr>
          <tr>
            <th v-if="blockIndex === 0" class="cooperation-corner" scope="col"></th>
            <th
              v-for="column in block.columns"
              :key="column.playerId"
              class="cooperation-jersey"
              scope="col"
            >
              {{ column.jersey ?? '—' }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in block.rows" :key="row.player.playerId">
            <th v-if="blockIndex === 0" class="cooperation-row-label" scope="row">
              <span v-if="row.player.jersey !== null" class="cooperation-row-label__number">
                {{ row.player.jersey }}
              </span>
              <span class="cooperation-row-label__name">{{ row.player.name }}</span>
            </th>
            <td
              v-for="(cell, cellIndex) in row.cells"
              :key="cellIndex"
              class="cooperation-cell"
              :class="{
                'cooperation-cell--self': cell.self,
                [`cooperation-cell--heat-${cell.heat}`]: !cell.self && cell.heat > 0,
              }"
              :title="cellTitle(row.label, block.columns[cellIndex], cell.self, cell.text)"
            >
              <span v-if="cell.text" class="cooperation-cell__value">{{ cell.text }}</span>
            </td>
          </tr>
        </tbody>
      </table>

      <table class="cooperation-block cooperation-total-column" aria-label="行总计">
        <thead>
          <tr v-if="chunkIndex === 0">
            <th class="cooperation-band cooperation-band--total" scope="col">总计</th>
          </tr>
          <tr>
            <th class="cooperation-jersey cooperation-jersey--empty" scope="col"></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="rowPlayer in chunk.rowPlayers" :key="rowPlayer.playerId">
            <td class="cooperation-cell cooperation-total-cell" data-testid="cooperation-row-total">
              {{ rowPlayer.assists }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <div class="cooperation-block-row cooperation-total-row" data-testid="cooperation-total-row">
      <div class="cooperation-axis-label" aria-hidden="true">总计</div>
      <table
        v-for="(chunk, chunkIndex) in columnChunks"
        :key="chunkIndex"
        class="cooperation-block"
        aria-label="列总计"
        data-testid="cooperation-column-total"
      >
        <tbody>
          <tr>
            <td v-if="chunkIndex === 0" class="cooperation-corner"></td>
            <td
              v-for="(column, columnIndex) in chunk.columns"
              :key="columnIndex"
              class="cooperation-cell cooperation-total-cell"
            >
              {{ chunk.totals[columnIndex] }}
            </td>
          </tr>
        </tbody>
      </table>
      <table class="cooperation-block cooperation-total-column" aria-label="总助攻">
        <tbody>
          <tr>
            <td
              class="cooperation-cell cooperation-grand-total"
              data-testid="cooperation-grand-total"
            >
              {{ totalAssists }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>
