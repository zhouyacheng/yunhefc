(function () {
  const DATA = window.YHFC_DATA;
  const STORAGE_KEY = 'yunhefc_prototype_v1';
  const clone = (value) => JSON.parse(JSON.stringify(value));
  // 赛季归属统一按 Asia/Shanghai 年份，避免原型在非 CST 浏览器下漂移。
  const SHANGHAI_YEAR = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric'
  });
  const shanghaiYear = (value) => {
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return '';
    return SHANGHAI_YEAR.formatToParts(date).find((part) => part.type === 'year')?.value
      || String(date.getFullYear());
  };
  const DEMO_SEED_BATCH = 3;
  const range = (from, to) => Array.from({ length: to - from + 1 }, (_, index) => from + index);
  const DEMO_SEED_PLAYER_IDS = range(22, 51);
  const DEMO_SEED_REGISTRATIONS = {
    m2: range(22, 41),
    m7: range(22, 31).concat(range(42, 51))
  };
  const DEMO_SEED_FULL_MATCHES = ['m9'];

  function defaultState() {
    return {
      currentUserId: 0,
      players: clone(DATA.players),
      matches: clone(DATA.matches),
      roles: clone(DATA.roles),
      permissions: clone(DATA.permissions),
      notifications: clone(DATA.notifications),
      audit: clone(DATA.audit),
      settings: clone(DATA.settings),
      invites: clone(DATA.invites || []),
      customFormations: clone(DATA.customFormations || []),
      sponsors: clone(DATA.sponsors || []),
      albums: clone(DATA.albums || []),
      posts: clone(DATA.posts || []),
      messages: clone(DATA.messages || []),
      statsImports: clone(DATA.statsImports || []),
      fixedGroupCycles: clone(DATA.fixedGroupCycles || []),
      fixedGroupPairings: clone(DATA.fixedGroupPairings || [])
    };
  }

  function inferOurSide(homeName, awayName, type, title) {
    if (!['OFFICIAL', 'FRIENDLY'].includes(type)) return null;
    const ours = (name) => String(name || '').includes('云河FC');
    const home = String(homeName || '');
    const away = String(awayName || '');
    if (ours(home) && !ours(away)) return 'HOME';
    if (ours(away) && !ours(home)) return 'AWAY';
    const parts = String(title || '').split(/\s+(?:vs|VS)\s+/);
    if (parts.length === 2) {
      if (ours(parts[0]) && !ours(parts[1])) return 'HOME';
      if (ours(parts[1]) && !ours(parts[0])) return 'AWAY';
    }
    return null;
  }

  function seasonKeyOf(match) {
    const explicit = String(match.season || '').match(/\d{4}/);
    return explicit ? explicit[0] : shanghaiYear(match.start);
  }

  function currentSeason() {
    return shanghaiYear(new Date());
  }

  function defaultDeadlines(start, settings) {
    const configured = settings || {};
    const parseTime = (value, fallbackHour, fallbackMinute) => {
      const match = String(value || '').match(/^([01]\d|2[0-3]):([0-5]\d)$/);
      return match ? [Number(match[1]), Number(match[2])] : [fallbackHour, fallbackMinute];
    };
    const [deadlineHour, deadlineMinute] = parseTime(configured.signupDeadlineTime, 20, 0);
    const [lockHour, lockMinute] = parseTime(configured.cancelLockTime, 20, 1);
    const day = new Date(start);
    day.setDate(day.getDate() - 1);
    day.setHours(deadlineHour, deadlineMinute, 0, 0);
    const lock = new Date(start);
    lock.setDate(lock.getDate() - 1);
    lock.setHours(lockHour, lockMinute, 0, 0);
    return { signupDeadline: day.toISOString(), cancelLock: lock.toISOString() };
  }

  function assignMissingOrdinals(matches) {
    backfillMatchOrdinals(matches);
    const missing = matches
      .filter((match) => match.seasonMatchNo == null || match.totalMatchNo == null)
      .sort((a, b) => new Date(a.start) - new Date(b.start));
    let totalMax = Math.max(0, ...matches.map((match) => Number(match.totalMatchNo) || 0));
    for (const match of missing) {
      const key = seasonKeyOf(match);
      const seasonMax = Math.max(0, ...matches
        .filter((item) => item !== match && seasonKeyOf(item) === key)
        .map((item) => Number(item.seasonMatchNo) || 0));
      if (match.seasonMatchNo == null) match.seasonMatchNo = seasonMax + 1;
      if (match.totalMatchNo == null) match.totalMatchNo = totalMax + 1;
      totalMax = Math.max(totalMax, Number(match.totalMatchNo) || 0);
    }
    return matches;
  }

  function migrateState(loaded) {
    let changed = false;
    const mark = () => { changed = true; };
    const defaults = defaultState();
    ['players', 'matches', 'roles', 'permissions', 'notifications', 'audit', 'invites', 'sponsors', 'albums', 'posts', 'messages', 'statsImports', 'fixedGroupCycles', 'fixedGroupPairings'].forEach((key) => {
      if (!Array.isArray(loaded[key])) {
        loaded[key] = defaults[key];
        mark();
      }
    });
    if (!loaded.settings || typeof loaded.settings !== 'object') {
      loaded.settings = clone(DATA.settings);
      mark();
    }
    if (!Array.isArray(loaded.customFormations)) {
      loaded.customFormations = clone(DATA.customFormations || []);
      mark();
    }
    loaded.settings = { ...DATA.settings, ...loaded.settings };
    const legacyPermissionCodes = {
      'match:view': 'match:view:any',
      'match:create': 'match:create:any',
      'match:edit': 'match:edit:any',
      'match:status:update': 'match:status:any',
      'lineup:view': 'lineup:view:any',
      'grouping:view': 'grouping:view:any'
    };
    loaded.permissions = clone(DATA.permissions);
    for (const role of loaded.roles) {
      role.permissions = (role.permissions || []).map((code) => legacyPermissionCodes[code] || code);
    }
    const allPermissionCodes = loaded.permissions.map((permission) => permission.code);
    const adminRole = loaded.roles.find((role) => role.code === 'ADMIN');
    if (adminRole && (loaded.permissionVersion !== 4 || allPermissionCodes.some((code) => !adminRole.permissions.includes(code)))) {
      adminRole.permissions = allPermissionCodes.slice();
      loaded.permissionVersion = 4;
      mark();
    }
    for (const match of loaded.matches) {
      if (!match.lineups) { match.lineups = {}; mark(); }
      if (!['INTERNAL', 'TRAINING'].includes(match.type) && !['HOME', 'AWAY'].includes(match.ourSide)) {
        match.ourSide = inferOurSide(match.homeTeamName, match.awayTeamName, match.type, match.title) || 'HOME';
        mark();
      }
      if (match.waitlistCapacity == null) { match.waitlistCapacity = loaded.settings.maxWaitlist; mark(); }
      const startDay = new Date(match.start);
      if (!Number.isNaN(startDay.getTime()) && (!match.signupDeadline || !match.cancelLock)) {
        const { signupDeadline, cancelLock } = defaultDeadlines(startDay, loaded.settings);
        if (!match.signupDeadline) { match.signupDeadline = signupDeadline; mark(); }
        if (!match.cancelLock) { match.cancelLock = cancelLock; mark(); }
      }
      if (typeof match.includeGuests !== 'boolean') { match.includeGuests = true; mark(); }
      if (typeof match.manualStatus !== 'boolean') { match.manualStatus = false; mark(); }
      if (!match.events) { match.events = []; mark(); }
      for (const event of match.events) {
        if (event.deletedAt === undefined) { event.deletedAt = null; mark(); }
        if (event.createdBy === undefined) { event.createdBy = null; mark(); }
      }
      if (match.grouping) {
        if (!Array.isArray(match.grouping.A)) { match.grouping.A = []; mark(); }
        if (!Array.isArray(match.grouping.B)) { match.grouping.B = []; mark(); }
        if (!match.grouping.captains) {
          match.grouping.captains = { A: null, B: null };
          mark();
        } else {
          const captains = match.grouping.captains;
          if (captains.A != null && !match.grouping.A.includes(Number(captains.A))) { captains.A = null; mark(); }
          if (captains.B != null && !match.grouping.B.includes(Number(captains.B))) { captains.B = null; mark(); }
        }
        if (!match.grouping.rosterFingerprint) {
          match.grouping.rosterFingerprint = rosterFingerprint(match.grouping.A.concat(match.grouping.B));
          mark();
        }
      }
    }
    // P-186：旧副位置数组迁移为单个第二位置，第三位置置空。
    for (const player of loaded.players) {
      if (Array.isArray(player.secondary)) {
        const first = player.secondary.find((code) => typeof code === 'string' && code !== player.position);
        player.secondary = first === undefined ? null : first;
        mark();
      } else if (player.secondary === undefined) {
        player.secondary = null;
        mark();
      }
      if (player.third === undefined) {
        player.third = null;
        mark();
      }
    }

    if (loaded.demoSeedBatch !== DEMO_SEED_BATCH) {
      for (const id of DEMO_SEED_PLAYER_IDS) {
        if (loaded.players.some((player) => player.id === id)) continue;
        const seedPlayer = DATA.players.find((player) => player.id === id);
        if (seedPlayer) {
          loaded.players.push(clone(seedPlayer));
          mark();
        }
      }
      for (const [matchId, playerIds] of Object.entries(DEMO_SEED_REGISTRATIONS)) {
        const match = loaded.matches.find((item) => item.id === matchId);
        const seedMatch = DATA.matches.find((item) => item.id === matchId);
        if (!match || !seedMatch) continue;
        if (!Array.isArray(match.registrations)) { match.registrations = []; mark(); }
        for (const playerId of playerIds) {
          if (match.registrations.some((registration) => registration.playerId === playerId)) continue;
          const seedRegistration = seedMatch.registrations.find((registration) => registration.playerId === playerId);
          if (seedRegistration) {
            match.registrations.push(clone(seedRegistration));
            mark();
          }
        }
        const confirmed = match.registrations.filter((registration) => registration.status === 'CONFIRMED');
        const formalConfirmed = confirmed.filter((registration) => registration.type === 'PLAYER').length;
        const guestConfirmed = confirmed.filter((registration) => registration.type === 'GUEST').length;
        const targetCapacity = Math.max(Number(match.capacity) || 0, Number(seedMatch.capacity) || 0, formalConfirmed);
        const targetGuestCapacity = Math.max(Number(match.guestCapacity) || 0, Number(seedMatch.guestCapacity) || 0, guestConfirmed);
        if (match.capacity !== targetCapacity) {
          match.capacity = targetCapacity;
          mark();
        }
        if (match.guestCapacity !== targetGuestCapacity) {
          match.guestCapacity = targetGuestCapacity;
          mark();
        }
      }
      for (const matchId of DEMO_SEED_FULL_MATCHES) {
        const seedMatch = DATA.matches.find((item) => item.id === matchId);
        if (!seedMatch) continue;
        let match = loaded.matches.find((item) => item.id === matchId);
        if (!match) {
          match = clone(seedMatch);
          loaded.matches.push(match);
          mark();
        }
        if (!Array.isArray(match.registrations)) { match.registrations = []; mark(); }
        if (match.format !== seedMatch.format) {
          match.format = seedMatch.format;
          mark();
        }
        for (const seedRegistration of seedMatch.registrations) {
          if (match.registrations.some((registration) => registration.playerId === seedRegistration.playerId)) continue;
          match.registrations.push(clone(seedRegistration));
          mark();
        }
        const confirmed = match.registrations.filter((registration) => registration.status === 'CONFIRMED');
        const formalConfirmed = confirmed.filter((registration) => registration.type === 'PLAYER').length;
        const guestConfirmed = confirmed.filter((registration) => registration.type === 'GUEST').length;
        const targetCapacity = Math.max(Number(match.capacity) || 0, Number(seedMatch.capacity) || 0, formalConfirmed);
        const targetGuestCapacity = Math.max(Number(match.guestCapacity) || 0, Number(seedMatch.guestCapacity) || 0, guestConfirmed);
        if (match.capacity !== targetCapacity) {
          match.capacity = targetCapacity;
          mark();
        }
        if (match.guestCapacity !== targetGuestCapacity) {
          match.guestCapacity = targetGuestCapacity;
          mark();
        }
      }
      loaded.demoSeedBatch = DEMO_SEED_BATCH;
      mark();
    }
    loaded.matches = normalizeLineups(loaded.matches);
    for (const match of loaded.matches) {
      for (const side of ['HOME', 'AWAY']) {
        const lineup = match.lineups[side];
        if (!lineup) continue;
        if (!Array.isArray(lineup.bench)) { lineup.bench = []; mark(); }
        if (!Number.isInteger(lineup.version)) { lineup.version = 0; mark(); }
        if (lineup.updatedAt === undefined) { lineup.updatedAt = null; mark(); }
        if (lineup.updatedBy === undefined) { lineup.updatedBy = null; mark(); }
      }
    }
    const missingOrdinals = loaded.matches.filter((match) => match.seasonMatchNo == null || match.totalMatchNo == null).length;
    assignMissingOrdinals(loaded.matches);
    if (missingOrdinals) mark();
    return changed;
  }

  function loadState() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        const loaded = JSON.parse(raw);
        if (migrateState(loaded)) localStorage.setItem(STORAGE_KEY, JSON.stringify(loaded));
        return loaded;
      }
    } catch (error) {
      console.warn('Failed to read prototype state', error);
    }
    const initial = defaultState();
    migrateState(initial);
    localStorage.setItem(STORAGE_KEY, JSON.stringify(initial));
    return initial;
  }

  function normalizeLineups(matches) {
    for (const match of matches || []) {
      if (!match.lineups) match.lineups = {};
      if (match.lineups.MAIN) {
        const side = match.ourSide === 'AWAY' ? 'AWAY' : 'HOME';
        if (!match.lineups[side]) match.lineups[side] = match.lineups.MAIN;
        delete match.lineups.MAIN;
      }
      if (match.lineups.A) {
        if (!match.lineups.HOME) match.lineups.HOME = match.lineups.A;
        delete match.lineups.A;
      }
      if (match.lineups.B) {
        if (!match.lineups.AWAY) match.lineups.AWAY = match.lineups.B;
        delete match.lineups.B;
      }
    }
    return matches;
  }

  function backfillMatchOrdinals(matches) {
    matches.forEach((match) => {
      const seed = DATA.matches.find((item) => item.id === match.id);
      if (!seed) return;
      if (match.seasonMatchNo == null && seed.seasonMatchNo != null) match.seasonMatchNo = seed.seasonMatchNo;
      if (match.totalMatchNo == null && seed.totalMatchNo != null) match.totalMatchNo = seed.totalMatchNo;
    });
    return matches;
  }

  const state = loadState();

  function save() {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  }

  function resetDemo() {
    localStorage.removeItem(STORAGE_KEY);
    location.href = 'index.html';
  }

  const DEMO_PHONES = {
    1: '13800000000',
    2: '13900000002',
    3: '13900000001',
    21: '13900000021'
  };

  function currentUser() {
    if (!state.currentUserId) {
      return { id: 0, name: '访客', type: 'VISITOR', status: 'VISITOR', admin: false, color: '#64748b' };
    }
    return state.players.find((player) => player.id === state.currentUserId) ||
      { id: 0, name: '访客', type: 'VISITOR', status: 'VISITOR', admin: false, color: '#64748b' };
  }

  function rolesOf(player) {
    if (!player || !player.id) return ['VISITOR'];
    if (Array.isArray(player.roles) && player.roles.length) return player.roles;
    if (player.admin) return ['ADMIN', 'PLAYER'];
    if (player.type === 'GUEST') return ['GUEST'];
    return ['PLAYER'];
  }

  function permissionsOf(player) {
    const user = player || currentUser();
    const codes = new Set();
    rolesOf(user).forEach((roleCode) => {
      const role = state.roles.find((item) => item.code === roleCode);
      (role ? role.permissions : []).forEach((code) => codes.add(code));
    });
    return Array.from(codes);
  }

  function hasPermission(code, player) {
    return permissionsOf(player).includes(code);
  }

  // P-187：赞助三级固定枚举，页面与后台共用同一顺序与中文标签。
  const SPONSOR_TIERS = [
    { code: 0, label: '白金赞助' },
    { code: 1, label: '黄金赞助' },
    { code: 2, label: '特别支持' }
  ];
  function sponsorTierLabel(tier) {
    const item = SPONSOR_TIERS.find((entry) => entry.code === Number(tier));
    return item ? item.label : '未知等级';
  }

  const ADMIN_SECTION_PERMISSIONS = {
    matches: 'match:view:any',
    registrations: 'attendance:view:any',
    events: 'event:edit:any',
    lineup: 'lineup:view:any',
    grouping: 'grouping:view:any',
    players: 'player:view:any',
    roles: 'role:view:any',
    settings: 'settings:view:any',
    jobs: 'job:manage:any',
    audit: 'audit:view:any',
    invites: 'invite:manage:any',
    votes: 'vote:manage:any',
    sponsors: 'sponsor:manage:any',
    fixedgroups: 'fixedgroup:manage:any',
    messages: 'message:manage:any',
    statsimports: 'stats:manage:any'
  };

  const ADMIN_ENTRY_PERMISSIONS = [
    'match:create:any', 'match:edit:any', 'match:status:any', 'registration:remove:any',
    'attendance:mark:any', 'event:edit:any', 'event:delete:any', 'lineup:edit:any',
    'grouping:generate:any', 'player:edit:any', 'role:manage:any', 'settings:manage:any',
    'invite:manage:any', 'vote:manage:any', 'message:manage:any', 'stats:manage:any'
  ];

  function canAccessAdmin(player) {
    const user = player || currentUser();
    return user.status === 'ACTIVE' && ADMIN_ENTRY_PERMISSIONS.some((code) => hasPermission(code, user));
  }

  function roleCanManage(role) {
    return ((role && role.permissions) || []).some((code) => code.startsWith('role:manage'));
  }

  function managerRoleCodes() {
    return state.roles.filter(roleCanManage).map((role) => role.code);
  }

  function isTerminalMatch(match) {
    return Boolean(match) && ['CANCELLED', 'FINISHED'].includes(match.status);
  }

  function eventEntryOpen(match) {
    return Boolean(match) && ['IN_PROGRESS', 'FINISHED'].includes(match.status);
  }

  function isActiveManager(player, roles) {
    const managerCodes = managerRoleCodes();
    return player.status === 'ACTIVE' && (roles || rolesOf(player)).some((code) => managerCodes.includes(code));
  }

  const CANCELLED_REGISTRATION_NOTICE = '比赛已取消，报名记录仅保留、已作废，不占名额、不计考勤。';

  function registrationBadgeMeta(match, registration) {
    if (match && match.status === 'CANCELLED') return { label: '已作废', cls: 'badge-cancelled' };
    if (registration && registration.status === 'WAITLISTED') return { label: '候补', cls: 'badge-postponed' };
    if (registration && registration.status === 'CANCELLED') return { label: '已取消', cls: 'badge-muted' };
    if (registration && registration.status === 'REMOVED') return { label: '已移除', cls: 'badge-cancelled' };
    return { label: '已报名', cls: 'badge-open' };
  }

  function userRole(player) {
    const user = player || currentUser();
    if (!user.id) return 'VISITOR';
    if (user.status === 'PENDING') return 'PENDING';
    const roles = rolesOf(user);
    if (roles.includes('ADMIN') || user.admin) return 'ADMIN';
    if (roles.includes('GUEST') && !roles.includes('PLAYER')) return 'GUEST';
    if (roles.includes('PLAYER') || roles.includes('COACH')) return 'PLAYER';
    return 'GUEST';
  }

  function isVisitor() { return userRole() === 'VISITOR'; }
  function isPending() { return userRole() === 'PENDING'; }

  function setUser(id, redirect) {
    const targetUser = state.players.find((player) => player.id === Number(id));
    if (targetUser && targetUser.status === 'DISABLED') {
      toast('账号已注销，可通过手机号重新注册入队');
      return;
    }
    state.currentUserId = Number(id) || 0;
    save();
    if (redirect) {
      const target = String(redirect);
      if (/^[A-Za-z0-9._-]+\.html(?:\?[A-Za-z0-9._=&%-]*)?$/.test(target)) {
        location.href = target;
      } else {
        location.reload();
      }
    } else {
      location.reload();
    }
  }

  function updatePlayer(playerId, patch, actorName) {
    const player = playerById(playerId);
    if (!player) return { ok: false, message: '球员不存在' };
    const self = Number(currentUser().id) === Number(playerId);
    if (!hasPermission('player:edit:any') && !(self && hasPermission('player:edit:own'))) {
      return { ok: false, message: '没有编辑球员资料的权限' };
    }
    const before = {};
    const after = {};
    if (patch.name !== undefined) {
      const name = String(patch.name).trim();
      if (!name) return { ok: false, message: '姓名不能为空' };
      if (name !== player.name) { before.name = player.name; player.name = name; after.name = name; }
    }
    if (patch.jersey !== undefined && hasPermission('player:edit:any')) {
      const jersey = patch.jersey === null ? null : Number(patch.jersey);
      if (jersey !== null && (!Number.isInteger(jersey) || jersey < 0 || jersey > 65535)) return { ok: false, message: '号码必须为 0–65535 的整数' };
      if (jersey !== player.jersey) { before.jersey = player.jersey; player.jersey = jersey; after.jersey = jersey; }
    }
    if (patch.region !== undefined) {
      const region = String(patch.region).trim();
      if (region !== (player.region || '')) { before.region = player.region || ''; player.region = region; after.region = region; }
    }
    if (patch.remark !== undefined) {
      const remark = String(patch.remark).trim();
      if (remark.length > 200) return { ok: false, message: '备注最多 200 个字符' };
      if (remark !== (player.remark || '')) { before.remark = player.remark || ''; player.remark = remark; after.remark = remark; }
    }
    const positions = GROUP_POSITIONS;
    if (patch.position !== undefined) {
      if (!positions.includes(patch.position)) return { ok: false, message: '第一位置无效' };
      if (patch.position !== player.position) { before.position = player.position; player.position = patch.position; after.position = patch.position; }
    }
    let secondary = patch.secondary !== undefined ? (patch.secondary || null) : (player.secondary || null);
    if (secondary !== null && (!positions.includes(secondary) || secondary === player.position)) {
      if (patch.secondary !== undefined) return { ok: false, message: '第二位置无效' };
      secondary = null;
    }
    let third = patch.third !== undefined ? (patch.third || null) : (player.third || null);
    if (third !== null && secondary === null) {
      if (patch.third !== undefined && patch.third !== null) {
        return { ok: false, message: '设置第三位置前请先设置第二位置' };
      }
      third = null;
    }
    if (third !== null && (!positions.includes(third) || third === player.position || third === secondary)) {
      if (patch.third !== undefined) return { ok: false, message: '第三位置无效' };
      third = null;
    }
    if (secondary !== (player.secondary || null)) {
      before.secondary = player.secondary || null; player.secondary = secondary; after.secondary = secondary;
    }
    if (third !== (player.third || null)) {
      before.third = player.third || null; player.third = third; after.third = third;
    }
    if (patch.avatar !== undefined) {
      const avatarValue = String(patch.avatar || '');
      if (avatarValue && avatarValue.length > 400000) return { ok: false, message: '头像图片过大' };
      if (avatarValue !== (player.avatar || '')) { before.avatar = player.avatar || ''; player.avatar = avatarValue; after.avatar = avatarValue ? '已更新' : '已清除'; }
    }
    if (patch.skill !== undefined && hasPermission('player:edit:any')) {
      const skill = Number(patch.skill);
      if (!Number.isFinite(skill) || skill < 1 || skill > 5 || Number(skill.toFixed(2)) !== skill) {
        return { ok: false, message: '星级必须为 1.00–5.00，最多两位小数' };
      }
      if (skill !== player.skill) { before.skill = player.skill; player.skill = skill; after.skill = skill; }
    }
    player.updatedAt = new Date().toISOString();
    save();
    addAudit(actorName || currentUser().name, '编辑球员', player.name, { before, after });
    return { ok: true };
  }

  function updateProfile(playerId, patch) {
    const user = currentUser();
    if (!user.id) return { ok: false, message: '请先登录' };
    if (Number(user.id) !== Number(playerId)) return { ok: false, message: '只能编辑自己的资料' };
    if (!hasPermission('player:edit:own', user)) return { ok: false, message: '没有编辑资料的权限' };
    return updatePlayer(playerId, {
      name: patch.name,
      region: patch.region,
      remark: patch.remark,
      position: patch.position,
      secondary: patch.secondary,
      third: patch.third,
      avatar: patch.avatar
    }, user.name);
  }

  function playerById(id) { return state.players.find((player) => player.id === Number(id)); }

  function playerMap() {
    return state.players.reduce((map, player) => {
      map[player.id] = player;
      return map;
    }, {});
  }
  function matchById(id) { return state.matches.find((match) => match.id === id); }

  function paginate(list, page, pageSize) {
    const total = list.length;
    const totalPages = Math.max(1, Math.ceil(total / pageSize));
    const current = Math.min(Math.max(1, page), totalPages);
    return { items: list.slice((current - 1) * pageSize, current * pageSize), page: current, totalPages, total };
  }

  const PAGINATION_PAGE_SIZES = [10, 20, 50, 100];

  function paginationPages(page, totalPages) {
    const count = Math.min(5, totalPages);
    if (count <= 0) return [];
    const maxStart = totalPages - count + 1;
    const start = Math.min(Math.max(1, page - Math.floor(count / 2)), maxStart);
    return Array.from({ length: count }, (_, index) => start + index);
  }

  function paginationHtml(page, totalPages, total, pageSize) {
    return `<div class="pagination"${total ? '' : ' hidden'}>
      <label class="pagination-size">每页<select class="input input-sm" data-page-size>${PAGINATION_PAGE_SIZES.map((size) => `<option value="${size}"${size === pageSize ? ' selected' : ''}>${size} 条</option>`).join('')}</select></label>
      <button class="btn btn-ghost btn-sm" data-page="${page - 1}"${page <= 1 ? ' disabled' : ''}>上一页</button>
      <span class="muted">第 ${page} / ${totalPages} 页 · 共 ${total} 条</span>
      <button class="btn btn-ghost btn-sm" data-page="${page + 1}"${page >= totalPages ? ' disabled' : ''}>下一页</button>
    </div>`;
  }

  /** C02 赛程分页：对齐管理端 Element Plus 样式（仅比赛页使用，管理端原型仍用 paginationHtml）。 */
  function matchPaginationHtml(page, totalPages, total, pageSize) {
    const prevIcon = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" aria-hidden="true"><path fill="currentColor" d="M609.408 149.376 277.76 489.6a32 32 0 0 0 0 44.672l331.648 340.352a29.12 29.12 0 0 0 41.728 0 30.59 30.59 0 0 0 0-42.752L339.264 511.936l311.872-319.872a30.59 30.59 0 0 0 0-42.688 29.12 29.12 0 0 0-41.728 0"></path></svg>';
    const nextIcon = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" aria-hidden="true"><path fill="currentColor" d="M340.864 149.312a30.59 30.59 0 0 0 0 42.752L652.736 512 340.864 831.872a30.59 30.59 0 0 0 0 42.752 29.12 29.12 0 0 0 41.728 0L714.24 534.336a32 32 0 0 0 0-44.672L382.592 149.376a29.12 29.12 0 0 0-41.728 0z"></path></svg>';
    const pages = paginationPages(page, totalPages)
      .map((number) => `<button class="pagination-page${number === page ? ' is-active' : ''}" type="button" data-page="${number}"${number === page ? ' aria-current="page"' : ''}>${number}</button>`)
      .join('');
    return `<div class="pagination pagination--element"${total ? '' : ' hidden'}>
      <span class="pagination-total">共 ${total} 条</span>
      <label class="pagination-size"><select class="pagination-select" data-page-size>${PAGINATION_PAGE_SIZES.map((size) => `<option value="${size}"${size === pageSize ? ' selected' : ''}>${size}条/页</option>`).join('')}</select></label>
      <button class="pagination-btn" type="button" data-page="${page - 1}" aria-label="上一页"${page <= 1 ? ' disabled' : ''}>${prevIcon}</button>
      ${pages}
      <button class="pagination-btn" type="button" data-page="${page + 1}" aria-label="下一页"${page >= totalPages ? ' disabled' : ''}>${nextIcon}</button>
    </div>`;
  }

  function matchOrdinalLabel(match) {
    if (!match) return '';
    if (!match.seasonMatchNo && !match.totalMatchNo) return '';
    const seasonYear = match.season && match.season.match(/\d{4}/);
    const year = seasonYear ? seasonYear[0] : shanghaiYear(match.start);
    return `${year}赛季第${match.seasonMatchNo ?? '—'}场（累计${match.totalMatchNo ?? '—'}场）`;
  }

  function notify(userId, title, body) {
    state.notifications.unshift({
      id: 'n' + Date.now() + Math.random().toString(16).slice(2),
      userId: Number(userId),
      title,
      body,
      at: new Date().toISOString(),
      read: false
    });
    state.notifications = state.notifications.slice(0, 100);
    save();
  }

  function addAudit(actor, action, target, meta, options) {
    state.audit.unshift({
      id: 'a' + Date.now() + Math.random().toString(16).slice(2),
      actor: actor || '系统',
      action,
      target,
      at: new Date().toISOString(),
      operateAt: new Date().toISOString(),
      ...(meta || {})
    });
    state.audit = state.audit.slice(0, 120);
    if (!options || options.save !== false) save();
  }

  function persistCatalogsAndAudit() {
    try {
      const persisted = JSON.parse(localStorage.getItem(STORAGE_KEY) || 'null');
      const next = persisted || clone(state);
      next.customFormations = clone(state.customFormations || []);
      next.audit = clone(state.audit || []);
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
    } catch (error) {
      save();
    }
  }

  function formatDate(iso) {
    const date = new Date(iso);
    return `${date.getMonth() + 1}月${date.getDate()}日`;
  }

  function formatTime(iso) {
    const date = new Date(iso);
    return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
  }

  function weekday(iso) {
    return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][new Date(iso).getDay()];
  }

  function creatorDisplayText(creator) {
    const { name, userId, system } = creator || {};
    if (system) return '系统';
    if (name) return name;
    if (userId !== null && userId !== undefined) return `用户 #${userId}`;
    return '—';
  }

  function formatDateTime(iso) {
    return `${formatDate(iso)} ${weekday(iso)} ${formatTime(iso)}`;
  }

  // 与 shared inviteValidityDaysText 同口径（原型不使用 TS 共享包）。
  function inviteValidityDaysText(invite) {
    const createdAt = new Date(invite.createdAt).getTime();
    const expiresAt = new Date(invite.expiresAt).getTime();
    if (!Number.isFinite(createdAt) || !Number.isFinite(expiresAt) || expiresAt <= createdAt) {
      return '—';
    }
    return `${Math.max(1, Math.round((expiresAt - createdAt) / 86400000))} 天`;
  }

  function formatMatchDay(iso) {
    const date = new Date(iso);
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${year}/${month}/${day} ${weekday(iso)}`;
  }

  function formatDateTimeRange(start, end) {
    if (!start || !end) return formatDateTime(start);
    const startDate = new Date(start);
    const endDate = new Date(end);
    if (Number.isNaN(startDate.getTime()) || Number.isNaN(endDate.getTime())) {
      return formatDateTime(start);
    }
    const sameDay =
      startDate.getFullYear() === endDate.getFullYear()
      && startDate.getMonth() === endDate.getMonth()
      && startDate.getDate() === endDate.getDate();
    const endText = sameDay ? formatTime(end) : `${formatDate(end)} ${formatTime(end)}`;
    return `${formatDateTime(start)} ~ ${endText}`;
  }

  function formatRelative(iso) {
    const diff = new Date(iso).getTime() - Date.now();
    const days = Math.round(diff / 86400000);
    if (Math.abs(days) >= 1) return days > 0 ? `${days} 天后` : `${Math.abs(days)} 天前`;
    const hours = Math.round(diff / 3600000);
    if (Math.abs(hours) >= 1) return hours > 0 ? `${hours} 小时后` : `${Math.abs(hours)} 小时前`;
    const minutes = Math.round(diff / 60000);
    return minutes >= 0 ? `${minutes} 分钟后` : `${Math.abs(minutes)} 分钟前`;
  }

  function initials(name) {
    if (!name) return '?';
    return name.slice(0, 2);
  }

  const POSITION_META = {
    GOALKEEPER: { label: '门将', short: 'GK', order: 3 },
    DEFENDER: { label: '后卫', short: 'DEF', order: 2 },
    MIDFIELDER: { label: '中场', short: 'MID', order: 1 },
    FORWARD: { label: '前锋', short: 'FWD', order: 0 }
  };
  const POSITIONS = Object.keys(POSITION_META).sort((a, b) => POSITION_META[a].order - POSITION_META[b].order);
  const OUTFIELD_POSITIONS = POSITIONS.filter((code) => code !== 'GOALKEEPER');
  const GROUP_POSITIONS = POSITIONS.slice().sort((a, b) => POSITION_META[b].order - POSITION_META[a].order);
  const MATCH_TYPE_META = {
    OFFICIAL: { label: '正式比赛', internal: false },
    INTERNAL: { label: '队内赛', internal: true },
    TRAINING: { label: '训练赛', internal: true },
    FRIENDLY: { label: '友谊赛', internal: false }
  };
  const MATCH_TYPES = Object.keys(MATCH_TYPE_META);
  const INTERNAL_TYPES = MATCH_TYPES.filter((type) => MATCH_TYPE_META[type].internal);
  const MATCH_STATUS_META = {
    SIGNUP_OPEN: { label: '报名中', cls: 'badge-open', rank: 0 },
    SIGNUP_CLOSED: { label: '报名截止', cls: 'badge-closed', rank: 1 },
    LOCKED: { label: '锁定', cls: 'badge-locked', rank: 2 },
    IN_PROGRESS: { label: '进行中', cls: 'badge-live', rank: 3 },
    FINISHED: { label: '已结束', cls: 'badge-finished', rank: 4 },
    POSTPONED: { label: '已延期', cls: 'badge-postponed', rank: null },
    CANCELLED: { label: '已取消', cls: 'badge-cancelled', rank: null }
  };
  const MATCH_STATUSES = Object.keys(MATCH_STATUS_META);
  const MATCH_MANUAL_STATUSES = MATCH_STATUSES.filter((status) => status !== 'POSTPONED');
  const STATUS_RANK = MATCH_STATUSES.reduce((map, code) => {
    if (MATCH_STATUS_META[code].rank != null) map[code] = MATCH_STATUS_META[code].rank;
    return map;
  }, {});
  const EVENT_TYPE_META = {
    GOAL: { label: '进球' },
    OWN_GOAL: { label: '乌龙球' },
    SUBSTITUTION: { label: '换人' },
    YELLOW_CARD: { label: '黄牌' },
    RED_CARD: { label: '红牌' }
  };
  const EVENT_TYPES = Object.keys(EVENT_TYPE_META);
  const ATTENDANCE_STATUS_META = {
    PRESENT: { label: '正常', cls: 'badge-open' },
    ABSENT: { label: '缺勤', cls: 'badge-cancelled' },
    TEMP_PRESENT: { label: '临时到场', cls: 'badge-postponed' }
  };
  const ATTENDANCE_STATUSES = Object.keys(ATTENDANCE_STATUS_META);

  function positionLabel(code) {
    return POSITION_META[code] ? POSITION_META[code].label : (code || '—');
  }

  function positionShort(code) {
    return POSITION_META[code] ? POSITION_META[code].short : '—';
  }

  /** 同步球员编辑弹窗的三个位置下拉：禁用已占用位置，第二位置为「无」时禁用第三位置。 */
  function syncPositionSelects(form) {
    if (!form) return;
    const primary = form.querySelector('[name="position"]');
    const secondary = form.querySelector('[name="secondary"]');
    const third = form.querySelector('[name="third"]');
    if (!primary || !secondary || !third) return;
    if (secondary.value && (secondary.value === primary.value || secondary.value === third.value)) {
      secondary.value = '';
    }
    if (third.value && (!secondary.value || third.value === primary.value || third.value === secondary.value)) {
      third.value = '';
    }
    for (const option of secondary.options) {
      option.disabled = Boolean(option.value) && (option.value === primary.value || option.value === third.value);
    }
    for (const option of third.options) {
      option.disabled = Boolean(option.value) && (option.value === primary.value || option.value === secondary.value);
    }
    third.disabled = !secondary.value;
  }

  function positionRank(code) {
    return POSITION_META[code] ? POSITION_META[code].order : 9;
  }

  function typeLabel(type) {
    return MATCH_TYPE_META[type] ? MATCH_TYPE_META[type].label : type;
  }

  function eventTypeLabel(type) {
    return EVENT_TYPE_META[type] ? EVENT_TYPE_META[type].label : type;
  }

  function typeClass(type) {
    switch (Number(type)) {
      case 1:
        return 'badge-type-internal';
      case 2:
        return 'badge-type-training';
      case 3:
        return 'badge-type-friendly';
      default:
        return 'badge-type-external';
    }
  }

  function statusLabel(status) {
    return MATCH_STATUS_META[status] ? MATCH_STATUS_META[status].label : status;
  }

  function statusClass(status) {
    return MATCH_STATUS_META[status] ? MATCH_STATUS_META[status].cls : 'badge-muted';
  }

  function roleLabel(role) {
    return {
      VISITOR: '访客',
      PENDING: '待审核',
      GUEST: '外挂球员',
      PLAYER: '正式球员',
      ADMIN: '管理员',
      COACH: '教练'
    }[role] || role;
  }

  function teamNames(match) {
    if (match.type === 'INTERNAL') {
      return { home: match.homeTeamName || '橙队', away: match.awayTeamName || '兰队' };
    }
    if (match.type === 'TRAINING') {
      return { home: match.homeTeamName || '云河FC', away: match.awayTeamName || '训练组' };
    }
    if (match.homeTeamName || match.awayTeamName) {
      return {
        home: match.homeTeamName || '主队',
        away: match.awayTeamName || '客队'
      };
    }
    if (!match.opponent) {
      return { home: '云河FC', away: match.ourSide === 'AWAY' ? '待定' : '对手' };
    }
    return match.ourSide === 'AWAY'
      ? { home: match.opponent, away: '云河FC' }
      : { home: '云河FC', away: match.opponent };
  }

  function effectiveScore(match) {
    const scoring = window.YHFC && typeof window.YHFC.hasScoringEvents === 'function'
      ? window.YHFC.hasScoringEvents(match)
      : false;
    if (scoring) {
      const derived = window.YHFC.derivedScore(match);
      return { home: derived.home, away: derived.away };
    }
    return { home: match.score.home, away: match.score.away };
  }

  function winnerName(match) {
    const score = effectiveScore(match);
    if (match.status !== 'FINISHED' || score.home == null || score.away == null) return null;
    if (score.home > score.away) return teamNames(match).home;
    if (score.home < score.away) return teamNames(match).away;
    return null;
  }

  function resultOf(match) {
    const score = effectiveScore(match);
    if (match.status !== 'FINISHED' || score.home == null || score.away == null) {
      return { label: '—', cls: '' };
    }
    if (match.type === 'INTERNAL') {
      const names = teamNames(match);
      if (score.home > score.away) return { label: `${names.home} 胜`, cls: 'result-win' };
      if (score.home < score.away) return { label: `${names.away} 胜`, cls: 'result-win' };
      return { label: '平', cls: 'result-draw' };
    }
    const ourScore = match.ourSide === 'AWAY' ? score.away : score.home;
    const otherScore = match.ourSide === 'AWAY' ? score.home : score.away;
    if (ourScore > otherScore) return { label: '胜', cls: 'result-win' };
    if (ourScore < otherScore) return { label: '负', cls: 'result-loss' };
    return { label: '平', cls: 'result-draw' };
  }

  function scoreText(match) {
    const score = effectiveScore(match);
    if (score.home == null || score.away == null) return 'VS';
    return `${score.home} - ${score.away}`;
  }

  function avatar(player, size) {
    const name = player ? player.name : '访客';
    const color = player && player.color ? player.color : '#64748b';
    if (player && player.avatar) {
      return `<span class="avatar avatar-${size || 'md'}"><img src="${escapeHtml(player.avatar)}" alt="${escapeHtml(name)}"></span>`;
    }
    return `<span class="avatar avatar-${size || 'md'}" style="background:${color}">${escapeHtml(initials(name))}</span>`;
  }

  function readAvatarFile(file, maxSize) {
    return new Promise((resolve, reject) => {
      if (!file || !String(file.type || '').startsWith('image/')) {
        reject(new Error('请选择图片文件'));
        return;
      }
      if (file.size > 5 * 1024 * 1024) {
        reject(new Error('图片不能超过 5MB'));
        return;
      }
      const limit = maxSize || 256;
      const reader = new FileReader();
      reader.onerror = () => reject(new Error('图片读取失败'));
      reader.onload = () => {
        const image = new Image();
        image.onerror = () => reject(new Error('图片格式不支持'));
        image.onload = () => {
          const ratio = Math.min(1, limit / Math.max(image.width, image.height));
          const canvas = document.createElement('canvas');
          canvas.width = Math.max(1, Math.round(image.width * ratio));
          canvas.height = Math.max(1, Math.round(image.height * ratio));
          canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height);
          resolve(canvas.toDataURL('image/jpeg', 0.82));
        };
        image.src = String(reader.result);
      };
      reader.readAsDataURL(file);
    });
  }

  function stars(skill) {
    const starPath = 'M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z';
    const numeric = Number(skill);
    const hundredths = Number.isFinite(numeric)
      ? Math.max(0, Math.min(500, Math.round(numeric * 100)))
      : 0;
    const full = Math.floor(hundredths / 100);
    const half = hundredths % 100 >= 50;
    const label = (Number.isFinite(numeric) ? numeric : 0).toFixed(2);
    const parts = [
      ...Array(full).fill('full'),
      ...(half ? ['half'] : []),
      ...Array(5 - full - (half ? 1 : 0)).fill('empty')
    ];
    const cell = (part) => {
      const empty = part === 'full'
        ? ''
        : `<path class="skill-star__empty" d="${starPath}"/>`;
      const fill = part === 'empty'
        ? ''
        : `<path class="skill-star__fill${part === 'half' ? ' skill-star__fill--half' : ''}" d="${starPath}"/>`;
      return `<svg class="skill-star skill-star--${part}" viewBox="0 0 24 24" aria-hidden="true">${empty}${fill}</svg>`;
    };
    return `<span class="stars" role="img" aria-label="星级 ${label}/5">${parts.map(cell).join('')}</span>`;
  }

  function maskPhone(phone) {
    if (!phone) return '—';
    return phone.replace(/^(\d{3})\d{4}(\d{4})$/, '$1****$2');
  }

  function escapeHtml(value) {
    return String(value == null ? '' : value)
      .replaceAll('&', '&amp;')
      .replaceAll('<', '&lt;')
      .replaceAll('>', '&gt;')
      .replaceAll('"', '&quot;')
      .replaceAll("'", '&#39;');
  }

  function toast(message, type) {
    let root = document.getElementById('toast-root');
    if (!root) {
      root = document.createElement('div');
      root.id = 'toast-root';
      document.body.appendChild(root);
    }
    const item = document.createElement('div');
    item.className = `toast toast-${type || 'info'}`;
    item.textContent = message;
    root.appendChild(item);
    setTimeout(() => item.classList.add('toast-out'), 2300);
    setTimeout(() => item.remove(), 2800);
  }

  function openModal(title, body, footer) {
    let root = document.getElementById('modal-root');
    if (!root) {
      root = document.createElement('div');
      root.id = 'modal-root';
      document.body.appendChild(root);
    }
    root.innerHTML = `<div class="modal-backdrop" data-close-modal>
      <div class="modal" role="dialog" aria-modal="true">
        <div class="modal-head">
          <h3>${escapeHtml(title)}</h3>
          <button class="icon-btn" data-close-modal aria-label="关闭">×</button>
        </div>
        <div class="modal-body">${body}</div>
        ${footer ? `<div class="modal-foot">${footer}</div>` : ''}
      </div>
    </div>`;
    root.querySelectorAll('[data-close-modal]').forEach((element) => {
      element.addEventListener('click', (event) => {
        if (event.currentTarget === event.target) closeModal();
      });
    });
    const modal = root.querySelector('.modal');
    modal.addEventListener('click', (event) => event.stopPropagation());
    return modal;
  }

  function closeModal() {
    const root = document.getElementById('modal-root');
    if (root) root.innerHTML = '';
  }

  function renderHeader(active) {
    const host = document.getElementById('site-header');
    if (!host) return;
    const user = currentUser();
    const role = userRole(user);
    const loggedIn = Boolean(user.id);
    const noticeMessages = (state.messages || [])
      .filter((message) => message.status === 1 && message.publishedAt)
      .sort((a, b) => new Date(b.publishedAt) - new Date(a.publishedAt))
      .slice(0, 10);
    // P-224/P-270：公共消息公告条仅登录可见，全站页面位于站点页头下方；多条 5 秒轮播，不弹窗、无已读。
    // 关闭仅对本次页面生效，不落本地，切换页面或重新进入后再次展示。
    const noticeBar = active !== 'login' && loggedIn && noticeMessages.length
      ? `<section class="notice-band" id="site-notice"><div class="container notice-band__inner"><div class="notice-band__head"><span class="notice-band__label"><span class="notice-band__rule"></span>公告</span><span class="notice-band__actions">${noticeMessages.length > 1 ? `<span class="notice-band__counter" id="site-notice-counter">1 / ${noticeMessages.length}</span>` : ''}<button class="notice-band__close" type="button" data-close-notice aria-label="关闭公告">✕</button></span></div><div class="muted" id="site-notice-text">${escapeHtml(noticeMessages[0].content)}</div></div></section>`
      : '';
    host.innerHTML = `<header class="site-header">
      <div class="container header-inner">
        <a class="brand" href="index.html">
          <span class="brand-mark"><img src="assets/logo.png" alt="云河FC"></span>
          <span class="brand-text">云河FC</span>
        </a>
        <nav class="nav">
          <a class="${active === 'home' ? 'active' : ''}" href="index.html">首页</a>
          <a class="${active === 'matches' ? 'active' : ''}" href="matches.html">比赛</a>
          <a class="${active === 'team' ? 'active' : ''}" href="team.html">球队</a>
          <a class="${active === 'activity' ? 'active' : ''}" href="activity.html">活动</a>
          ${loggedIn && role !== 'GUEST' ? `<a class="${active === 'ledger' ? 'active' : ''}" href="ledger.html">账本</a>` : ''}
          ${canAccessAdmin(user) ? `<a class="${active === 'admin' ? 'active' : ''}" href="admin.html">管理后台</a>` : ''}
        </nav>
        <div class="header-actions">
          <button class="btn btn-ghost btn-sm" data-proto-toggle>演示身份</button>
          ${loggedIn
            ? `<a class="user-chip" href="profile.html">${avatar(user, 'sm')}<span>${escapeHtml(user.name)}</span><small>${roleLabel(role)}</small></a>`
            : `<a class="btn btn-primary btn-sm" href="login.html">登录</a>`}
        </div>
      </div>
    </header>${noticeBar}`;
    initNotice(noticeMessages);
    bindNoticeClose();
  }

  let noticeRotationTimer = null;

  function initNotice(messages) {
    if (noticeRotationTimer) {
      clearInterval(noticeRotationTimer);
      noticeRotationTimer = null;
    }
    if (!messages || messages.length <= 1) return;
    const text = document.getElementById('site-notice-text');
    const counter = document.getElementById('site-notice-counter');
    if (!text) return;
    let index = 0;
    noticeRotationTimer = setInterval(() => {
      index = (index + 1) % messages.length;
      text.textContent = messages[index].content;
      if (counter) counter.textContent = `${index + 1} / ${messages.length}`;
    }, 5000);
  }

  function bindNoticeClose() {
    const close = document.querySelector('[data-close-notice]');
    if (!close) return;
    close.addEventListener('click', () => {
      if (noticeRotationTimer) {
        clearInterval(noticeRotationTimer);
        noticeRotationTimer = null;
      }
      const section = close.closest('.notice-band');
      if (section) section.remove();
    });
  }

  function renderProtoPanel() {
    if (document.getElementById('proto-panel')) return;
    const panel = document.createElement('div');
    panel.id = 'proto-panel';
    panel.className = 'proto-panel';
    const current = state.currentUserId;
    panel.innerHTML = `<div class="proto-head">
        <div><strong>演示身份</strong><small>切换后刷新页面，操作数据保留</small></div>
        <button class="icon-btn" data-proto-close aria-label="关闭">×</button>
      </div>
      <div class="proto-list">
        ${DATA.demoUsers.map((user) => `<button class="proto-user ${Number(current) === user.id ? 'active' : ''}" data-user-id="${user.id}">
          <span>${escapeHtml(user.label)}</span><small>${escapeHtml(user.name)}</small>
        </button>`).join('')}
      </div>
      <button class="btn btn-ghost btn-block" data-reset-demo>重置演示数据</button>
      <p class="proto-note">纯前端原型 · 数据仅保存在浏览器</p>`;
    document.body.appendChild(panel);

    document.addEventListener('click', (event) => {
      const toggle = event.target.closest('[data-proto-toggle]');
      if (toggle) {
        panel.classList.toggle('open');
        return;
      }
      const userButton = event.target.closest('[data-user-id]');
      if (userButton) {
        setUser(userButton.dataset.userId);
        return;
      }
      if (event.target.closest('[data-reset-demo]')) {
        resetDemo();
        return;
      }
      if (event.target.closest('[data-proto-close]')) {
        panel.classList.remove('open');
        return;
      }
      if (panel.classList.contains('open') && !event.target.closest('#proto-panel')) {
        panel.classList.remove('open');
      }
    });
  }

  function renderMatchCard(match) {
    const names = teamNames(match);
    const winner = winnerName(match);
    const result = resultOf(match);
    const regs = match.registrations || [];
    const countRegs = (type, status) => regs.filter((registration) =>
      registration.type === type && registration.status === status).length;
    const formal = countRegs('PLAYER', 'CONFIRMED');
    const guest = countRegs('GUEST', 'CONFIRMED');
    const waitlist = countRegs('PLAYER', 'WAITLISTED');
    const stats = [
      ['formal', '正式', formal, match.capacity],
      ['guest', '外挂', guest, match.guestCapacity],
      ['waitlist', '候补', waitlist, match.waitlistCapacity],
    ].map(([key, label, used, capacity]) =>
      `<div class="match-card-stat match-card-stat--${key}"><span>${label}</span><b>${used} / ${Number(capacity) || 0}</b></div>`,
    ).join('');
    return `<a class="match-card" href="match.html?id=${match.id}">
      <div class="match-card-top">
        <span class="muted">${formatDateTime(match.start)}</span>
        <span class="match-top-right">
          ${result.label !== '—' ? `<span class="result ${result.cls}">${result.label}</span>` : ''}
          ${matchOrdinalLabel(match) ? `<span class="match-ordinal">${matchOrdinalLabel(match)}</span>` : ''}
        </span>
      </div>
      <div class="match-card-teams">
        <span class="team-name ${winner === names.home ? 'winner' : ''}">${escapeHtml(names.home)}</span>
        <span class="match-score">${scoreText(match)}</span>
        <span class="team-name ${winner === names.away ? 'winner' : ''}">${escapeHtml(names.away)}</span>
      </div>
      <div class="match-card-foot">
        <span class="badge ${typeClass(match.type)}">${typeLabel(match.type)}</span>
        <span class="muted match-venue">${escapeHtml(match.venue || '')}${match.round ? ` · 第 ${match.round} 轮` : ''}</span>
        <span class="match-status ${statusClass(match.status)}">${statusLabel(match.status)}</span>
        ${stats}
      </div>
    </a>`;
  }

  function renderSeasonSwitch({ id, options, season }) {
    const optionHtml = options.map((item) =>
      `<option value="${item}"${item === season ? ' selected' : ''}>${escapeHtml(String(item))}</option>`).join('');
    return `<div class="season-switch">
      <label class="season-switch__label" for="${id}">赛季</label>
      <span class="season-switch__control">
        <select id="${id}">${optionHtml}</select>
        <span class="season-switch__chevron" aria-hidden="true"></span>
      </span>
    </div>`;
  }

  function rosterFingerprint(ids) {
    return Array.from(new Set((ids || []).map(Number).filter(Number.isFinite)))
      .sort((a, b) => a - b)
      .join(',');
  }

  function initialize() {
    const page = document.body.dataset.page || '';
    const api = window.YHFC;
    const transitioned = api.autoTransitionMatches ? api.autoTransitionMatches(state.matches) : 0;
    if (api.autoMarkAbsences && (api.autoMarkAbsences(state.matches) || transitioned)) save();
    renderHeader(page);
    renderProtoPanel();
  }

  document.addEventListener('DOMContentLoaded', initialize);

  function albumOwnerLabel(album) {
    if (album.matchId) return `比赛 #${album.matchId}`;
    if (album.activityId) return `活动 #${album.activityId}`;
    return '球队通用';
  }

  window.YHFC = {
    state,
    DATA,
    albumOwnerLabel,
    DEMO_PHONES,
    save,
    clone,
    STORAGE_KEY,
    currentUser,
    rolesOf,
    permissionsOf,
    hasPermission,
    SPONSOR_TIERS,
    sponsorTierLabel,
    canAccessAdmin,
    isTerminalMatch,
    eventEntryOpen,
    isActiveManager,
    CANCELLED_REGISTRATION_NOTICE,
    registrationBadgeMeta,
    ADMIN_SECTION_PERMISSIONS,
    userRole,
    isVisitor,
    isPending,
    setUser,
    playerById,
    playerMap,
    matchById,
    paginate,
    paginationHtml,
    matchPaginationHtml,
    inferOurSide,
    seasonKeyOf,
    currentSeason,
    defaultDeadlines,
    updatePlayer,
    updateProfile,
    matchOrdinalLabel,
    notify,
    addAudit,
    persistCatalogsAndAudit,
    formatDate,
    formatTime,
    creatorDisplayText,
    formatDateTime,
    formatMatchDay,
    inviteValidityDaysText,
    formatDateTimeRange,
    formatRelative,
    positionLabel,
    positionShort,
    positionRank,
    syncPositionSelects,
    typeLabel,
    typeClass,
    POSITION_META,
    POSITIONS,
    OUTFIELD_POSITIONS,
    GROUP_POSITIONS,
    MATCH_TYPE_META,
    MATCH_TYPES,
    INTERNAL_TYPES,
    MATCH_STATUS_META,
    MATCH_STATUSES,
    MATCH_MANUAL_STATUSES,
    EVENT_TYPE_META,
    EVENT_TYPES,
    ATTENDANCE_STATUS_META,
    ATTENDANCE_STATUSES,
    eventTypeLabel,
    statusLabel,
    statusClass,
    STATUS_RANK,
    roleLabel,
    teamNames,
    effectiveScore,
    winnerName,
    resultOf,
    scoreText,
    avatar,
    readAvatarFile,
    stars,
    maskPhone,
    escapeHtml,
    toast,
    openModal,
    closeModal,
    renderMatchCard,
    renderSeasonSwitch,
    rosterFingerprint,
    renderProtoPanel
  };
})();
