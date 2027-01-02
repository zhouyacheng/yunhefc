(function () {
  const now = new Date();
  // P-208 自动建赛固定在本周六 16:00–18:00；周六当天则取下一周。
  const SATURDAY_OFFSET = ((6 - now.getDay() + 7) % 7) || 7;

  function iso(offsetDays, hour, minute) {
    const d = new Date(now);
    d.setDate(d.getDate() + offsetDays);
    d.setHours(hour == null ? 20 : hour, minute == null ? 0 : minute, 0, 0);
    return d.toISOString();
  }

  const players = [
    { id: 1, name: '管理员', jersey: 10, position: 'MIDFIELDER', secondary: 'FORWARD', third: null, region: '上海', remark: '队长，后场指挥官', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 18, goals: 6, assists: 8, color: '#2563eb', admin: true, wechat: true },
    { id: 2, name: '林外援', jersey: 27, position: 'MIDFIELDER', secondary: 'FORWARD', third: null, region: '苏州', type: 'GUEST', status: 'ACTIVE', skill: 3.25, appearances: 4, goals: 1, assists: 2, color: '#0f766e' },
    { id: 3, name: '陈子昂', jersey: 8, position: 'MIDFIELDER', secondary: 'DEFENDER', third: null, region: '上海', remark: '中场发动机', type: 'PLAYER', status: 'ACTIVE', skill: 4.50, appearances: 17, goals: 4, assists: 6, color: '#7c3aed', wechat: true },
    { id: 4, name: '王浩', jersey: 1, position: 'GOALKEEPER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 16, goals: 0, assists: 0, color: '#b45309', wechat: true },
    { id: 5, name: '李岩', jersey: 4, position: 'DEFENDER', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 18, goals: 0, assists: 1, color: '#be123c' },
    { id: 6, name: '赵鹏', jersey: 5, position: 'DEFENDER', secondary: null, third: null, region: '南通', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 15, goals: 1, assists: 0, color: '#0369a1' },
    { id: 7, name: '孙磊', jersey: 2, position: 'DEFENDER', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 12, goals: 0, assists: 2, color: '#4d7c0f' },
    { id: 8, name: '周凯', jersey: 6, position: 'MIDFIELDER', secondary: 'DEFENDER', third: null, region: '杭州', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 17, goals: 2, assists: 7, color: '#a21caf' },
    { id: 9, name: '吴迪', jersey: 7, position: 'MIDFIELDER', secondary: 'FORWARD', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 14, goals: 3, assists: 3, color: '#0e7490' },
    { id: 10, name: '郑宇', jersey: 9, position: 'FORWARD', secondary: 'MIDFIELDER', third: null, region: '上海', remark: '锋线核心', type: 'PLAYER', status: 'ACTIVE', skill: 5, appearances: 18, goals: 14, assists: 4, color: '#c2410c' },
    { id: 11, name: '冯晨', jersey: 11, position: 'FORWARD', secondary: null, third: null, region: '昆山', type: 'PLAYER', status: 'ACTIVE', skill: 4.99, appearances: 16, goals: 9, assists: 2, color: '#15803d' },
    { id: 12, name: '蒋涛', jersey: 12, position: 'GOALKEEPER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 6, goals: 0, assists: 0, color: '#9333ea' },
    { id: 13, name: '韩旭', jersey: 13, position: 'DEFENDER', secondary: 'FORWARD', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 10, goals: 0, assists: 1, color: '#1d4ed8' },
    { id: 14, name: '曹阳', jersey: 14, position: 'MIDFIELDER', secondary: null, third: null, region: '嘉兴', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 9, goals: 1, assists: 2, color: '#b91c1c' },
    { id: 15, name: '许峰', jersey: 15, position: 'FORWARD', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 2.75, appearances: 7, goals: 2, assists: 0, color: '#047857' },
    { id: 16, name: '何伟', jersey: 16, position: 'DEFENDER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 2, appearances: 5, goals: 0, assists: 0, color: '#6d28d9' },
    { id: 17, name: '高翔', jersey: 17, position: 'MIDFIELDER', secondary: 'FORWARD', third: null, region: '宁波', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 8, goals: 2, assists: 1, color: '#0f766e' },
    { id: 18, name: '罗宾', jersey: 18, position: 'FORWARD', secondary: null, third: null, region: '上海', type: 'GUEST', status: 'ACTIVE', skill: 3, appearances: 3, goals: 2, assists: 0, color: '#ea580c' },
    { id: 19, name: '马超', jersey: 19, position: 'GOALKEEPER', secondary: null, third: null, region: '上海', type: 'GUEST', status: 'ACTIVE', skill: 3, appearances: 2, goals: 0, assists: 0, color: '#0e7490' },
    { id: 20, name: '邓超', jersey: 20, position: 'DEFENDER', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'GUEST', status: 'ACTIVE', skill: 2, appearances: 1, goals: 0, assists: 0, color: '#7c2d12' },
    { id: 21, name: '待审核球员', jersey: 30, position: 'MIDFIELDER', secondary: null, third: null, region: '上海', type: 'GUEST', status: 'PENDING', skill: 3, appearances: 0, goals: 0, assists: 0, color: '#64748b' },
    { id: 22, name: '沈拓', jersey: 41, position: 'GOALKEEPER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 6, goals: 0, assists: 0, color: '#1e40af' },
    { id: 23, name: '程野', jersey: 42, position: 'DEFENDER', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 9, goals: 0, assists: 1, color: '#166534' },
    { id: 24, name: '陆鸣', jersey: 43, position: 'DEFENDER', secondary: null, third: null, region: '苏州', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 12, goals: 1, assists: 0, color: '#9a3412' },
    { id: 25, name: '方锐', jersey: 44, position: 'DEFENDER', secondary: 'FORWARD', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 2, appearances: 4, goals: 0, assists: 0, color: '#701a75' },
    { id: 26, name: '袁朗', jersey: 45, position: 'MIDFIELDER', secondary: 'FORWARD', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 13, goals: 5, assists: 6, color: '#0c4a6e' },
    { id: 27, name: '钟毅', jersey: 46, position: 'MIDFIELDER', secondary: 'DEFENDER', third: null, region: '杭州', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 11, goals: 2, assists: 4, color: '#7e22ce' },
    { id: 28, name: '姚远', jersey: 47, position: 'MIDFIELDER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 8, goals: 1, assists: 3, color: '#065f46' },
    { id: 29, name: '唐骁', jersey: 48, position: 'FORWARD', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 10, goals: 8, assists: 2, color: '#b45309' },
    { id: 30, name: '薛航', jersey: 49, position: 'FORWARD', secondary: null, third: null, region: '昆山', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 7, goals: 4, assists: 1, color: '#be185d' },
    { id: 31, name: '严铮', jersey: 50, position: 'FORWARD', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 2, appearances: 3, goals: 1, assists: 0, color: '#374151' },
    { id: 32, name: '顾言', jersey: 51, position: 'GOALKEEPER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 5, goals: 0, assists: 0, color: '#075985' },
    { id: 33, name: '邵杰', jersey: 52, position: 'DEFENDER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 8, goals: 0, assists: 1, color: '#3f6212' },
    { id: 34, name: '崔宁', jersey: 53, position: 'DEFENDER', secondary: 'MIDFIELDER', third: null, region: '苏州', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 11, goals: 1, assists: 0, color: '#831843' },
    { id: 35, name: '潘越', jersey: 54, position: 'DEFENDER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 2, appearances: 6, goals: 0, assists: 0, color: '#365314' },
    { id: 36, name: '范哲', jersey: 55, position: 'MIDFIELDER', secondary: 'FORWARD', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 13, goals: 3, assists: 5, color: '#1e3a8a' },
    { id: 37, name: '金诚', jersey: 56, position: 'MIDFIELDER', secondary: 'DEFENDER', third: null, region: '杭州', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 9, goals: 1, assists: 4, color: '#9d174d' },
    { id: 38, name: '石磊', jersey: 57, position: 'MIDFIELDER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 7, goals: 2, assists: 2, color: '#115e59' },
    { id: 39, name: '廖凡', jersey: 58, position: 'FORWARD', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 12, goals: 9, assists: 3, color: '#9a3412' },
    { id: 40, name: '谭凯', jersey: 59, position: 'FORWARD', secondary: null, third: null, region: '昆山', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 8, goals: 5, assists: 1, color: '#5b21b6' },
    { id: 41, name: '龚宇', jersey: 60, position: 'GOALKEEPER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 2, appearances: 3, goals: 0, assists: 0, color: '#0f766e' },
    { id: 42, name: '邱晨', jersey: 61, position: 'DEFENDER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 10, goals: 0, assists: 2, color: '#7c2d12' },
    { id: 43, name: '侯亮', jersey: 62, position: 'DEFENDER', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 14, goals: 1, assists: 1, color: '#14532d' },
    { id: 44, name: '戴维', jersey: 63, position: 'DEFENDER', secondary: null, third: null, region: '南通', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 9, goals: 0, assists: 0, color: '#7e22ce' },
    { id: 45, name: '秦峰', jersey: 64, position: 'MIDFIELDER', secondary: 'FORWARD', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 4, appearances: 15, goals: 4, assists: 6, color: '#b91c1c' },
    { id: 46, name: '江涛', jersey: 65, position: 'MIDFIELDER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 8, goals: 1, assists: 3, color: '#0e7490' },
    { id: 47, name: '尹航', jersey: 66, position: 'MIDFIELDER', secondary: 'DEFENDER', third: null, region: '嘉兴', type: 'PLAYER', status: 'ACTIVE', skill: 2, appearances: 5, goals: 0, assists: 2, color: '#a16207' },
    { id: 48, name: '龙飞', jersey: 67, position: 'FORWARD', secondary: 'MIDFIELDER', third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 5, appearances: 16, goals: 12, assists: 4, color: '#be123c' },
    { id: 49, name: '万鹏', jersey: 68, position: 'FORWARD', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 7, goals: 3, assists: 1, color: '#4d7c0f' },
    { id: 50, name: '宋阳', jersey: 69, position: 'GOALKEEPER', secondary: null, third: null, region: '上海', type: 'PLAYER', status: 'ACTIVE', skill: 3, appearances: 4, goals: 0, assists: 0, color: '#4338ca' },
    { id: 51, name: '黎川', jersey: 70, position: 'GOALKEEPER', secondary: null, third: null, region: '宁波', type: 'PLAYER', status: 'ACTIVE', skill: 2, appearances: 2, goals: 0, assists: 0, color: '#78716c' }
  ];

  function reg(playerId, type, status, minutesAgo) {
    return { playerId, type, status, at: new Date(now.getTime() - (minutesAgo || 0) * 60000).toISOString() };
  }

  const matches = [
    {
      id: 'm1',
      seasonMatchNo: 57,
      totalMatchNo: 200,
      title: '云河FC vs 海港联',
      type: 'OFFICIAL',
      format: '8人制',
      start: iso(3, 20, 0),
      createdAt: iso(-4, 10, 0),
      createdBy: 1,
      createdByName: '管理员',
      end: iso(3, 22, 0),
      signupDeadline: iso(2, 20, 0),
      cancelLock: iso(2, 20, 1),
      venue: '浦东足球公园 3 号场',
      opponent: '海港联',
      ourSide: 'HOME',
      competition: '城市业余联赛',
      season: '2026',
      round: 9,
      status: 'SIGNUP_OPEN',
      capacity: 10,
      guestCapacity: 1,
      waitlistCapacity: 2,
      includeGuests: true,
      score: { home: null, away: null },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 900), reg(3, 'PLAYER', 'CONFIRMED', 860),
        reg(4, 'PLAYER', 'CONFIRMED', 820), reg(5, 'PLAYER', 'CONFIRMED', 780),
        reg(6, 'PLAYER', 'CONFIRMED', 740), reg(7, 'PLAYER', 'CONFIRMED', 700),
        reg(8, 'PLAYER', 'CONFIRMED', 660), reg(9, 'PLAYER', 'CONFIRMED', 620),
        reg(10, 'PLAYER', 'CONFIRMED', 580), reg(11, 'PLAYER', 'CONFIRMED', 540),
        reg(12, 'PLAYER', 'WAITLISTED', 500), reg(13, 'PLAYER', 'CANCELLED', 460),
        reg(2, 'GUEST', 'CONFIRMED', 420), reg(18, 'GUEST', 'CANCELLED', 380)
      ],
      attendance: [],
      events: [],
      lineups: {
        MAIN: {
          formationId: '232',
          starters: { gk: 4, d1: 5, d2: 6, m1: 1, m2: 3, m3: 8, f1: 10, f2: 11 },
          bench: [7, 9]
        }
      },
      grouping: null
    },
    {
      id: 'm2',
      seasonMatchNo: 59,
      totalMatchNo: 202,
      title: '周中训练',
      type: 'TRAINING',
      format: '8人制',
      start: iso(9, 19, 30),
      createdAt: iso(2, 10, 0),
      createdBy: 1,
      createdByName: '管理员',
      end: iso(9, 21, 30),
      signupDeadline: iso(8, 20, 0),
      cancelLock: iso(8, 20, 1),
      venue: '张江体育中心',
      opponent: '',
      ourSide: null,
      competition: '',
      season: '',
      round: null,
      status: 'SIGNUP_OPEN',
      capacity: 30,
      guestCapacity: 0,
      waitlistCapacity: 2,
      includeGuests: false,
      score: { home: null, away: null },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 1200), reg(3, 'PLAYER', 'CONFIRMED', 1100),
        reg(4, 'PLAYER', 'CONFIRMED', 1000), reg(5, 'PLAYER', 'CONFIRMED', 900),
        reg(6, 'PLAYER', 'CONFIRMED', 800), reg(7, 'PLAYER', 'CONFIRMED', 700),
        reg(8, 'PLAYER', 'CONFIRMED', 600), reg(9, 'PLAYER', 'CONFIRMED', 500),
        reg(22, 'PLAYER', 'CONFIRMED', 480), reg(23, 'PLAYER', 'CONFIRMED', 460),
        reg(24, 'PLAYER', 'CONFIRMED', 440), reg(25, 'PLAYER', 'CONFIRMED', 420),
        reg(26, 'PLAYER', 'CONFIRMED', 400), reg(27, 'PLAYER', 'CONFIRMED', 380),
        reg(28, 'PLAYER', 'CONFIRMED', 360), reg(29, 'PLAYER', 'CONFIRMED', 340),
        reg(30, 'PLAYER', 'CONFIRMED', 320), reg(31, 'PLAYER', 'CONFIRMED', 300),
        reg(32, 'PLAYER', 'CONFIRMED', 280), reg(33, 'PLAYER', 'CONFIRMED', 260),
        reg(34, 'PLAYER', 'CONFIRMED', 240), reg(35, 'PLAYER', 'CONFIRMED', 220),
        reg(36, 'PLAYER', 'CONFIRMED', 200), reg(37, 'PLAYER', 'CONFIRMED', 180),
        reg(38, 'PLAYER', 'CONFIRMED', 160), reg(39, 'PLAYER', 'CONFIRMED', 140),
        reg(40, 'PLAYER', 'CONFIRMED', 120), reg(41, 'PLAYER', 'CONFIRMED', 100)
      ],
      attendance: [],
      events: [],
      lineups: {},
      // 已保存分组样例（P-286）：C 端分组只读页展示已保存结果；草稿样例可由管理端生成后验证。
      grouping: {
        A: [7, 8, 23, 25, 26, 29, 32, 33, 34, 36, 37, 38, 39, 41],
        B: [1, 3, 4, 5, 6, 9, 22, 24, 27, 28, 30, 31, 35, 40],
        captains: { A: 8, B: 4 },
        scores: {
          1: { final: 4 }, 3: { final: 4.5 }, 4: { final: 4 }, 5: { final: 4 },
          6: { final: 3 }, 7: { final: 3 }, 8: { final: 4 }, 9: { final: 3 },
          22: { final: 3 }, 23: { final: 3 }, 24: { final: 4 }, 25: { final: 2 },
          26: { final: 4 }, 27: { final: 3 }, 28: { final: 3 }, 29: { final: 4 },
          30: { final: 3 }, 31: { final: 2 }, 32: { final: 3 }, 33: { final: 3 },
          34: { final: 3 }, 35: { final: 2 }, 36: { final: 4 }, 37: { final: 3 },
          38: { final: 3 }, 39: { final: 4 }, 40: { final: 3 }, 41: { final: 2 }
        },
        rosterFingerprint: '1,3,4,5,6,7,8,9,22,23,24,25,26,27,28,29,30,31,32,33,34,35,36,37,38,39,40,41',
        generatedAt: iso(-1, 12, 0),
        savedAt: iso(-1, 12, 5),
        strategy: 0,
        warnings: [],
        snapshot: null
      }
    },
    {
      id: 'm3',
      seasonMatchNo: 56,
      totalMatchNo: 199,
      title: '云河FC vs 东岸竞技',
      type: 'OFFICIAL',
      format: '8人制',
      start: iso(-3, 20, 0),
      createdAt: iso(-10, 10, 0),
      createdBy: 1,
      createdByName: '管理员',
      end: iso(-3, 22, 0),
      signupDeadline: iso(-4, 20, 0),
      cancelLock: iso(-4, 20, 1),
      venue: '源深体育中心',
      opponent: '东岸竞技',
      ourSide: 'HOME',
      competition: '城市业余联赛',
      season: '2026',
      round: 8,
      status: 'FINISHED',
      capacity: 10,
      guestCapacity: 1,
      waitlistCapacity: 2,
      includeGuests: true,
      score: { home: 3, away: 2 },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 5000), reg(3, 'PLAYER', 'CONFIRMED', 4900),
        reg(4, 'PLAYER', 'CONFIRMED', 4800), reg(5, 'PLAYER', 'CONFIRMED', 4700),
        reg(6, 'PLAYER', 'CONFIRMED', 4600), reg(7, 'PLAYER', 'CONFIRMED', 4500),
        reg(8, 'PLAYER', 'CONFIRMED', 4400), reg(9, 'PLAYER', 'CONFIRMED', 4300),
        reg(10, 'PLAYER', 'CONFIRMED', 4200), reg(11, 'PLAYER', 'CONFIRMED', 4100),
        reg(2, 'GUEST', 'CONFIRMED', 4000)
      ],
      attendance: [
        { playerId: 1, status: 'PRESENT', source: 'SELF' }, { playerId: 3, status: 'PRESENT', source: 'SELF' },
        { playerId: 4, status: 'PRESENT', source: 'SELF' }, { playerId: 5, status: 'PRESENT', source: 'ADMIN' },
        { playerId: 6, status: 'PRESENT', source: 'SELF' }, { playerId: 7, status: 'PRESENT', source: 'SELF' },
        { playerId: 8, status: 'PRESENT', source: 'SELF' }, { playerId: 9, status: 'ABSENT', source: 'SYSTEM' },
        { playerId: 10, status: 'PRESENT', source: 'SELF' }, { playerId: 11, status: 'PRESENT', source: 'SELF' },
        { playerId: 2, status: 'PRESENT', source: 'ADMIN' }
      ],
      events: [
        { id: 'e1', type: 'GOAL', playerId: 10, assistId: 3, minute: 12, half: 'FIRST', team: 'HOME' },
        { id: 'e2', type: 'YELLOW_CARD', playerId: 5, minute: 28, half: 'FIRST', team: 'HOME' },
        { id: 'e3', type: 'GOAL', playerId: 11, minute: 44, half: 'FIRST', team: 'HOME', penalty: true },
        { id: 'e4', type: 'SUBSTITUTION', inId: 13, outId: 6, minute: 60, half: 'SECOND', team: 'HOME' },
        { id: 'e5', type: 'GOAL', playerId: 10, assistId: 7, minute: 75, half: 'SECOND', team: 'HOME' },
        { id: 'e6', type: 'OWN_GOAL', playerId: 6, minute: 82, half: 'SECOND', team: 'HOME' }
      ],
      lineups: {
        MAIN: {
          formationId: '232',
          starters: { gk: 4, d1: 5, d2: 6, m1: 1, m2: 3, m3: 8, f1: 10, f2: 11 },
          bench: [7, 9]
        }
      },
      grouping: null
    },
    {
      id: 'm4',
      seasonMatchNo: 55,
      totalMatchNo: 198,
      title: '江南联 vs 云河FC',
      type: 'OFFICIAL',
      format: '8人制',
      start: iso(-10, 20, 0),
      createdAt: iso(-17, 10, 0),
      createdBy: 1,
      createdByName: '管理员',
      end: iso(-10, 22, 0),
      signupDeadline: iso(-11, 20, 0),
      cancelLock: iso(-11, 20, 1),
      venue: '江湾体育场',
      opponent: '江南联',
      ourSide: 'AWAY',
      competition: '城市业余联赛',
      season: '2026',
      round: 7,
      status: 'FINISHED',
      capacity: 10,
      guestCapacity: 2,
      waitlistCapacity: 2,
      includeGuests: true,
      score: { home: 1, away: 1 },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 8000), reg(3, 'PLAYER', 'CONFIRMED', 7900),
        reg(4, 'PLAYER', 'CONFIRMED', 7800), reg(5, 'PLAYER', 'CONFIRMED', 7700),
        reg(6, 'PLAYER', 'CONFIRMED', 7600), reg(7, 'PLAYER', 'CONFIRMED', 7500),
        reg(8, 'PLAYER', 'CONFIRMED', 7400), reg(9, 'PLAYER', 'CONFIRMED', 7300),
        reg(10, 'PLAYER', 'CONFIRMED', 7200)
      ],
      attendance: [
        { playerId: 1, status: 'PRESENT', source: 'SELF' }, { playerId: 3, status: 'PRESENT', source: 'SELF' },
        { playerId: 4, status: 'PRESENT', source: 'SELF' }, { playerId: 5, status: 'PRESENT', source: 'SELF' },
        { playerId: 6, status: 'ABSENT', source: 'SYSTEM' }, { playerId: 7, status: 'PRESENT', source: 'SELF' },
        { playerId: 8, status: 'PRESENT', source: 'SELF' }, { playerId: 9, status: 'PRESENT', source: 'SELF' },
        { playerId: 10, status: 'PRESENT', source: 'SELF' }
      ],
      events: [{ id: 'e7', type: 'GOAL', playerId: 3, assistId: 10, minute: 36, half: 'FIRST', team: 'AWAY' }],
      lineups: {
        MAIN: {
          formationId: '322',
          starters: { gk: 4, d1: 5, d2: 6, d3: 7, m1: 1, m2: 3, f1: 10, f2: 9 },
          bench: [8, 11]
        }
      },
      grouping: null
    },
    {
      id: 'm5',
      seasonMatchNo: 60,
      totalMatchNo: 203,
      title: '云河FC vs 校友队',
      type: 'FRIENDLY',
      format: '8人制',
      start: iso(16, 15, 0),
      createdAt: iso(9, 10, 0),
      createdBy: 1,
      createdByName: '管理员',
      end: iso(16, 17, 0),
      signupDeadline: iso(15, 20, 0),
      cancelLock: iso(15, 20, 1),
      venue: '世博球场',
      opponent: '校友队',
      ourSide: 'HOME',
      competition: '',
      season: '',
      round: null,
      status: 'SIGNUP_OPEN',
      capacity: 12,
      guestCapacity: 2,
      waitlistCapacity: 2,
      includeGuests: true,
      score: { home: null, away: null },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 300), reg(3, 'PLAYER', 'CONFIRMED', 280),
        reg(4, 'PLAYER', 'CONFIRMED', 260), reg(5, 'PLAYER', 'CONFIRMED', 240),
        reg(6, 'PLAYER', 'CONFIRMED', 220), reg(8, 'PLAYER', 'CONFIRMED', 200)
      ],
      attendance: [],
      events: [],
      lineups: {},
      grouping: null
    },
    {
      id: 'm6',
      seasonMatchNo: 54,
      totalMatchNo: 197,
      title: '云河FC vs 西城FC',
      type: 'OFFICIAL',
      format: '8人制',
      start: iso(-17, 20, 0),
      createdAt: iso(-24, 10, 0),
      createdBy: 1,
      createdByName: '管理员',
      end: iso(-17, 22, 0),
      signupDeadline: iso(-18, 20, 0),
      cancelLock: iso(-18, 20, 1),
      venue: '西城体育中心',
      opponent: '西城FC',
      ourSide: 'AWAY',
      competition: '城市业余联赛',
      season: '2026',
      round: 6,
      status: 'CANCELLED',
      manualStatus: true,
      capacity: 10,
      guestCapacity: 1,
      waitlistCapacity: 2,
      includeGuests: true,
      score: { home: null, away: null },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 12000), reg(3, 'PLAYER', 'CONFIRMED', 11900),
        reg(4, 'PLAYER', 'CONFIRMED', 11800), reg(5, 'PLAYER', 'CONFIRMED', 11700),
        reg(6, 'PLAYER', 'CONFIRMED', 11600), reg(7, 'PLAYER', 'CONFIRMED', 11500),
        reg(8, 'PLAYER', 'CONFIRMED', 11400), reg(9, 'PLAYER', 'CONFIRMED', 11300)
      ],
      attendance: [],
      events: [],
      lineups: {},
      grouping: null
    },
    {
      id: 'm7',
      seasonMatchNo: 58,
      totalMatchNo: 201,
      title: '橙队VS兰队',
      type: 'INTERNAL',
      format: '8人制',
      start: iso(SATURDAY_OFFSET, 16, 0),
      createdAt: iso(SATURDAY_OFFSET - 5, 9, 0),
      createdBy: 0,
      end: iso(SATURDAY_OFFSET, 18, 0),
      signupDeadline: iso(SATURDAY_OFFSET - 1, 20, 0),
      cancelLock: iso(SATURDAY_OFFSET - 1, 20, 1),
      venue: '聚龙足球场',
      opponent: '',
      ourSide: null,
      competition: '',
      season: '2026',
      round: null,
      status: 'SIGNUP_OPEN',
      capacity: 40,
      guestCapacity: 0,
      waitlistCapacity: 2,
      includeGuests: true,
      score: { home: null, away: null },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 700), reg(3, 'PLAYER', 'CONFIRMED', 680),
        reg(4, 'PLAYER', 'CONFIRMED', 660), reg(5, 'PLAYER', 'CONFIRMED', 640),
        reg(6, 'PLAYER', 'CONFIRMED', 620), reg(7, 'PLAYER', 'CONFIRMED', 600),
        reg(8, 'PLAYER', 'CONFIRMED', 580), reg(9, 'PLAYER', 'CONFIRMED', 560),
        reg(10, 'PLAYER', 'CONFIRMED', 540), reg(11, 'PLAYER', 'CONFIRMED', 520),
        reg(12, 'PLAYER', 'CONFIRMED', 500), reg(13, 'PLAYER', 'CONFIRMED', 480),
        reg(14, 'PLAYER', 'CONFIRMED', 460), reg(15, 'PLAYER', 'CONFIRMED', 440),
        reg(22, 'PLAYER', 'CONFIRMED', 420), reg(23, 'PLAYER', 'CONFIRMED', 400),
        reg(24, 'PLAYER', 'CONFIRMED', 380), reg(25, 'PLAYER', 'CONFIRMED', 360),
        reg(26, 'PLAYER', 'CONFIRMED', 340), reg(27, 'PLAYER', 'CONFIRMED', 320),
        reg(28, 'PLAYER', 'CONFIRMED', 300), reg(29, 'PLAYER', 'CONFIRMED', 280),
        reg(30, 'PLAYER', 'CONFIRMED', 260), reg(31, 'PLAYER', 'CONFIRMED', 240),
        reg(42, 'PLAYER', 'CONFIRMED', 220), reg(43, 'PLAYER', 'CONFIRMED', 200),
        reg(44, 'PLAYER', 'CONFIRMED', 180), reg(45, 'PLAYER', 'CONFIRMED', 160),
        reg(46, 'PLAYER', 'CONFIRMED', 140), reg(47, 'PLAYER', 'CONFIRMED', 120),
        reg(48, 'PLAYER', 'CONFIRMED', 100), reg(49, 'PLAYER', 'CONFIRMED', 80),
        reg(50, 'PLAYER', 'CONFIRMED', 60), reg(51, 'PLAYER', 'CONFIRMED', 40)
      ],
      attendance: [],
      events: [],
      lineups: {},
      grouping: null
    },
    {
      id: 'm8',
      seasonMatchNo: 53,
      totalMatchNo: 196,
      title: '海风 vs 云河FC',
      type: 'OFFICIAL',
      format: '8人制',
      start: iso(-24, 20, 0),
      createdAt: iso(-31, 10, 0),
      createdBy: 1,
      createdByName: '管理员',
      end: iso(-24, 22, 0),
      signupDeadline: iso(-25, 20, 0),
      cancelLock: iso(-25, 20, 1),
      venue: '海风球场',
      opponent: '海风',
      ourSide: 'AWAY',
      competition: '城市业余联赛',
      season: '2026',
      round: 5,
      status: 'FINISHED',
      capacity: 10,
      guestCapacity: 1,
      waitlistCapacity: 2,
      includeGuests: true,
      score: { home: 4, away: 0 },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 16000), reg(3, 'PLAYER', 'CONFIRMED', 15900),
        reg(4, 'PLAYER', 'CONFIRMED', 15800), reg(5, 'PLAYER', 'CONFIRMED', 15700),
        reg(6, 'PLAYER', 'CONFIRMED', 15600), reg(7, 'PLAYER', 'CONFIRMED', 15500),
        reg(8, 'PLAYER', 'CONFIRMED', 15400), reg(9, 'PLAYER', 'CONFIRMED', 15300)
      ],
      attendance: [
        { playerId: 1, status: 'PRESENT', source: 'SELF' }, { playerId: 3, status: 'PRESENT', source: 'SELF' },
        { playerId: 4, status: 'PRESENT', source: 'SELF' }, { playerId: 5, status: 'PRESENT', source: 'SELF' },
        { playerId: 6, status: 'PRESENT', source: 'SELF' }, { playerId: 7, status: 'PRESENT', source: 'SELF' },
        { playerId: 8, status: 'PRESENT', source: 'SELF' }, { playerId: 9, status: 'PRESENT', source: 'SELF' }
      ],
      events: [],
      lineups: {},
      grouping: null
    },
    {
      id: 'm9',
      seasonMatchNo: 61,
      totalMatchNo: 204,
      title: '云河FC vs 测试联队',
      type: 'FRIENDLY',
      format: '8人制',
      start: iso(18, 20, 0),
      createdAt: iso(11, 10, 0),
      createdBy: 1,
      createdByName: '管理员',
      end: iso(18, 22, 0),
      signupDeadline: iso(17, 20, 0),
      cancelLock: iso(17, 20, 1),
      venue: '聚龙足球场',
      opponent: '测试联队',
      ourSide: 'HOME',
      competition: '',
      season: '',
      round: null,
      status: 'SIGNUP_OPEN',
      capacity: 28,
      guestCapacity: 2,
      waitlistCapacity: 2,
      includeGuests: true,
      score: { home: null, away: null },
      registrations: [
        reg(1, 'PLAYER', 'CONFIRMED', 900), reg(3, 'PLAYER', 'CONFIRMED', 880),
        reg(4, 'PLAYER', 'CONFIRMED', 860), reg(5, 'PLAYER', 'CONFIRMED', 840),
        reg(6, 'PLAYER', 'CONFIRMED', 820), reg(7, 'PLAYER', 'CONFIRMED', 800),
        reg(8, 'PLAYER', 'CONFIRMED', 780), reg(9, 'PLAYER', 'CONFIRMED', 760),
        reg(10, 'PLAYER', 'CONFIRMED', 740), reg(11, 'PLAYER', 'CONFIRMED', 720),
        reg(12, 'PLAYER', 'CONFIRMED', 700), reg(13, 'PLAYER', 'CONFIRMED', 680),
        reg(14, 'PLAYER', 'CONFIRMED', 660), reg(15, 'PLAYER', 'CONFIRMED', 640),
        reg(16, 'PLAYER', 'CONFIRMED', 620), reg(17, 'PLAYER', 'CONFIRMED', 600),
        reg(22, 'PLAYER', 'CONFIRMED', 580), reg(23, 'PLAYER', 'CONFIRMED', 560),
        reg(24, 'PLAYER', 'CONFIRMED', 540), reg(25, 'PLAYER', 'CONFIRMED', 520),
        reg(26, 'PLAYER', 'CONFIRMED', 500), reg(27, 'PLAYER', 'CONFIRMED', 480),
        reg(28, 'PLAYER', 'CONFIRMED', 460), reg(29, 'PLAYER', 'CONFIRMED', 440),
        reg(30, 'PLAYER', 'CONFIRMED', 420), reg(31, 'PLAYER', 'CONFIRMED', 400),
        reg(32, 'PLAYER', 'CONFIRMED', 380), reg(33, 'PLAYER', 'CONFIRMED', 360),
        reg(2, 'GUEST', 'CONFIRMED', 340), reg(18, 'GUEST', 'CONFIRMED', 320)
      ],
      attendance: [],
      events: [],
      lineups: {},
      grouping: null
    }
  ];

  const formations = [
    { id: '232', name: '2-3-2', slots: [
      { id: 'gk', role: 'GOALKEEPER', x: 50, y: 88 },
      { id: 'd1', role: 'DEFENDER', x: 25, y: 70 }, { id: 'd2', role: 'DEFENDER', x: 75, y: 70 },
      { id: 'm1', role: 'MIDFIELDER', x: 18, y: 50 }, { id: 'm2', role: 'MIDFIELDER', x: 50, y: 50 }, { id: 'm3', role: 'MIDFIELDER', x: 82, y: 50 },
      { id: 'f1', role: 'FORWARD', x: 35, y: 24 }, { id: 'f2', role: 'FORWARD', x: 65, y: 24 }
    ] },
    { id: '322', name: '3-2-2', slots: [
      { id: 'gk', role: 'GOALKEEPER', x: 50, y: 88 },
      { id: 'd1', role: 'DEFENDER', x: 20, y: 70 }, { id: 'd2', role: 'DEFENDER', x: 50, y: 70 }, { id: 'd3', role: 'DEFENDER', x: 80, y: 70 },
      { id: 'm1', role: 'MIDFIELDER', x: 35, y: 50 }, { id: 'm2', role: 'MIDFIELDER', x: 65, y: 50 },
      { id: 'f1', role: 'FORWARD', x: 35, y: 24 }, { id: 'f2', role: 'FORWARD', x: 65, y: 24 }
    ] },
    { id: '331', name: '3-3-1', slots: [
      { id: 'gk', role: 'GOALKEEPER', x: 50, y: 88 },
      { id: 'd1', role: 'DEFENDER', x: 20, y: 70 }, { id: 'd2', role: 'DEFENDER', x: 50, y: 70 }, { id: 'd3', role: 'DEFENDER', x: 80, y: 70 },
      { id: 'm1', role: 'MIDFIELDER', x: 20, y: 50 }, { id: 'm2', role: 'MIDFIELDER', x: 50, y: 50 }, { id: 'm3', role: 'MIDFIELDER', x: 80, y: 50 },
      { id: 'f1', role: 'FORWARD', x: 50, y: 24 }
    ] },
    { id: '223', name: '2-2-3', slots: [
      { id: 'gk', role: 'GOALKEEPER', x: 50, y: 88 },
      { id: 'd1', role: 'DEFENDER', x: 30, y: 70 }, { id: 'd2', role: 'DEFENDER', x: 70, y: 70 },
      { id: 'm1', role: 'MIDFIELDER', x: 30, y: 50 }, { id: 'm2', role: 'MIDFIELDER', x: 70, y: 50 },
      { id: 'f1', role: 'FORWARD', x: 20, y: 24 }, { id: 'f2', role: 'FORWARD', x: 50, y: 24 }, { id: 'f3', role: 'FORWARD', x: 80, y: 24 }
    ] },
    { id: '313', name: '3-1-3', slots: [
      { id: 'gk', role: 'GOALKEEPER', x: 50, y: 88 },
      { id: 'd1', role: 'DEFENDER', x: 20, y: 70 }, { id: 'd2', role: 'DEFENDER', x: 50, y: 70 }, { id: 'd3', role: 'DEFENDER', x: 80, y: 70 },
      { id: 'm1', role: 'MIDFIELDER', x: 50, y: 50 },
      { id: 'f1', role: 'FORWARD', x: 20, y: 24 }, { id: 'f2', role: 'FORWARD', x: 50, y: 24 }, { id: 'f3', role: 'FORWARD', x: 80, y: 24 }
    ] },
    { id: '412', name: '4-1-2', slots: [
      { id: 'gk', role: 'GOALKEEPER', x: 50, y: 88 },
      { id: 'd1', role: 'DEFENDER', x: 15, y: 70 }, { id: 'd2', role: 'DEFENDER', x: 38, y: 70 }, { id: 'd3', role: 'DEFENDER', x: 62, y: 70 }, { id: 'd4', role: 'DEFENDER', x: 85, y: 70 },
      { id: 'm1', role: 'MIDFIELDER', x: 50, y: 50 },
      { id: 'f1', role: 'FORWARD', x: 35, y: 24 }, { id: 'f2', role: 'FORWARD', x: 65, y: 24 }
    ] },
    { id: '421', name: '4-2-1', slots: [
      { id: 'gk', role: 'GOALKEEPER', x: 50, y: 88 },
      { id: 'd1', role: 'DEFENDER', x: 15, y: 70 }, { id: 'd2', role: 'DEFENDER', x: 38, y: 70 }, { id: 'd3', role: 'DEFENDER', x: 62, y: 70 }, { id: 'd4', role: 'DEFENDER', x: 85, y: 70 },
      { id: 'm1', role: 'MIDFIELDER', x: 35, y: 50 }, { id: 'm2', role: 'MIDFIELDER', x: 65, y: 50 },
      { id: 'f1', role: 'FORWARD', x: 50, y: 24 }
    ] },
    { id: '403', name: '4-0-3', slots: [
      { id: 'gk', role: 'GOALKEEPER', x: 50, y: 88 },
      { id: 'd1', role: 'DEFENDER', x: 15, y: 70 }, { id: 'd2', role: 'DEFENDER', x: 38, y: 70 }, { id: 'd3', role: 'DEFENDER', x: 62, y: 70 }, { id: 'd4', role: 'DEFENDER', x: 85, y: 70 },
      { id: 'f1', role: 'FORWARD', x: 20, y: 24 }, { id: 'f2', role: 'FORWARD', x: 50, y: 24 }, { id: 'f3', role: 'FORWARD', x: 80, y: 24 }
    ] }
  ];

  const permissions = [
    { code: 'match:view:any', label: '查看比赛', group: '比赛' },
    { code: 'match:create:any', label: '创建比赛', group: '比赛' },
    { code: 'match:edit:any', label: '编辑/延期/重新排期比赛', group: '比赛' },
    { code: 'match:status:any', label: '变更比赛状态/删除比赛', group: '比赛' },
    { code: 'registration:create:own', label: '报名', group: '报名' },
    { code: 'registration:remove:any', label: '移除报名', group: '报名' },
    { code: 'attendance:checkin:own', label: '自助签到', group: '考勤' },
    { code: 'attendance:view:any', label: '查看全队考勤', group: '考勤' },
    { code: 'attendance:mark:any', label: '标记考勤', group: '考勤' },
    { code: 'event:create:own', label: '录入自己的事件', group: '事件' },
    { code: 'event:edit:own', label: '修改自己的事件', group: '事件' },
    { code: 'event:edit:any', label: '修改任意事件', group: '事件' },
    { code: 'event:delete:any', label: '删除事件', group: '事件' },
    { code: 'lineup:view:any', label: '查看阵容', group: '阵容/分组' },
    { code: 'lineup:edit:any', label: '编辑阵容', group: '阵容/分组' },
    { code: 'grouping:view:any', label: '查看分组', group: '阵容/分组' },
    { code: 'grouping:generate:any', label: '生成分组', group: '阵容/分组' },
    { code: 'player:edit:own', label: '编辑自己的资料', group: '球员/权限' },
    { code: 'player:edit:any', label: '编辑任意球员', group: '球员/权限' },
    { code: 'player:view:any', label: '查看管理端球员', group: '球员/权限' },
    { code: 'user:approve:any', label: '审核用户', group: '球员/权限' },
    { code: 'role:view:any', label: '查看角色', group: '球员/权限' },
    { code: 'role:manage:any', label: '管理角色与权限', group: '球员/权限' },
    { code: 'audit:view:any', label: '查看操作日志', group: '球员/权限' },
    { code: 'settings:view:any', label: '查看系统设置', group: '球员/权限' },
    { code: 'settings:manage:any', label: '管理系统设置', group: '球员/权限' },
    { code: 'invite:create:match', label: '创建比赛邀请', group: '邀请' },
    { code: 'invite:manage:any', label: '管理邀请', group: '邀请' },
    { code: 'activity:signup:own', label: '报名/取消本人活动报名', group: '活动' },
    { code: 'activity:view:any', label: '查看活动报名名单', group: '活动' },
    { code: 'activity:manage:any', label: '管理活动（含删除）', group: '活动' },
    { code: 'ledger:view:any', label: '查看账本', group: '账本' },
    { code: 'ledger:manage:any', label: '维护账本', group: '账本' },
    { code: 'content:view:any', label: '浏览动态与相册', group: '动态与相册' },
    { code: 'content:create:own', label: '发布动态/上传照片/点赞', group: '动态与相册' },
    { code: 'content:delete:any', label: '删除任意内容', group: '动态与相册' },
    { code: 'content:manage:any', label: '管理相册', group: '动态与相册' },
    { code: 'vote:view:any', label: '浏览投票/投票·改票·撤票', group: '投票' },
    { code: 'vote:create:any', label: '发起投票/修文字/传选项图', group: '投票' },
    { code: 'vote:manage:any', label: '管理投票（改截止/取消/删除/实名明细）', group: '投票' },
    { code: 'sponsor:manage:any', label: '管理赞助商（创建/编辑/删除/排序/Logo）', group: '赞助' },
    { code: 'fixedgroup:view:any', label: '浏览季度固定小组公示与组对历史', group: '固定小组' },
    { code: 'fixedgroup:manage:any', label: '管理季度固定小组（生成/调整/公示/互换）', group: '固定小组' },
    { code: 'message:manage:any', label: '管理公共消息（创建/编辑/发布/下架/删除）', group: '消息中心' },
    { code: 'dashboard:view:any', label: '浏览球队看板', group: '球队看板' },
    { code: 'job:manage:any', label: '管理定时任务（cron/启停）', group: '定时任务' },
    { code: 'stats:manage:any', label: '管理历史排行榜数据', group: '历史排行榜' }
  ];

  const guestPermissions = ['player:edit:own', 'registration:create:own', 'attendance:checkin:own', 'attendance:view:any', 'lineup:view:any', 'grouping:view:any'];
  const playerPermissions = guestPermissions.concat(['event:create:own', 'event:edit:own', 'event:edit:any', 'event:delete:any', 'lineup:edit:any', 'invite:create:match', 'activity:signup:own', 'activity:view:any', 'ledger:view:any', 'content:view:any', 'content:create:own', 'vote:view:any', 'fixedgroup:view:any', 'dashboard:view:any']);

  const roles = [
    { code: 'GUEST', name: '外挂球员', isDefault: true, permissions: guestPermissions },
    { code: 'PLAYER', name: '正式球员', isDefault: true, permissions: playerPermissions },
    { code: 'ADMIN', name: '管理员', isDefault: true, permissions: permissions.map((p) => p.code) },
    { code: 'COACH', name: '教练', isDefault: false, permissions: ['match:view:any', 'lineup:view:any', 'grouping:view:any'] }
  ];

  const notifications = [
    { id: 'n1', userId: 3, title: '报名成功', body: '你已成功报名「云河FC vs 海港联」，赛前 2 小时可签到。', at: iso(-1, 10, 30), read: false },
    { id: 'n2', userId: 3, title: '比赛提醒', body: '「云河FC vs 海港联」还有 3 天开赛，请留意集合信息。', at: iso(0, 8, 0), read: false },
    { id: 'n3', userId: 2, title: '报名成功', body: '你已成功报名「云河FC vs 海港联」。', at: iso(0, 9, 15), read: false },
    { id: 'n4', userId: 1, title: '待审核用户', body: '有 1 位新用户等待审核。', at: iso(0, 7, 30), read: false },
    { id: 'n5', userId: 1, title: '角色变更', body: '教练角色已更新权限。', at: iso(-1, 18, 20), read: true }
  ];

  const audit = [
    { id: 'a2', actor: '管理员', action: '调整角色权限', target: 'COACH', at: iso(-1, 18, 10), operateAt: iso(-1, 18, 10) },
    { id: 'a1', actor: '管理员', action: '创建比赛', target: '云河FC vs 海港联', at: iso(-1, 16, 20), operateAt: iso(-1, 16, 20) },
    { id: 'a3', actor: '管理员', action: '标记考勤', target: '云河FC vs 东岸竞技', at: iso(-3, 22, 40), operateAt: iso(-3, 22, 40) },
    { id: 'a4', actor: '陈子昂', action: '录入事件', target: '云河FC vs 东岸竞技', at: iso(-3, 21, 10), operateAt: iso(-3, 21, 10) }
  ];

  const customFormations = [];

  // P-187 赞助墙演示数据：三级固定，组内按 sortOrder 升序；Logo 以文字占位演示。
  const sponsors = [
    { id: 1, name: '云河体育', tier: 0, logoText: '云河体育', logoColor: '#0f766e', description: '长期支持球队装备与训练保障，陪伴云河FC征战每一个赛季。', sortOrder: 0, createdBy: '管理员', createdAt: '2026-11-01 10:00' },
    { id: 2, name: '海港建设', tier: 1, logoText: '海港建设', logoColor: '#1d4ed8', description: '主场围栏与赛事物资支持。', sortOrder: 0, createdBy: '管理员', createdAt: '2026-11-01 10:05' },
    { id: 3, name: '城北联', tier: 1, logoText: '城北联', logoColor: '#b45309', description: '', sortOrder: 1, createdBy: '管理员', createdAt: '2026-11-02 09:30' },
    { id: 4, name: '老街咖啡', tier: 2, logoText: '老街咖啡', logoColor: '#7c3aed', description: '', sortOrder: 0, createdBy: '管理员', createdAt: '2026-11-03 14:20' },
    { id: 5, name: '星河影像', tier: 2, logoText: '星河影像', logoColor: '#be123c', description: '比赛跟拍与精彩集锦。', sortOrder: 1, createdBy: '管理员', createdAt: '2026-11-03 14:25' }
  ];

  // P-224 公共消息演示数据：2101/2102 已发布（公告条按发布时间倒序），2103 草稿、2104 已下架。
  const statsImports = [
    { id: 1, playerId: 1, season: 'HIST', source: 'legacy_leaderboard_2024_2026', legacyPlayerId: '15', appearances: 91, goals: 305, assists: 101, importedAt: '2026-12-15 14:30', createdBy: null, createdByName: null, createdAt: '2026-12-15 14:30', updatedAt: '2026-12-15 14:30' },
    { id: 2, playerId: 3, season: '2026', source: 'legacy_leaderboard_2024_2026', legacyPlayerId: '6', appearances: 32, goals: 3, assists: 10, importedAt: '2026-12-15 14:30', createdBy: null, createdByName: null, createdAt: '2026-12-15 14:30', updatedAt: '2026-12-15 14:30' },
    { id: 3, playerId: 4, season: 'HIST', source: 'legacy_leaderboard_2024_2026', legacyPlayerId: '11', appearances: 51, goals: 5, assists: 12, importedAt: '2026-12-15 14:30', createdBy: null, createdByName: null, createdAt: '2026-12-15 14:30', updatedAt: '2026-12-15 14:30' }
  ];

  // 首页最近动态与 C14 动态/相册演示数据（共用）：相册只存一份，动态按 albumId 引用。
  const albums = [
    {
      id: 1,
      title: '2026 秋季联赛 · 第 12 场',
      matchId: 12,
      activityId: null,
      createdBy: '队长',
      createdAt: '2026-11-20 21:30',
      photos: [
        { id: 101, label: '赛前热身', uploadedBy: '队长', url: "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='80' height='60'%3E%3Crect width='80' height='60' fill='%230f7a4d'/%3E%3C/svg%3E" },
        { id: 102, label: '首发合影', uploadedBy: '张伟', url: '' },
        { id: 103, label: '下半场远射', uploadedBy: '李强', url: '' }
      ]
    },
    {
      id: 2,
      title: '2026 年度年会',
      matchId: null,
      activityId: 2,
      createdBy: '队务',
      createdAt: '2026-11-18 20:00',
      photos: [
        { id: 201, label: '宴会厅', uploadedBy: '队务', url: '' },
        { id: 202, label: '抽奖环节', uploadedBy: '王磊', url: '' }
      ]
    },
    {
      id: 3,
      title: '球队日常',
      matchId: null,
      activityId: null,
      createdBy: '张伟',
      createdAt: '2026-11-12 19:40',
      photos: [{ id: 301, label: '训练场', uploadedBy: '张伟', url: '' }]
    }
  ];
  const posts = [
    { id: 1, author: '张伟', content: '今天这场太爽了，下半场那脚远射值得回看十遍。', albumId: 1, likes: 6, createdAt: '2026-11-20 22:10' },
    { id: 2, author: '李强', content: '下周三加练，能来的接龙。', albumId: null, likes: 3, createdAt: '2026-11-21 09:05' },
    { id: 3, author: '王磊', content: '新队服到货了，尺码登记表发在群里，大家周末前确认一下。', albumId: null, likes: 4, createdAt: '2026-11-22 18:30' },
    { id: 4, author: '陈子昂', content: '年度聚餐照片已上传相册，没来的队友可以云吃一顿。', albumId: 2, likes: 8, createdAt: '2026-11-23 20:15' },
    { id: 5, author: '队务', content: '本周六场地正常，雨天备选方案另行通知。', albumId: null, likes: 2, createdAt: '2026-11-24 12:00' },
    { id: 6, author: '张伟', content: '训练场灯光修好了，晚上加练可以到场地跑圈。', albumId: 3, likes: 5, createdAt: '2026-11-25 19:20' }
  ];

  const messages = [
    { id: 2101, title: '本周六比赛改到周日 14:00', content: '因场地原因，本周六队内赛调整到周日 14:00，请留意报名截止时间。', status: 1, publishedAt: '2026-12-13 10:00', createdBy: 1, createdByName: '管理员', createdAt: '2026-12-12 20:00', updatedAt: '2026-12-13 10:00' },
    { id: 2102, title: '队服订购截止本周五', content: '新赛季队服订购本周五 20:00 截止，需要订购的队友请在群内接龙。', status: 1, publishedAt: '2026-12-12 18:00', createdBy: 1, createdByName: '管理员', createdAt: '2026-12-12 09:00', updatedAt: '2026-12-12 18:00' },
    { id: 2103, title: '草稿：年度总结会', content: '年度总结会时间待定。', status: 0, publishedAt: null, createdBy: 1, createdByName: '管理员', createdAt: '2026-12-11 16:00', updatedAt: '2026-12-11 16:00' },
    { id: 2104, title: '已下架示例', content: '该消息已下架，不应出现在全站公告条。', status: 2, publishedAt: '2026-12-10 10:00', createdBy: 1, createdByName: '管理员', createdAt: '2026-12-10 09:00', updatedAt: '2026-12-11 09:00' }
  ];

  const settings = {
    maxPlayers: 30,
    maxGuests: 4,
    maxWaitlist: 2,
    autoCreateMatch: true,
    autoGrouping: true,
    autoCreateMatchTitle: '橙队VS兰队',
    autoCreateMatchVenue: '聚龙足球场',
    autoCreateMatchHomeTeam: '橙队',
    autoCreateMatchAwayTeam: '兰队',
    autoCreateMatchFormat: '8人制',
    autoCreateMatchType: 1,
    autoCreateMatchIncludeGuests: true,
    autoCreateMatchScoreHome: 0,
    autoCreateMatchScoreAway: 0,
    signupDeadlineTime: '20:00',
    cancelLockTime: '20:01',
    miniprogramMinVersion: '',
    dashboardCharts: {
      members: true,
      positions: true,
      goals: true,
      monthlyGoals: true,
      registrations: true,
      regions: true,
      ledger: true
    },
    homeMenus: {
      activities: true,
      ledger: true,
      posts: true,
      sponsors: true,
      votes: true,
      dashboard: true,
      leaderboards: true,
      cooperation: true,
      fixedGroups: true,
      groupingRules: true
    }
  };

  // 球队页赛季筛选演示：2025 赛季用一组与当前赛季不同的出场/进球/助攻。
  const teamSeasons = ['2025'];
  const teamSeasonStats = {
    '2025': {
      4: { appearances: 2, goals: 0, assists: 0 },
      10: { appearances: 3, goals: 1, assists: 0 },
      15: { appearances: 15, goals: 7, assists: 1 },
      22: { appearances: 12, goals: 0, assists: 0 },
      26: { appearances: 8, goals: 2, assists: 3 },
      29: { appearances: 5, goals: 4, assists: 1 }
    }
  };

  // P-191 季度固定小组演示数据：只取正式 ACTIVE 球员；用合成的出勤/胜率快照按
  // 季度出场数→出勤率→星级→胜率→进球助攻排序，前 N=min(32, floor(人数/4)*4) 名蛇形分入固定组，其余进机动池。
  const fixedEligible = players.filter((player) => player.type === 'PLAYER' && player.status === 'ACTIVE');
  function fixedStat(player) {
    const total = 8 + (player.appearances % 5);
    const present = Math.min(total, Math.round(total * (0.55 + (player.appearances % 9) / 20)));
    return {
      playerId: player.id,
      attendancePresent: present,
      attendanceTotal: total,
      attendanceRate: Number((present / total).toFixed(4)),
      star: Number(player.skill),
      winRate: Number((0.35 + (player.goals % 6) / 20).toFixed(4)),
      goals: player.goals,
      assists: player.assists
    };
  }
  const fixedRanked = fixedEligible.map((player) => ({ player, stat: fixedStat(player) }))
    .sort((a, b) => b.stat.attendancePresent - a.stat.attendancePresent
      || b.stat.attendanceRate - a.stat.attendanceRate
      || b.stat.star - a.stat.star
      || b.stat.winRate - a.stat.winRate
      || (b.stat.goals + b.stat.assists) - (a.stat.goals + a.stat.assists)
      || a.player.id - b.player.id)
    .map((item, index) => ({ ...item.stat, rankNo: index + 1, player: item.player }));
  const fixedN = Math.min(32, Math.floor(fixedRanked.length / 4) * 4);
  const fixedGroupCount = Math.floor(fixedN / 4);
  const fixedGroupNames = ['一', '二', '三', '四', '五', '六', '七', '八'];
  const fixedGroups = Array.from({ length: fixedGroupCount }, (_, index) => ({
    groupNo: index + 1,
    name: fixedGroupNames[index] + '组',
    memberIds: []
  }));
  fixedRanked.slice(0, fixedN).forEach((member, index) => {
    const round = Math.floor(index / fixedGroupCount);
    const slot = index % fixedGroupCount;
    const target = round % 2 === 0 ? slot : fixedGroupCount - 1 - slot;
    fixedGroups[target].memberIds.push(member.playerId);
  });
  // 演示周期快照补齐三级位置，用于演示完整位置展示；P-283 后二级/三级位置选填，真实数据以球员资料为准（P-186）。
  function completedPositions(position, secondary, third) {
    const order = ['GOALKEEPER', 'DEFENDER', 'MIDFIELDER', 'FORWARD'];
    const second = secondary && secondary !== position
      ? secondary : order.find((code) => code !== position);
    const validThird = third && third !== position && third !== second
      ? third : order.find((code) => code !== position && code !== second);
    return [second, validThird];
  }
  const fixedPositionLabels = {
    GOALKEEPER: '门将', DEFENDER: '后卫', MIDFIELDER: '中场', FORWARD: '前锋'
  };
  function fixedMemberView(member) {
    const [secondary, third] = completedPositions(
      member.player.position, member.player.secondary, member.player.third);
    return {
      playerId: member.player.id,
      name: member.player.name,
      jersey: member.player.jersey,
      position: member.player.position,
      positionLabel: fixedPositionLabels[member.player.position] || null,
      secondaryPosition: secondary,
      thirdPosition: third,
      rankNo: member.rankNo,
      attendancePresent: member.attendancePresent,
      attendanceTotal: member.attendanceTotal,
      attendanceRate: member.attendanceRate,
      star: member.star,
      winRate: member.winRate,
      goals: member.goals,
      assists: member.assists,
      fillCount: Number(member.fillCount || 0)
    };
  }
  const fixedGroupCycles = [{
    id: 1,
    quarter: '2027Q1',
    status: 1,
    statusLabel: 'PUBLISHED',
    statsWindow: { start: '2026-10-01', end: '2026-12-15' },
    generatedBy: 1,
    generatedByName: '管理员',
    generatedAt: '2026-12-15 00:00',
    publishedAt: '2026-12-15 09:30',
    seed: 20261215,
    rosterFingerprint: 'demo-fixed-group',
    warnings: [],
    groups: fixedGroups.map((group) => ({
      id: group.groupNo,
      groupNo: group.groupNo,
      name: group.name,
      members: group.memberIds
        .map((id) => fixedRanked.find((member) => member.playerId === id))
        .filter(Boolean)
        .map(fixedMemberView)
    })),
    pool: fixedRanked.slice(fixedN).map(fixedMemberView)
  }];
  // FGR-08 组对历史演示（独立于 FGR-01/03 周期对象）。
  const fixedGroupPairings = [
    { cycleId: 1, matchId: 101, matchTitle: '联赛第 12 轮', startAt: '2026-11-08 20:00', sideA: [1, 5], sideB: [2, 6] },
    { cycleId: 1, matchId: 102, matchTitle: '训练赛', startAt: '2026-11-22 19:30', sideA: [1, 2], sideB: [3, 4] }
  ];

  // P-210 球队看板演示数据：位置/地区由 dashboard.js 从正式 ACTIVE 球员现算，这里只补赛季/月度进球助攻、月度账本与近 12 场报名。
  const dashboardMonths = Array.from({ length: 12 }, (_, index) => {
    const d = new Date(now.getFullYear(), now.getMonth() - 11 + index, 1);
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
  });
  const dashboardSeasonGoalsAssists = [
    { season: String(now.getFullYear() - 1), goals: 38, assists: 27 },
    { season: String(now.getFullYear()), goals: 52, assists: 41 }
  ];
  const dashboardMonthlyGoals = [0, 3, 5, 2, 4, 6, 1, 3, 5, 4, 2, 7];
  const dashboardMonthlyAssists = [0, 2, 3, 1, 3, 5, 1, 2, 4, 3, 1, 6];
  const dashboardMonthlyGoalsAssists = dashboardMonths.map((month, index) => ({
    month,
    goals: dashboardMonthlyGoals[index],
    assists: dashboardMonthlyAssists[index]
  }));
  const dashboardIncome = [0, 1800, 0, 0, 2400, 0, 0, 1600, 0, 0, 2200, 1200];
  const dashboardExpense = [800, 0, 1400, 950, 0, 1100, 600, 0, 1300, 700, 0, 800];
  const dashboardMonthlyLedger = dashboardMonths.map((month, index) => ({
    month,
    income: dashboardIncome[index],
    expense: dashboardExpense[index]
  }));
  const dashboardMatchRegistrations = matches
    .slice()
    .sort((a, b) => new Date(b.start) - new Date(a.start))
    .slice(0, 12)
    .reverse()
    .map((match, index) => ({
      matchId: match.id,
      title: match.title,
      startAt: match.start,
      season: match.season || String(new Date(match.start).getFullYear()),
      seasonMatchNo: match.seasonMatchNo || index + 1,
      formalCount: 8 + (index % 6),
      guestCount: index % 3
    }));

  // P-242 相互配合（助攻）演示数据：来源为历史统计截图（14 名球员、行/列总计 223）。
  const cooperationPlayers = [
    { jersey: 3, name: '梅方' },
    { jersey: 5, name: '张琳芃' },
    { jersey: 6, name: '冯潇霆' },
    { jersey: 10, name: '郑智' },
    { jersey: 19, name: '曾诚' },
    { jersey: 25, name: '邹正' },
    { jersey: 29, name: '郜林' },
    { jersey: 9, name: '保利尼奥' },
    { jersey: 11, name: '高拉特' },
    { jersey: 33, name: '钟义浩' },
    { jersey: 24, name: '塔利斯卡' },
    { jersey: 16, name: '黄博文' },
    { jersey: 23, name: '邓涵文' },
    { jersey: 17, name: '杨立瑜' }
  ];
  const cooperationCells = [
    [3, 5, 4], [3, 6, 3], [3, 10, 1], [3, 19, 4], [3, 25, 1], [3, 9, 3], [3, 24, 3],
    [5, 3, 4], [5, 19, 1], [5, 29, 1], [5, 9, 2], [5, 33, 1], [5, 24, 3],
    [6, 3, 4], [6, 10, 1], [6, 19, 5], [6, 25, 5], [6, 9, 1], [6, 24, 2], [6, 16, 1], [6, 23, 3],
    [10, 5, 1], [10, 19, 1], [10, 29, 1], [10, 9, 6], [10, 11, 1], [10, 33, 1], [10, 24, 3], [10, 16, 1], [10, 23, 2], [10, 17, 1],
    [19, 3, 1], [19, 6, 2], [19, 29, 1], [19, 9, 1], [19, 23, 2],
    [25, 6, 4], [25, 19, 1], [25, 29, 5], [25, 9, 3], [25, 11, 5], [25, 33, 1], [25, 24, 2],
    [29, 5, 1], [29, 6, 1], [29, 10, 1], [29, 25, 6], [29, 9, 4], [29, 11, 3], [29, 33, 1], [29, 24, 4], [29, 23, 2],
    [9, 3, 1], [9, 5, 1], [9, 6, 3], [9, 10, 3], [9, 19, 1], [9, 25, 4], [9, 29, 4], [9, 11, 5], [9, 33, 1], [9, 24, 5], [9, 23, 1],
    [11, 5, 1], [11, 10, 1], [11, 25, 5], [11, 29, 2], [11, 9, 3], [11, 33, 2], [11, 24, 5], [11, 23, 2],
    [33, 5, 3], [33, 10, 1], [33, 29, 2], [33, 9, 1],
    [24, 3, 3], [24, 5, 1], [24, 29, 4], [24, 9, 1], [24, 11, 8], [24, 33, 2], [24, 16, 1], [24, 23, 1],
    [16, 5, 1], [16, 25, 1], [16, 9, 1], [16, 11, 2], [16, 24, 2], [16, 23, 1],
    [23, 6, 2], [23, 10, 2], [23, 19, 3], [23, 29, 1], [23, 9, 1], [23, 24, 1], [23, 17, 2],
    [17, 6, 1], [17, 9, 1], [17, 23, 1]
  ];

  window.YHFC_DATA = {
    // 新建阵容的默认阵型。
    defaultFormationId: '313',
    players,
    cooperationPlayers,
    cooperationCells,
    // 外挂相关事件 [fromJersey|null, toJersey|null, count]：不计入矩阵，仅计入对应正式球员行列总计与外挂提示。
    cooperationGuestCells: [],
    matches,
    teamSeasons,
    fixedGroupCycles,
    fixedGroupPairings,
    teamSeasonStats,
    dashboardMonths,
    dashboardSeasonGoalsAssists,
    dashboardMonthlyGoalsAssists,
    dashboardMonthlyLedger,
    dashboardMatchRegistrations,
    formations,
    permissions,
    roles,
    notifications,
    audit,
    customFormations,
    sponsors,
    albums,
    posts,
    messages,
    statsImports,
    settings,
    demoUsers: [
      { id: 0, label: '未登录访客', role: 'VISITOR', name: '访客' },
      { id: 21, label: '待审核用户', role: 'PENDING', name: '待审核球员' },
      { id: 2, label: '外挂球员', role: 'GUEST', name: '林外援' },
      { id: 3, label: '正式球员', role: 'PLAYER', name: '陈子昂' },
      { id: 1, label: '管理员', role: 'ADMIN', name: '管理员' }
    ]
  };
})();
