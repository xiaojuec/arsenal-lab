/* ==========================================================================
   ARSENAL LAB · 前端逻辑
   纯原生 JS，无构建步骤。数据全部来自后端接口：
     GET  /api/catalog          目录
     POST /api/build/evaluate   评估方案
     POST /api/build/options    某槽位的候选配件
     GET  /api/build/random     随机生成方案
   ========================================================================== */

(function () {
  'use strict';

  // ---------------------------------------------------------------- 常量表

  /** 每个槽位在蓝图 SVG 上的锚点与标签位置（viewBox 760x300）。 */
  const SLOT_LAYOUT = {
    stock:     { x: 140, y: 146, lx: 140, ly: 100 },
    optic:     { x: 310, y: 102, lx: 310, ly: 74 },
    handguard: { x: 500, y: 145, lx: 505, ly: 92 },
    barrel:    { x: 610, y: 144, lx: 615, ly: 108 },
    muzzle:    { x: 692, y: 142, lx: 700, ly: 108 },
    grip:      { x: 485, y: 190, lx: 540, ly: 228 },
    tactical:  { x: 445, y: 176, lx: 412, ly: 226 },
    magazine:  { x: 346, y: 210, lx: 346, ly: 268 }
  };

  /** 蓝图上的部件 -> 槽位。 */
  const PART_OF_SLOT = {
    stock: 'part-stock', magazine: 'part-magazine', grip: 'part-grip', optic: 'part-optic',
    handguard: 'part-handguard', barrel: 'part-barrel', muzzle: 'part-muzzle', tactical: 'part-tactical'
  };

  /** 属性条的可视化上限（纯展示用，不属于玩法数值）。 */
  const STAT_VIZ_MAX = {
    damage: 150, fireRate: 1200, recoilV: 150, recoilH: 100, ergonomics: 100,
    accuracy: 4, range: 800, muzzleVelocity: 1100, magazine: 110,
    reload: 4, loudness: 800, weight: 6
  };

  const $ = (sel) => document.querySelector(sel);

  // ---------------------------------------------------------------- 状态

  const state = {
    catalog: null,
    attribMeta: {},
    attMap: {},
    weaponId: null,
    weapon: null,
    build: {},            // slotId -> attachmentId
    selectedSlot: null,
    evaluation: null,
    options: null,        // { slotId, options: [...] }
    expandedStat: null
  };

  // ---------------------------------------------------------------- 工具

  function fmt(v, d) {
    return Number(v).toFixed(d);
  }

  function signed(v, d) {
    if (Math.abs(v) < 1e-9) return '0';
    return (v > 0 ? '+' : '') + Number(v).toFixed(d);
  }

  function esc(s) {
    return String(s == null ? '' : s)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function money(n) {
    return '¥' + Number(n).toLocaleString('zh-CN');
  }

  function slotUnlocked(slot) {
    if (!slot.gate) return true;
    const dep = state.attMap[state.build[slot.gate.slotId]];
    return !!dep && dep.tags.indexOf(slot.gate.requiredTag) >= 0;
  }

  /** 修改器带来的方向：1=增益，-1=减益，0=中性。 */
  function modGoodness(mod, baseValue) {
    const meta = state.attribMeta[mod.attr];
    let delta;
    switch (mod.op) {
      case 'ADD': delta = mod.value; break;
      case 'PCT_ADD': delta = baseValue * mod.value / 100; break;
      case 'PCT_MUL': delta = baseValue * (mod.value - 1); break;
      case 'SET': delta = mod.value - baseValue; break;
      default: delta = 0;
    }
    if (Math.abs(delta) < 1e-9) return 0;
    return (delta > 0) === meta.higherIsBetter ? 1 : -1;
  }

  function modChip(mod, baseValue) {
    const meta = state.attribMeta[mod.attr];
    const g = modGoodness(mod, baseValue);
    let text;
    switch (mod.op) {
      case 'ADD': text = meta.name + ' ' + signed(mod.value, meta.decimals); break;
      case 'PCT_ADD': text = meta.name + ' ' + signed(mod.value, 0) + '%'; break;
      case 'PCT_MUL': text = meta.name + ' ×' + Number(mod.value).toFixed(2); break;
      case 'SET': text = meta.name + ' = ' + Number(mod.value).toFixed(0); break;
      default: text = meta.name;
    }
    const cls = g > 0 ? 'good' : g < 0 ? 'bad' : 'neutral';
    return '<span class="chip ' + cls + '">' + esc(text) + '</span>';
  }

  function modOpText(mod, meta) {
    switch (mod.op) {
      case 'ADD': return signed(mod.value, meta.decimals);
      case 'PCT_ADD': return signed(mod.value, 0) + '%';
      case 'PCT_MUL': return '×' + Number(mod.value).toFixed(2);
      case 'SET': return '= ' + Number(mod.value).toFixed(0);
      default: return '';
    }
  }

  // ---------------------------------------------------------------- 数据请求

  async function apiGet(url) {
    const res = await fetch(url);
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || ('请求失败: ' + res.status));
    return data;
  }

  async function apiPost(url, body) {
    const res = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body)
    });
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || ('请求失败: ' + res.status));
    return data;
  }

  // ---------------------------------------------------------------- 渲染

  function renderWeaponTabs() {
    const nav = $('#weaponTabs');
    nav.innerHTML = state.catalog.weapons.map((w) => {
      const active = w.id === state.weaponId ? ' active' : '';
      return '<button class="wtab' + active + '" data-weapon="' + w.id + '">' +
        '<span class="wname">' + esc(w.name) + '</span>' +
        '<span class="wmeta">' + esc(w.category) + ' · ' + esc(w.caliber) + '</span>' +
        '</button>';
    }).join('');
  }

  function renderHeader() {
    const w = state.weapon;
    $('#weaponName').innerHTML = esc(w.name) + '<span class="cat">' + esc(w.category) + '</span>';
    $('#weaponDesc').textContent = w.description || '';
    $('#weaponTags').innerHTML =
      '<span class="tag cal">' + esc(w.caliber) + '</span>' +
      '<span class="tag">整枪 ' + money(w.price) + '</span>';
  }

  function renderSlots() {
    const list = $('#slotList');
    const slots = state.weapon.slots;
    let installed = 0;

    list.innerHTML = slots.map((slot) => {
      const attId = state.build[slot.id];
      const att = attId ? state.attMap[attId] : null;
      const unlocked = slotUnlocked(slot);
      if (att) installed++;

      const cls = ['slot-item'];
      if (state.selectedSlot === slot.id) cls.push('selected');
      if (!att) cls.push('empty');
      if (!unlocked) cls.push('locked');

      const dotCls = !unlocked ? 'lock' : (att ? 'on' : '');
      const valueText = att ? att.name : (unlocked ? '未安装' : '未解锁');

      return '<button class="' + cls.join(' ') + '" data-slot="' + slot.id + '">' +
        '<span class="dot ' + dotCls + '"></span>' +
        '<span class="slot-text">' +
          '<span class="sname">' + esc(slot.name) + (slot.required ? ' · 必装' : '') + '</span>' +
          '<span class="sval">' + esc(valueText) + '</span>' +
        '</span>' +
        '<span class="sicon">›</span>' +
        '</button>';
    }).join('');

    $('#slotProgress').textContent = installed + ' / ' + slots.length;
  }

  function renderBlueprint() {
    // 部件虚实
    state.weapon.slots.forEach((slot) => {
      const el = document.getElementById(PART_OF_SLOT[slot.id]);
      if (!el) return;
      const att = state.build[slot.id] ? state.attMap[state.build[slot.id]] : null;
      el.classList.toggle('missing', !att);
      el.classList.toggle('active', !!att && state.selectedSlot === slot.id);
      el.classList.toggle('sel', !att && state.selectedSlot === slot.id);
    });

    // 热点
    const g = $('#hotspots');
    g.innerHTML = state.weapon.slots.map((slot) => {
      const pos = SLOT_LAYOUT[slot.id];
      if (!pos) return '';
      const att = state.build[slot.id] ? state.attMap[state.build[slot.id]] : null;
      const unlocked = slotUnlocked(slot);
      const cls = ['hs'];
      if (att) cls.push('installed');
      if (!unlocked) cls.push('locked');
      if (state.selectedSlot === slot.id) cls.push('selected');

      const endY = pos.ly > pos.y ? pos.ly - 13 : pos.ly + 7;
      return '<g class="' + cls.join(' ') + '" data-slot="' + slot.id + '">' +
        '<line class="hs-line" x1="' + pos.x + '" y1="' + pos.y + '" x2="' + pos.lx + '" y2="' + endY + '"/>' +
        '<circle class="hs-dot" cx="' + pos.x + '" cy="' + pos.y + '" r="5"/>' +
        '<text class="hs-label" x="' + pos.lx + '" y="' + pos.ly + '" text-anchor="middle">' + esc(slot.name) + '</text>' +
        '</g>';
    }).join('');
  }

  function renderIssues() {
    const box = $('#issues');
    const issues = state.evaluation.issues || [];
    if (!issues.length) {
      box.innerHTML = '';
      return;
    }
    box.innerHTML = issues.map((i) => (
      '<div class="issue ' + (i.severity === 'ERROR' ? 'error' : 'warning') + '">' +
        '<span class="icode">' + esc(i.code) + '</span>' +
        '<span>' + esc(i.message) + '</span>' +
      '</div>'
    )).join('');
  }

  function renderPicker() {
    const box = $('#picker');
    const slotId = state.selectedSlot;

    if (!slotId) {
      box.innerHTML = '<div class="picker-empty">从左侧槽位列表或蓝图上的标注点选择一个槽位，<br>这里会列出可以安装的配件与它们的增益 / 减益。</div>';
      return;
    }

    const slot = state.weapon.slots.find((s) => s.id === slotId);
    if (!slot) { box.innerHTML = ''; return; }

    const unlocked = slotUnlocked(slot);
    const optResult = state.options && state.options.slotId === slotId ? state.options.options : null;
    const optMap = {};
    if (optResult) optResult.forEach((o) => { optMap[o.attachmentId] = o; });

    const candidates = state.catalog.attachments.filter((a) => a.kind === slot.kind);
    const currentId = state.build[slotId];

    let hint = '';
    if (slot.gate) {
      const depSlot = state.weapon.slots.find((s) => s.id === slot.gate.slotId);
      const depName = depSlot ? depSlot.name : slot.gate.slotId;
      hint = unlocked
        ? '依赖 <b>' + esc(depName) + '</b> 提供的导轨，已解锁'
        : '需要 <b>' + esc(depName) + '</b> 提供 <b>' + esc(slot.gate.requiredTag) + '</b> 才能解锁';
    } else if (slot.required) {
      hint = '必装槽位，不能留空';
    }

    const cards = [];

    // 卸下卡片
    if (currentId && !slot.required) {
      cards.push(
        '<button class="att-card" data-att="" style="border-style:dashed">' +
          '<div class="att-top"><span class="att-name">卸下配件</span>' +
          '<span class="att-price">清空该槽位</span></div>' +
          '<div class="att-chips"><span class="chip neutral">移除当前 ' + esc(state.attMap[currentId].name) + '</span></div>' +
          '<p class="att-desc">卸下后该槽位的属性修正一并移除。</p>' +
        '</button>'
      );
    }

    candidates.forEach((a) => {
      const opt = optMap[a.id];
      const ok = opt ? opt.ok : unlocked;
      const issues = opt ? opt.issues : [];
      const equipped = currentId === a.id;

      const chips = a.mods.map((m) => modChip(m, state.weapon.base[m.attr])).join('');
      const reason = (!ok && issues.length)
        ? '<div class="att-reason">' + esc(issues[0].message) + '</div>'
        : '';

      cards.push(
        '<button class="att-card' + (equipped ? ' equipped' : '') + '" data-att="' + a.id + '"' +
          (ok ? '' : ' disabled') + '>' +
          '<div class="att-top">' +
            '<span class="att-name">' + esc(a.name) + '</span>' +
            '<span class="att-price">' + (a.price > 0 ? money(a.price) : '随枪附带') + '</span>' +
          '</div>' +
          '<div class="att-chips">' + (chips || '<span class="chip neutral">无属性修正</span>') + '</div>' +
          '<p class="att-desc">' + esc(a.description) + '</p>' +
          reason +
        '</button>'
      );
    });

    box.innerHTML =
      '<div class="picker-head">' +
        '<div><span class="picker-kicker">槽位 · ' + esc(slot.kind.toUpperCase()) + '</span>' +
        '<h3>' + esc(slot.name) + '</h3></div>' +
        '<div class="picker-hint">' + hint + '</div>' +
      '</div>' +
      '<div class="picker-grid">' + cards.join('') + '</div>';
  }

  // ---------------------------------------------------------------- 属性面板

  function buildTraceHtml(attrId) {
    const row = state.evaluation.trace.find((t) => t.attribute === attrId);
    const meta = state.attribMeta[attrId];
    const d = meta.decimals;
    if (!row) return '';

    const steps = [];
    let n = 1;

    const stepHtml = (cls, label, op, arrow, val) =>
      '<div class="tstep ' + (cls || '') + '">' +
        '<span class="tno">' + (n++) + '</span>' +
        '<span class="tlabel">' + label + '</span>' +
        '<span class="top">' + (op || '') + '</span>' +
        '<span class="tarrow">' + (arrow || '') + '</span>' +
        '<span class="tval">' + val + '</span>' +
      '</div>';

    if (row.overridden) {
      steps.push(stepHtml('', '基础值', '', '', fmt(row.base, d)));
      steps.push(stepHtml('override', '覆盖 SET（忽略其余修正）', '', '→', fmt(row.setValue, d)));
      steps.push(stepHtml('final', '钳制 / 取整', row.clamped ? '已钳制' : '', '=', fmt(row.finalValue, d)));
    } else {
      const afterAdd = row.base + row.addSum;
      const afterPct = afterAdd * (1 + row.pctAddSum / 100);
      const afterMul = afterPct * row.pctMul;

      steps.push(stepHtml('', '基础值', '', '', fmt(row.base, d)));
      steps.push(stepHtml(row.addSum === 0 ? 'skip' : '', '+ 绝对值合计', signed(row.addSum, d), '→', fmt(afterAdd, d)));
      steps.push(stepHtml(row.pctAddSum === 0 ? 'skip' : '', '× (1 + 百分比合计)', signed(row.pctAddSum, 0) + '%', '→', fmt(afterPct, d)));
      steps.push(stepHtml(row.pctMul === 1 ? 'skip' : '', '× 倍率连乘', '×' + Number(row.pctMul).toFixed(2), '→', fmt(afterMul, d)));
      steps.push(stepHtml('final', '钳制 / 取整', row.clamped ? '已钳制' : '', '=', fmt(row.finalValue, d)));
    }

    // 来源配件
    const sources = [];
    Object.keys(state.build).forEach((slotId) => {
      const att = state.attMap[state.build[slotId]];
      if (!att) return;
      att.mods.filter((m) => m.attr === attrId).forEach((m) => {
        const slot = state.weapon.slots.find((s) => s.id === slotId);
        const g = modGoodness(m, state.weapon.base[attrId]);
        const cls = g > 0 ? 'good' : g < 0 ? 'bad' : '';
        sources.push(
          '<div class="ts-row">' +
            '<span class="ts-slot">' + esc(slot ? slot.name : slotId) + '</span>' +
            '<span class="ts-name">' + esc(att.name) + '</span>' +
            '<span class="ts-op ' + cls + '">' + esc(modOpText(m, meta)) + '</span>' +
          '</div>'
        );
      });
    });

    return '<div class="trace">' +
      '<div class="trace-title">' + esc(meta.name) + ' · 计算过程</div>' +
      steps.join('') +
      '<div class="trace-sources">' +
        '<div class="ts-title">修改器来源</div>' +
        (sources.length ? sources.join('') : '<div class="ts-empty">没有配件修改该属性，数值等于裸枪基础值。</div>') +
      '</div>' +
    '</div>';
  }

  function renderScore() {
    const ev = state.evaluation;
    const score = ev.score;
    const C = 2 * Math.PI * 50;
    const dash = Math.max(0, Math.min(100, score)) / 100 * C;
    const errors = ev.issues.filter((i) => i.severity === 'ERROR').length;
    const total = state.weapon.price + ev.totalPrice;

    $('#scoreBlock').innerHTML =
      '<div class="score-block">' +
        '<div class="score-ring">' +
          '<svg viewBox="0 0 120 120">' +
            '<circle class="ring-bg" cx="60" cy="60" r="50"></circle>' +
            '<circle class="ring-fg" cx="60" cy="60" r="50" style="stroke-dasharray:' + dash + ' ' + C + '"></circle>' +
          '</svg>' +
          '<div class="score-num">' + score.toFixed(1) + '<small>/100</small></div>' +
        '</div>' +
        '<div class="score-meta">' +
          '<div class="sm-label">综合评分</div>' +
          '<div class="sm-status ' + (errors ? 'err' : 'ok') + '"><i></i>' +
            (errors ? '存在 ' + errors + ' 个装配错误' : '方案合法') + '</div>' +
          '<div class="sm-price">配件 <b>' + money(ev.totalPrice) + '</b> <span>/ 整枪 ' + money(total) + '</span></div>' +
        '</div>' +
      '</div>';
  }

  function renderDerived() {
    const d = state.evaluation.derived;
    const items = [
      { v: d.burstDps.toFixed(0), l: '爆发 DPS' },
      { v: d.sustainedDps.toFixed(0), l: '持续 DPS' },
      { v: d.recoilTotal.toFixed(1), l: '综合后坐力' }
    ];
    $('#derivedRow').innerHTML = items.map((it) =>
      '<div class="derived"><div class="d-val">' + it.v + '</div><div class="d-label">' + it.l + '</div></div>'
    ).join('');
  }

  function renderStats() {
    const ev = state.evaluation;
    const stats = ev.stats;
    const base = ev.base;

    const rows = state.catalog.attributes.map((meta) => {
      const cur = stats[meta.id];
      const baseV = base[meta.id];
      const delta = cur - baseV;
      const hasDelta = Math.abs(delta) > 1e-9;
      const good = (delta > 0) === meta.higherIsBetter;
      const vizMax = STAT_VIZ_MAX[meta.id] || Math.max(cur, baseV, 1);

      const pct = Math.max(0, Math.min(100, cur / vizMax * 100));
      const basePct = Math.max(0, Math.min(100, baseV / vizMax * 100));

      const deltaHtml = hasDelta
        ? '<span class="stat-delta ' + (good ? 'up' : 'down') + '">' + signed(delta, meta.decimals) + '</span>'
        : '';

      const open = state.expandedStat === meta.id;

      return '<div class="stat' + (open ? ' open' : '') + '" data-attr="' + meta.id + '">' +
        '<div class="stat-main">' +
          '<span class="stat-name">' + esc(meta.name) + (meta.unit ? ' <span style="color:#4d5764;font-size:10px">' + esc(meta.unit) + '</span>' : '') + '</span>' +
          deltaHtml +
          '<span class="stat-val">' + fmt(cur, meta.decimals) + '</span>' +
        '</div>' +
        '<div class="stat-bar">' +
          '<i style="width:' + pct + '%"></i>' +
          '<b style="left:' + basePct + '%"></b>' +
        '</div>' +
        (open ? buildTraceHtml(meta.id) : '') +
      '</div>';
    });

    $('#statsList').innerHTML = rows.join('');
  }

  function renderAll() {
    renderWeaponTabs();
    renderHeader();
    renderSlots();
    renderBlueprint();
    renderIssues();
    renderPicker();
    renderScore();
    renderDerived();
    renderStats();
  }

  // ---------------------------------------------------------------- 交互

  async function evaluate() {
    const data = await apiPost('/api/build/evaluate', {
      weaponId: state.weaponId,
      slots: state.build,
      autoResolve: true
    });
    state.evaluation = data;
    state.build = Object.assign({}, data.slots);

    if (data.removed && data.removed.length) {
      const names = data.removed.map((r) => {
        const att = state.attMap[r.attachmentId];
        const slot = state.weapon.slots.find((s) => s.id === r.slotId);
        return '「' + (att ? att.name : r.attachmentId) + '」';
      });
      toast('已自动卸下不兼容的配件：<b>' + esc(names.join('、')) + '</b>');
    }
  }

  async function loadOptions(slotId) {
    const data = await apiPost('/api/build/options', {
      weaponId: state.weaponId,
      slots: state.build,
      slotId: slotId
    });
    state.options = data;
  }

  async function refresh() {
    await evaluate();
    if (state.selectedSlot) {
      await loadOptions(state.selectedSlot);
    }
    renderAll();
  }

  async function selectWeapon(id) {
    state.weaponId = id;
    state.weapon = state.catalog.weapons.find((w) => w.id === id);
    state.build = Object.assign({}, state.weapon.defaultBuild);
    state.selectedSlot = null;
    state.options = null;
    state.expandedStat = null;
    await evaluate();
    renderAll();
  }

  async function selectSlot(slotId) {
    state.selectedSlot = slotId;
    state.expandedStat = null;
    await loadOptions(slotId);
    renderAll();
  }

  async function equip(attachmentId) {
    const slotId = state.selectedSlot;
    if (!slotId) return;
    if (attachmentId) {
      state.build[slotId] = attachmentId;
    } else {
      delete state.build[slotId];
    }
    await refresh();
  }

  function toggleStat(attrId) {
    state.expandedStat = state.expandedStat === attrId ? null : attrId;
    renderStats();
  }

  async function randomize() {
    try {
      const data = await apiGet('/api/build/random?weaponId=' + encodeURIComponent(state.weaponId));
      state.build = Object.assign({}, data.slots);
      await refresh();
      toast('已生成一套随机方案');
    } catch (e) {
      toast(esc(e.message));
    }
  }

  async function resetWeapon() {
    state.build = Object.assign({}, state.weapon.defaultBuild);
    await refresh();
    toast('已恢复出厂配置');
  }

  // ---------------------------------------------------------------- 事件绑定

  function bindEvents() {
    $('#weaponTabs').addEventListener('click', (e) => {
      const btn = e.target.closest('[data-weapon]');
      if (btn) selectWeapon(btn.dataset.weapon);
    });

    $('#slotList').addEventListener('click', (e) => {
      const btn = e.target.closest('[data-slot]');
      if (btn) selectSlot(btn.dataset.slot);
    });

    $('#blueprint').addEventListener('click', (e) => {
      const g = e.target.closest('.hs');
      if (g) selectSlot(g.dataset.slot);
    });

    $('#picker').addEventListener('click', (e) => {
      const card = e.target.closest('.att-card');
      if (!card || card.disabled) return;
      equip(card.dataset.att || null);
    });

    $('#statsList').addEventListener('click', (e) => {
      const row = e.target.closest('.stat');
      if (row) toggleStat(row.dataset.attr);
    });

    $('#btnRandom').addEventListener('click', randomize);
    $('#btnReset').addEventListener('click', resetWeapon);
  }

  let toastTimer = null;
  function toast(html) {
    const el = $('#toast');
    el.innerHTML = html;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('show'), 2800);
  }

  // ---------------------------------------------------------------- 启动

  async function boot() {
    try {
      const catalog = await apiGet('/api/catalog');
      state.catalog = catalog;
      catalog.attributes.forEach((a) => { state.attribMeta[a.id] = a; });
      catalog.attachments.forEach((a) => { state.attMap[a.id] = a; });

      bindEvents();

      // 支持通过 URL 参数直接进入某个状态，方便分享与调试：
      //   ?weapon=akm&build=muzzle:muzzle.akb,stock:stock.akm.heavy&slot=grip
      const params = new URLSearchParams(location.search);

      await selectWeapon(params.get('weapon') || catalog.weapons[0].id);

      const rawBuild = params.get('build');
      if (rawBuild) {
        const next = {};
        rawBuild.split(',').forEach((pair) => {
          const idx = pair.indexOf(':');
          if (idx > 0) next[pair.slice(0, idx)] = pair.slice(idx + 1);
        });
        state.build = next;
        await refresh();
      }

      const slot = params.get('slot');
      if (slot) await selectSlot(slot);

      const stat = params.get('stat');
      if (stat) {
        state.expandedStat = stat;
        renderStats();
      }
    } catch (e) {
      document.body.innerHTML =
        '<div style="padding:40px;color:#ff6b5a;font-family:sans-serif">加载失败：' + esc(e.message) + '</div>';
    }
  }

  boot();
})();
