(function () {
  const Y = window.YHFC;
  const { save, addAudit, currentUser, playerById, confirmed, clone, positionLabel,
    GROUP_POSITIONS, OUTFIELD_POSITIONS, rosterFingerprint, INTERNAL_TYPES } = Y;
  if (typeof confirmed !== 'function') throw new Error('grouping.js 需要在 match.js 之后加载');

  function groupingEligiblePlayers(match) {
    const seen = new Set();
    return confirmed(match)
      .filter((registration) => match.includeGuests || registration.type !== 'GUEST')
      .map((registration) => playerById(registration.playerId))
      .filter((player) => {
        if (!player || player.status !== 'ACTIVE' || seen.has(player.id)) return false;
        if (!match.includeGuests && player.type === 'GUEST') return false;
        seen.add(player.id);
        return true;
      });
  }

  function groupingProfiles(players) {
    // 分组直接使用球员星级，缺失时按默认 3.00。
    return players.map((player) => {
      const raw = Number(player.skill);
      const final = Number.isFinite(raw) ? Math.max(1, Math.min(5, raw)) : 3;
      return { player, final };
    });
  }

  const GROUPING_STRATEGY_META = {
    0: '按球员星级均衡',
    1: '按位置均衡',
    2: '按固定小组'
  };

  function groupingStrategyLabel(code) {
    return GROUPING_STRATEGY_META[Number(code)] || GROUPING_STRATEGY_META[0];
  }

  function normalizeGroupingStrategy(code) {
    const value = Number(code);
    return value === 1 || value === 2 ? value : 0;
  }

  // POSITION_BALANCED 的有效位置：第一位置为主；某位置覆盖不足 2 人时，
  // 从「第二/第三位置包含该位置、当前所在位置人数 ≥3」的球员中补位。
  // 每人最多改派一次，第二位置优先于第三位置，同级按 id 升序。
  function groupingEffectivePositions(players, strategy) {
    const positions = {};
    players.forEach((player) => { positions[player.id] = player.position; });
    if (Number(strategy) !== 1) return positions;
    const counts = {};
    Object.keys(Y.POSITION_META).forEach((code) => { counts[code] = 0; });
    players.forEach((player) => { counts[positions[player.id]] += 1; });
    const reassigned = new Set();
    Y.GROUP_POSITIONS.forEach((position) => {
      while (counts[position] < 2) {
        const candidates = players
          .filter((player) => !reassigned.has(player.id)
            && positions[player.id] !== position
            && counts[positions[player.id]] >= 3)
          .map((player) => {
            const rank = player.secondary === position ? 0 : (player.third === position ? 1 : -1);
            return { player, rank };
          })
          .filter((item) => item.rank >= 0)
          .sort((a, b) => (a.rank - b.rank) || (a.player.id - b.player.id));
        const pick = candidates[0];
        if (!pick) break;
        const from = positions[pick.player.id];
        counts[from] -= 1;
        counts[position] += 1;
        positions[pick.player.id] = position;
        reassigned.add(pick.player.id);
      }
    });
    return positions;
  }

  function positionCountsOf(ids, positions) {
    const counts = {};
    Object.keys(Y.POSITION_META).forEach((code) => { counts[code] = 0; });
    (ids || []).forEach((id) => {
      const player = playerById(id);
      if (!player) return;
      const position = positions ? positions[id] : player.position;
      if (counts[position] != null) counts[position] += 1;
    });
    return counts;
  }

  function groupingObjective(A, B, profiles, gkPool, positions, strategy) {
    const sizeDiff = Math.abs(A.length - B.length);
    const totals = { A: 0, B: 0 };
    A.forEach((id) => { totals.A += profiles[id] ? profiles[id].final : 0; });
    B.forEach((id) => { totals.B += profiles[id] ? profiles[id].final : 0; });
    const scoreDiff = Math.abs(totals.A - totals.B);
    const posA = positionCountsOf(A, positions);
    const posB = positionCountsOf(B, positions);
    const positionCodes = Number(strategy) === 1 ? Y.GROUP_POSITIONS : OUTFIELD_POSITIONS;
    const positionImbalance = positionCodes
      .reduce((sum, key) => sum + Math.abs(posA[key] - posB[key]), 0);
    const gkMissing = gkPool >= 2 && (posA.GOALKEEPER === 0 || posB.GOALKEEPER === 0);
    const tuple = Number(strategy) === 1
      ? [gkMissing ? 1 : 0, sizeDiff > 1 ? 1 : 0, positionImbalance, scoreDiff]
      : [gkMissing ? 1 : 0, sizeDiff > 1 ? 1 : 0, scoreDiff, positionImbalance];
    return { tuple, totals, scoreDiff, positionImbalance };
  }

  function buildGrouping(match, strategyCode) {
    if (!Y.hasPermission('grouping:generate:any')) return { ok: false, message: '没有生成分组的权限' };
    if (!INTERNAL_TYPES.includes(match.type)) {
      return { ok: false, message: '仅队内赛/训练赛支持分组' };
    }
    if (match.status !== 'LOCKED') {
      return { ok: false, message: '只有锁定状态才能生成分组' };
    }
    const strategy = Number(strategyCode) === 1 ? 1 : 0;
    const eligible = groupingEligiblePlayers(match);
    if (eligible.length < 2) return { ok: false, message: '可分组球员不足' };
    const profileList = groupingProfiles(eligible);
    const profiles = {};
    profileList.forEach((profile) => { profiles[profile.player.id] = profile; });
    const positions = groupingEffectivePositions(eligible, strategy);
    const gkPool = eligible.filter((player) => positions[player.id] === 'GOALKEEPER').length;
    const A = [];
    const B = [];
    const randomRank = {};
    eligible.forEach((player) => {
      randomRank[player.id] = (Number(profiles[player.id].final) || 0) + (Math.random() - 0.5) * 1.2;
    });
    GROUP_POSITIONS.forEach((position) => {
      const group = eligible
        .filter((player) => positions[player.id] === position)
        .sort((a, b) => (randomRank[b.id] - randomRank[a.id]) || (a.jersey - b.jersey) || (a.id - b.id));
      let team = Math.random() < 0.5 ? 'A' : 'B';
      group.forEach((player) => {
        (team === 'A' ? A : B).push(player.id);
        team = team === 'A' ? 'B' : 'A';
      });
    });
    while (Math.abs(A.length - B.length) > 1) {
      const from = A.length > B.length ? A : B;
      const to = A.length > B.length ? B : A;
      from.sort((a, b) => profiles[a].final - profiles[b].final);
      to.push(from.shift());
    }
    if (gkPool >= 2) {
      const aGk = A.filter((id) => positions[id] === 'GOALKEEPER').length;
      const bGk = B.filter((id) => positions[id] === 'GOALKEEPER').length;
      if (!aGk || !bGk) {
        const giver = aGk >= bGk ? A : B;
        const taker = aGk >= bGk ? B : A;
        const gk = giver.find((id) => positions[id] === 'GOALKEEPER');
        const other = taker.find((id) => positions[id] !== 'GOALKEEPER');
        if (gk && other) {
          giver[giver.indexOf(gk)] = other;
          taker[taker.indexOf(other)] = gk;
        }
      }
    }
    const cap = Math.max(20, eligible.length * eligible.length);
    let current = groupingObjective(A, B, profiles, gkPool, positions, strategy);
    for (let round = 0; round < cap; round += 1) {
      let best = null;
      for (let i = 0; i < A.length; i += 1) {
        for (let j = 0; j < B.length; j += 1) {
          const nextA = A.slice();
          const nextB = B.slice();
          [nextA[i], nextB[j]] = [nextB[j], nextA[i]];
          const objective = groupingObjective(nextA, nextB, profiles, gkPool, positions, strategy);
          const better = objective.tuple.some((value, index) => {
            for (let k = 0; k < index; k += 1) {
              if (objective.tuple[k] !== current.tuple[k]) return false;
            }
            return value < current.tuple[index];
          });
          if (better && (!best || objective.tuple.some((value, index) => {
            for (let k = 0; k < index; k += 1) {
              if (objective.tuple[k] !== best.objective.tuple[k]) return false;
            }
            return value < best.objective.tuple[index];
          }))) {
            best = { i, j, objective };
          }
        }
      }
      if (!best) break;
      [A[best.i], B[best.j]] = [B[best.j], A[best.i]];
      current = best.objective;
    }
    const warnings = [];
    const posA = positionCountsOf(A);
    const posB = positionCountsOf(B);
    const primaryGkPool = eligible.filter((player) => player.position === 'GOALKEEPER').length;
    if (primaryGkPool === 0) warnings.push('名单中没有门将');
    if (primaryGkPool === 1) warnings.push('名单中仅 1 名门将，无法保证每队至少 1 名门将');
    if (primaryGkPool >= 2 && (posA.GOALKEEPER === 0 || posB.GOALKEEPER === 0)) warnings.push('有球队缺少门将');
    OUTFIELD_POSITIONS.forEach((position) => {
      const count = eligible.filter((player) => player.position === position).length;
      if (count < 2) warnings.push(`${positionLabel(position)}位置仅 ${count} 人，位置均衡可能受限`);
    });
    const scores = {};
    Object.keys(profiles).forEach((id) => {
      const profile = profiles[id];
      scores[id] = { final: profile.final };
    });
    return {
      ok: true,
      grouping: {
        A,
        B,
        captains: { A: null, B: null },
        scores,
        rosterFingerprint: rosterFingerprint(eligible.map((player) => player.id)),
        generatedAt: new Date().toISOString(),
        savedAt: null,
        strategy,
        warnings,
        snapshot: null
      }
    };
  }

  // 按固定小组（策略 2，P-191/P-193）：管理员为 A/B 各选 1–4 个固定组；
  // 固定组成员缺席时从机动池按排名自动补位；结果仍是球员级 A/B + 侧别固定组映射。
  function buildFixedGrouping(match, aGroupNos, bGroupNos) {
    if (!Y.hasPermission('grouping:generate:any')) return { ok: false, message: '没有生成分组的权限' };
    if (!INTERNAL_TYPES.includes(match.type)) {
      return { ok: false, message: '仅队内赛/训练赛支持分组' };
    }
    if (match.status !== 'LOCKED') {
      return { ok: false, message: '只有锁定状态才能生成分组' };
    }
    const cycle = (Y.state.fixedGroupCycles || []).find((item) => Number(item.status) === 1);
    if (!cycle) return { ok: false, message: '当前季度固定小组未公示' };
    const aNos = (aGroupNos || []).map(Number);
    const bNos = (bGroupNos || []).map(Number);
    if (aNos.length < 1 || aNos.length > 4 || bNos.length < 1 || bNos.length > 4) return { ok: false, message: '每队需选择 1–4 个固定组' };
    const selected = aNos.concat(bNos);
    if (new Set(selected).size !== selected.length) return { ok: false, message: '固定组不能重复选择' };
    const groups = cycle.groups || [];
    const groupOf = (no) => groups.find((group) => Number(group.groupNo) === Number(no));
    if (selected.some((no) => !groupOf(no))) return { ok: false, message: '固定组不属于当前季度' };

    const eligible = groupingEligiblePlayers(match);
    const eligibleIds = new Set(eligible.map((player) => player.id));
    const profiles = {};
    groupingProfiles(eligible).forEach((profile) => { profiles[profile.player.id] = profile; });
    const used = new Set();
    const fills = [];
    function sidePlayers(nos) {
      const ids = [];
      nos.forEach((no) => {
        (groupOf(no).members || []).forEach((member) => {
          const id = Number(member.playerId);
          if (eligibleIds.has(id) && !used.has(id)) {
            ids.push(id);
            used.add(id);
          }
        });
      });
      return ids;
    }
    const A = sidePlayers(aNos);
    const B = sidePlayers(bNos);
    const pool = (cycle.pool || [])
      .filter((member) => eligibleIds.has(Number(member.playerId)) && !used.has(Number(member.playerId)));
    const target = Math.min(8, Math.max(A.length, B.length) + 1);

    function positionRank(candidate, side) {
      const player = playerById(Number(candidate.playerId));
      if (!player) return 2;
      const present = new Set(side.map((id) => playerById(id)?.position));
      const needs = OUTFIELD_POSITIONS.filter((position) => !present.has(position));
      if (needs.includes(player.position)) return 0;
      if (player.secondary && needs.includes(player.secondary)) return 1;
      if (player.third && needs.includes(player.third)) return 1;
      return 2;
    }

    // 补位优先级：缺位位置（第一位置优先，其次第二/第三位置）→ 较少被补入 → 周期排名。
    function fill(side, sideName) {
      while (side.length < target && pool.length) {
        const ranked = pool.slice().sort((a, b) => {
          const byPosition = positionRank(a, side) - positionRank(b, side);
          if (byPosition !== 0) return byPosition;
          const byFillCount = Number(a.fillCount || 0) - Number(b.fillCount || 0);
          if (byFillCount !== 0) return byFillCount;
          return Number(a.rankNo) - Number(b.rankNo);
        });
        const candidate = ranked[0];
        const positionMatch = positionRank(candidate, side) < 2;
        pool.splice(pool.indexOf(candidate), 1);
        side.push(Number(candidate.playerId));
        used.add(Number(candidate.playerId));
        candidate.fillCount = Number(candidate.fillCount || 0) + 1;
        fills.push({
          playerId: Number(candidate.playerId),
          name: candidate.name,
          position: candidate.position,
          positionLabel: positionLabel(candidate.position),
          groupNo: sideName,
          reason: positionMatch ? 'POSITION_MATCH' : 'LEAST_FILLED'
        });
      }
    }
    fill(A, 'A');
    fill(B, 'B');
    if (A.length < 2 || B.length < 2) return { ok: false, message: '两队人数不足' };

    const warnings = [];
    if (fills.length) warnings.push(`已从机动池自动补位 ${fills.length} 人`);
    const posA = positionCountsOf(A);
    const posB = positionCountsOf(B);
    const gkPool = eligible.filter((player) => player.position === 'GOALKEEPER').length;
    if (gkPool >= 2 && (posA.GOALKEEPER === 0 || posB.GOALKEEPER === 0)) warnings.push('有球队缺少门将');
    OUTFIELD_POSITIONS.forEach((position) => {
      const count = eligible.filter((player) => player.position === position).length;
      if (count < 2) warnings.push(`${positionLabel(position)}位置仅 ${count} 人，位置均衡可能受限`);
    });

    const scores = {};
    eligible.forEach((player) => {
      scores[player.id] = { final: profiles[player.id] ? profiles[player.id].final : Number(player.skill) || 3 };
    });
    return {
      ok: true,
      grouping: {
        A,
        B,
        captains: { A: null, B: null },
        scores,
        rosterFingerprint: rosterFingerprint(eligible.map((player) => player.id)),
        generatedAt: new Date().toISOString(),
        savedAt: null,
        strategy: 2,
        warnings,
        snapshot: null,
        fixedGroups: {
          A: aNos.map((no) => ({ id: no, groupNo: no, name: groupOf(no).name })),
          B: bNos.map((no) => ({ id: no, groupNo: no, name: groupOf(no).name }))
        },
        fills
      }
    };
  }

  function groupingSummary(match, grouping) {
    const A = (grouping && grouping.A) || [];
    const B = (grouping && grouping.B) || [];
    const scores = (grouping && grouping.scores) || {};
    const valueOf = (id) => scores[id] ? Number(scores[id].final) : (playerById(id)?.skill || 0);
    const totalA = A.reduce((sum, id) => sum + valueOf(id), 0);
    const totalB = B.reduce((sum, id) => sum + valueOf(id), 0);
    const posA = positionCountsOf(A);
    const posB = positionCountsOf(B);
    const eligible = groupingEligiblePlayers(match);
    const gkPool = eligible.filter((player) => player.position === 'GOALKEEPER').length;
    const warnings = [];
    if (Math.abs(A.length - B.length) > 1) warnings.push('两队人数差超过 1');
    if (gkPool >= 2 && (posA.GOALKEEPER === 0 || posB.GOALKEEPER === 0)) warnings.push('有球队缺少门将');
    Y.GROUP_POSITIONS.forEach((code) => {
      const diff = Math.abs((posA[code] || 0) - (posB[code] || 0));
      if (diff > 1) warnings.push(`${Y.positionLabel(code)}人数差 ${diff}`);
    });
    return {
      totalA,
      totalB,
      diff: Math.abs(totalA - totalB),
      posA,
      posB,
      strategy: grouping ? normalizeGroupingStrategy(grouping.strategy) : 0,
      warnings,
      rosterDiff: grouping ? groupingRosterDiff(match, grouping) : { changed: false, addedIds: [], removedIds: [] },
      snapshot: grouping && grouping.snapshot
    };
  }

  function groupingRosterDiff(match, grouping) {
    const current = groupingEligiblePlayers(match).map((player) => player.id);
    const saved = String((grouping && grouping.rosterFingerprint) || '')
      .split(',').filter(Boolean).map(Number);
    const currentSet = new Set(current);
    const savedSet = new Set(saved);
    return {
      changed: rosterFingerprint(current) !== rosterFingerprint(saved),
      addedIds: current.filter((id) => !savedSet.has(id)),
      removedIds: saved.filter((id) => !currentSet.has(id))
    };
  }

  function saveGroupingSnapshot(match, actorName) {
    if (!Y.hasPermission('grouping:generate:any')) return { ok: false, message: '没有保存分组的权限' };
    const grouping = match.grouping;
    if (!grouping) return { ok: false, message: '尚未生成分组' };
    if (match.status !== 'LOCKED') return { ok: false, message: '只有锁定状态才能保存分组' };
    const summary = groupingSummary(match, grouping);
    const captains = grouping.captains || { A: null, B: null };
    const players = clone(grouping.scores || {});
    Object.keys(players).forEach((id) => {
      players[id].captain = Number(captains.A) === Number(id) || Number(captains.B) === Number(id);
    });
    grouping.savedAt = new Date().toISOString();
    grouping.snapshot = {
      version: 1,
      savedAt: grouping.savedAt,
      generatedAt: grouping.generatedAt || null,
      rosterFingerprint: grouping.rosterFingerprint,
      strategy: normalizeGroupingStrategy(grouping.strategy),
      players,
      teamTotals: { A: summary.totalA, B: summary.totalB },
      teamDiff: summary.diff,
      positionDistribution: { A: summary.posA, B: summary.posB }
    };
    save();
    addAudit(actorName || currentUser().name, '保存分组', match.title, { after: grouping.snapshot });
    return { ok: true };
  }

  function combinedWarnings(grouping, summary) {
    return Array.from(new Set([
      ...((grouping && grouping.warnings) || []),
      ...((summary && summary.warnings) || [])
    ]));
  }

  Object.assign(Y, { groupingEligiblePlayers, groupingProfiles, groupingStrategyLabel, normalizeGroupingStrategy, groupingEffectivePositions, positionCountsOf, groupingObjective, buildGrouping, buildFixedGrouping, groupingSummary, groupingRosterDiff, saveGroupingSnapshot, combinedWarnings });
})();
