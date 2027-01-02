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

  /** 规则卡片 HTML（B06 规则说明弹窗与 C21 分组规则页共用）；headingTag 区分弹窗 h4 与页面 h3。 */
  function groupingRuleCardHtml(rule, headingTag) {
    const tag = headingTag || 'h4';
    const esc = Y.escapeHtml;
    return `<section class="card grouping-rule" data-strategy="${rule.code}" style="margin-top:12px">
      <div class="between"><${tag} style="margin:0">${esc(groupingStrategyLabel(rule.code))}</${tag}>${rule.isDefault ? '<span class="badge badge-open">默认</span>' : ''}</div>
      <p class="muted small" style="font-weight:600;margin:8px 0 10px">${esc(rule.summary)}</p>
      <ul class="muted small" style="margin:0 0 10px;padding-left:18px;line-height:1.7">${rule.points.map((point) => `<li>${esc(point)}</li>`).join('')}</ul>
      <ol class="small" style="margin:0;padding-left:18px;line-height:1.7">${rule.steps.map((step) => `<li><strong>${esc(step.title)}</strong><br><span class="muted">${esc(step.detail)}</span></li>`).join('')}</ol>
    </section>`;
  }

  // 分组规则说明数据单源（06 §303）：C21 分组规则页口语化文案，与 shared GROUPING_STRATEGY_RULES 同值。
  const GROUPING_RULES_NOTE = '分组只看每位球员的星级（用生成分组时的星级，不看出场率、进球、助攻）。「按球员星级均衡」和「按位置均衡」都是先按位置分人再微调，后者更看重各位置人数齐全；「按固定小组」沿用已公示的固定小组，缺人时从机动池补位。';
  const GROUPING_STRATEGY_RULES = [
    {
      code: 0,
      isDefault: true,
      summary: '主要看每个人的星级，让 A、B 两队的整体实力尽量接近。',
      points: [
        '只看每个人的第一位置（门将、后卫、中场、前锋），不按第二、第三位置补位。',
        '同一位置按星级从高到低排；星级一样或很接近的人，先后顺序随机。',
        '会依次照顾：两队都有门将（报名有 2 名或以上门将时）、两队人数最多差 1 人、两队总星级接近、各外场位置（后卫、中场、前锋）人数尽量均衡。'
      ],
      steps: [
        { title: '按位置轮流分', detail: '按门将、后卫、中场、前锋的顺序一批批分；同一位置从星级高的开始，A、B 两队来回轮流拿（A、B、B、A 这样分），哪队先拿随机。' },
        { title: '人数调平', detail: '两队人数差超过 1 人时，从人多的一队把星级最低的非门将挪到人少的一队，直到最多差 1 人；只有实在没人可挪时才动门将。' },
        { title: '补齐门将', detail: '报名有 2 名或以上门将时，会调整到每队至少 1 名；门将不到 2 名时只提示，不影响分组。' },
        { title: '最后微调', detail: '反复尝试两队之间一对一换人，直到两队实力很难再更接近为止；只换人不改人数。' }
      ]
    },
    {
      code: 1,
      isDefault: false,
      summary: '优先让两队每个位置（门将、后卫、中场、前锋）人数都齐全、对位均衡，再尽量让两队总星级接近。',
      points: [
        '先按每个人的第一位置统计；某个位置不到 2 人时，会从第二/第三位置能踢这个位置、且原位置人手还够（至少 3 人）的球员里借人补位。',
        '补位按门将、后卫、中场、前锋的顺序找，先看第二位置再看第三位置；每人最多改一次。',
        '会依次照顾：两队都有门将（报名有 2 名或以上门将时）、两队人数最多差 1 人、各位置人数均衡（含门将）、两队总星级接近。'
      ],
      steps: [
        { title: '先定每人的位置', detail: '先按第一位置统计各位置人数；哪个位置不到 2 人，就从第二、第三位置是这个位置且原位置人手足够的球员里借调，定出每人本场实际踢的位置。' },
        { title: '按位置轮流分', detail: '按定好的位置，从门将、后卫、中场、前锋依次分；同一位置从星级高的开始，A、B 两队来回轮流拿（A、B、B、A 这样分），哪队先拿随机。' },
        { title: '人数和门将调平', detail: '两队人数差超过 1 人时，把人多一队里星级最低的非门将挪过去；有 2 名或以上门将时保证每队至少 1 名。' },
        { title: '最后微调', detail: '反复尝试两队之间一对一换人，先让各位置人数更均衡，再看总星级，直到没有更好的方案；只换人不改人数。' }
      ]
    },
    {
      code: 2,
      isDefault: false,
      summary: '直接沿用已经公示的固定小组：A、B 两队各选几组，有人缺席就从机动池自动补人。',
      points: [
        '只有队内赛/训练赛，并且比赛开赛日所在季度的固定小组已经公示时才能用。',
        'A、B 两队各选 1–4 个固定组，选的组不能重复；以前哪两组经常碰面只会提示，不会阻止选择。',
        '固定组有人缺席时，优先从机动池补门将以外的空缺位置；其次选之前补入次数少的；最后看周期排名。',
        '分好后可以手动调整，保存的是调整后的结果。'
      ],
      steps: [
        { title: '选择固定组', detail: '给 A、B 两队各选 1–4 个已公示的固定小组，选的组不能重复。' },
        { title: '看看谁没来', detail: '按本场确认的报名名单，看看每个固定组里谁来了、谁缺席。' },
        { title: '从机动池补人', detail: '先从机动池补门将以外的空缺位置，再按补入次数少、周期排名靠前的顺序补人。' },
        { title: '调整并保存', detail: '补进来的球员可以手动拖动调整，保存后就是本场最终分组。' }
      ]
    }
  ];

  // 管理端 B06 规则说明技术口径（与 shared GROUPING_STRATEGY_RULES_TECHNICAL 同值）；C21 使用上方口语化文案。
  const GROUPING_RULES_NOTE_TECHNICAL = '分数口径为球员星级快照，不使用出场率、进球、助攻或权重配置。星级均衡与位置均衡共用四阶段流程，差异在「有效位置」的取法与目标优先级；按固定小组沿已公示固定组选组并从机动池补位。';
  const snakeStep = (positionBasis) => ({
    title: '逐位置蛇形',
    detail: `按${positionBasis}依次处理门将→后卫→中场→前锋；位置内按「星级 + 噪声」降序，以 A,B,B,A 蛇形分入两队，起始队随机。`
  });
  const GROUPING_STRATEGY_RULES_TECHNICAL = [
    {
      code: 0,
      isDefault: true,
      summary: '以球员星级为主要依据，让两队整体实力尽量接近。',
      points: [
        '有效位置直接取第一位置，不按第二/第三位置补位。',
        '位置内排序使用「星级 + 小幅随机噪声」，星级差明显大于噪声时星级起决定作用，近似同分的球员顺序随机。',
        '目标优先级：缺门将（候选池 ≥ 2 名门将时判定）→ 人数差 > 1 → 两队星级总分差 → 外场位置差（后卫/中场/前锋）。'
      ],
      steps: [
        snakeStep('第一位置'),
        { title: '人数修平', detail: '两队人数差 > 1 时，从人多一队移走最低分外场球员直到差 ≤ 1；门将仅在无外场球员可移时才移动。' },
        { title: '门将修复', detail: '候选池 ≥ 2 名门将时交换保证每队至少 1 名；0/1 名门将只提示不阻断。' },
        { title: '局部搜索', detail: '反复取使目标严格变优的最优跨队交换，直到无改进或达到轮数上限；只交换不移动，人数差保持不变。' }
      ]
    },
    {
      code: 1,
      isDefault: false,
      summary: '以第一位置分桶，用第二/第三位置补位，让两队各位置对位尽量齐全。',
      points: [
        '有效位置仍以第一位置为准；某位置不足 2 人时，从第二/第三位置包含该位置、且当前所在位置人数 ≥ 3 的球员中补位。',
        '补位按门将→后卫→中场→前锋顺序，第二位置优先于第三位置，同级按球员 ID 升序；每名球员最多改派一次。',
        '目标优先级：缺门将（候选池 ≥ 2 名门将时判定）→ 人数差 > 1 → 位置差（含门将）→ 两队星级总分差。'
      ],
      steps: [
        { title: '有效位置计算', detail: '先按第一位置统计各位置人数；不足 2 人的位置从第二/第三位置补位，补位后的有效位置用于后续全部阶段。' },
        snakeStep('有效位置'),
        { title: '修平与门将修复', detail: '人数差 > 1 时移动最低分外场球员；候选池 ≥ 2 名门将时保证每队至少 1 名。' },
        { title: '局部搜索', detail: '以「位置差优先于总分差」的比较顺序反复取最优跨队交换，直到无严格更优或达到轮数上限；只交换不移动，人数差保持不变。' }
      ]
    },
    {
      code: 2,
      isDefault: false,
      summary: '沿用已公示的季度固定小组：每队选 1–4 组，缺席成员从机动池自动补位。',
      points: [
        '仅队内赛/训练赛且比赛开赛日所在季度固定小组已公示时可用。',
        'A/B 两侧各选 1–4 个固定组，两侧互不重叠；组对历史只做提示，不阻止选择。',
        '固定组成员缺席时，从机动池按缺位的外场位置优先补入，其次补入次数少者，最后按周期排名。',
        '生成后仍按球员级 A/B 调整与保存；侧别映射只用于展示补位来源。'
      ],
      steps: [
        { title: '选择固定组', detail: '为 A/B 各选 1–4 个已公示固定组，两侧互不重叠。' },
        { title: '缺席判定', detail: '按本场确认名单判定固定组成员是否在场。' },
        { title: '机动池补位', detail: '按缺位位置、较少被补入与周期排名依次从机动池补入。' },
        { title: '调整与保存', detail: '可拖拽调整补位球员；保存仍写球员级 A/B 与侧别映射。' }
      ]
    }
  ];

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

  /** C 端可见分组口径：已保存（savedAt 非空）且 A/B 至少一侧有名单；草稿或空分组返回 null（P-286）。 */
  function savedGroupingOf(grouping) {
    return grouping && grouping.savedAt && ((grouping.A || []).length || (grouping.B || []).length)
      ? grouping
      : null;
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

  Object.assign(Y, { groupingEligiblePlayers, groupingProfiles, groupingStrategyLabel, normalizeGroupingStrategy, groupingEffectivePositions, positionCountsOf, groupingObjective, buildGrouping, buildFixedGrouping, savedGroupingOf, groupingSummary, groupingRosterDiff, saveGroupingSnapshot, combinedWarnings, GROUPING_RULES_NOTE, GROUPING_STRATEGY_RULES, GROUPING_RULES_NOTE_TECHNICAL, GROUPING_STRATEGY_RULES_TECHNICAL, groupingRuleCardHtml });
})();
