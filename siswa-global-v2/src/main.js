import './style.css';
import '@fontsource-variable/geist';
import '@fontsource-variable/inter';
import '@fontsource/outfit/latin-400.css';
import '@fontsource/outfit/latin-600.css';
import './workspace.css';
import '@fontsource/jetbrains-mono/400.css';
import {
  createIcons, Globe as IGlobe, Users, AlarmClock, FileWarning, Settings, Moon, Sun, Bell, Search, ChevronUp, ChevronLeft, ChevronRight,
  Plus, Minus, House, Sparkles, X, Mail, Check, Copy, MapPin, GraduationCap, Send, ArrowUpRight, ChartColumn, CreditCard,
  Archive, ArchiveRestore, Trash2, UserPlus, Download, Save, History, Undo2, CircleAlert, FileUp,
} from 'lucide';
import { Globe } from './globe.js';
import * as D from './data.js';

const ICONS = { Globe: IGlobe, Users, AlarmClock, FileWarning, Settings, Moon, Sun, Bell, Search, ChevronUp, ChevronLeft, ChevronRight, Plus, Minus, House, Sparkles, X, Mail, Check, Copy, MapPin, GraduationCap, Send, ArrowUpRight, ChartColumn, CreditCard, Archive, ArchiveRestore, Trash2, UserPlus, Download, Save, History, Undo2, CircleAlert, FileUp };
const icons = () => createIcons({ icons: ICONS });
const ic = (n) => `<i data-lucide="${n}"></i>`;
import { initImport, pickFile, closeImport, isOpen as importOpen } from './import/ui.js';
const $ = (s) => document.querySelector(s);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const initials = (n) => esc(String(n ?? '').split(/\s+/).map((p) => p.replace(/^Al-/, '')[0] || '').slice(0, 2).join('').toUpperCase());
// Dates can be free text from the data file (D.dmy returns it as typed), so dates shown in HTML are always escaped.
const dmy = (s) => esc(D.dmy(s));
const URG_LABEL = { crit: 'Visa expiring', warn: 'Action needed', ok: 'On track', done: 'Complete' };
const dayTxt = (d) => (d == null ? '—' : d < 0 ? `${-d}d ago` : `${d}d`);
const place = (s) => [s.city, s.geo?.name || s.country].filter(Boolean).join(', ') || 'No country';
// Every field a change may touch: the same list as FIELDS in server/store.mjs
const EDIT_FIELDS = ['name', 'studentId', 'country', 'email', 'personalEmail', 'phone', 'visaExpiry', 'passportNumber', 'passportExpiry', 'notes',
  'studyStatus', 'renewalStatus', 'emailSent', 'emailSentDate', 'documentsReceived', 'passportReceived', 'applicationSubmitted', 'renewalComplete',
  'passportReturned', 'archived', 'onlinePayment', 'checklistPassportReceived', 'photoReceived', 'formsReceived', 'otherDocumentsReceived',
  'lastResultReceived', 'customMissingDocuments', 'gender', 'intakeSemester', 'intakeAdmission', 'programme', 'mode', 'address1', 'address2', 'city', 'state', 'postcode'];
// Editable profile fields: [field, label, kind]
const PROFILE = [['name', 'Name'], ['studentId', 'Student ID'], ['country', 'Citizenship'], ['programme', 'Programme'], ['mode', 'Mode', 'mode'],
  ['intakeSemester', 'Intake semester'], ['intakeAdmission', 'Intake admission', 'date'], ['gender', 'Gender', 'gender'],
  ['visaExpiry', 'Visa expiry', 'date'], ['passportNumber', 'Passport no.'], ['passportExpiry', 'Passport expiry', 'date'],
  ['email', 'UniKL email', 'email'], ['personalEmail', 'Personal email', 'email'], ['phone', 'Phone'],
  ['address1', 'Address 1'], ['address2', 'Address 2'], ['city', 'City'], ['postcode', 'Postcode'], ['state', 'State']];
const DATE_FIELDS = new Set(PROFILE.filter((f) => f[2] === 'date').map((f) => f[0]));

const state = {
  source: 'demo', // 'data' (Siswa Global's own file) | 'demo'
  sourceInfo: null,
  picked: new Set(), // students ticked in the list, for bulk actions
  students: D.generateStudents(),
  country: null, student: null,
  drawer: { open: false, tab: 'due', q: '', status: '', month: null },
  drawerReturn: null,
  theme: (() => { try { return localStorage.getItem('sm-theme') === 'light' ? 'light' : 'dark'; } catch { return 'dark'; } })(), statsHidden: false,
  email: null,
  cardTab: 'overview',
};
let groups = [], st = null;

// study statuses the user added (e.g. "Deferred (Medical)"); kept in this browser until Step 3 adds a real data store
const CUSTOM_KEY = 'sm-study-statuses';
let customStudy = (() => { try { const v = JSON.parse(localStorage.getItem(CUSTOM_KEY) || '[]'); return Array.isArray(v) ? v.filter((x) => typeof x === 'string').slice(0, 30) : []; } catch { return []; } })();
const studyStatuses = () => [...D.STUDY_STATUSES, ...customStudy.filter((x) => !D.STUDY_STATUSES.includes(x))];
const globe = new Globe($('#stage'));
function setTheme(v) {
  state.theme = v; document.documentElement.dataset.theme = v; globe.setTheme(v);
  try { localStorage.setItem('sm-theme', v); } catch { /* storage off: theme just isn't remembered */ }
  const b = $('#themeBtn'), label = v === 'dark' ? 'Switch to light mode' : 'Switch to dark mode';
  b.innerHTML = ic(v === 'dark' ? 'sun' : 'moon'); b.title = label; b.setAttribute('aria-label', label); icons();
  if ($('#settingsPop').classList.contains('show')) renderSettings(true);
}
const byId = (id) => state.students.find((s) => s.id === id);
const groupOf = (code) => groups.find((g) => g.code === code);

// ================================================================ refresh
function refresh({ animate = false } = {}) {
  groups = D.byCountry(state.students);
  // the open country can disappear (its last student archived or deleted): fall back to the overview
  if (state.country && !groups.some((g) => g.code === state.country)) { state.country = null; globe.focus(null); }
  st = D.stats(state.students);
  globe.setData(groups, D.HUB, { animate });
  buildLabels();
  renderTop(); renderLeft(); renderRight(); renderDrawer();
}

function renderTop() {
  $('#liveMeta').textContent = `${state.source === 'data' ? 'Your data' : 'Demo data (not saved)'} · ${st.total} students · ${st.countries} countries`;
  renderUndo();
  $('#drawerCount').textContent = st.dueToday.length;
}

// ================================================================ globe labels
let labelEls = [];
function buildLabels() {
  const box = $('#labels');
  box.innerHTML = groups.map((g) => `
    <button class="glabel u-${g.urgency}" data-action="country" data-code="${g.code}" title="${esc(g.name)}: ${g.students.length} students">
      <span class="pill"><span class="ldot"></span><b>${g.code}</b><span class="full">${esc(g.name)}</span><span class="n">${g.students.length}</span></span>
      <span class="stem"></span>
    </button>`).join('') + `
    <div class="glabel hub" data-hub><span class="pill">${ic('graduation-cap')}UniKL · Kuala Lumpur</span><span class="stem"></span></div>`;
  icons();
  labelEls = [...box.querySelectorAll('.glabel')].map((el) => ({ el, g: el.dataset.code ? groupOf(el.dataset.code) : null }));
}
/** The free area between rail, header, side panels and the drawer / peek: the globe is centred in it. */
function freeArea() {
  const W = innerWidth, H = innerHeight, gap = 12;
  const vis = (el) => el && el.offsetParent !== null && getComputedStyle(el).opacity !== '0' && !el.classList.contains('hidden');
  const leftEl = $('#left'), rightEl = $('#right');
  let x0 = $('#rail').getBoundingClientRect().right + gap, x1 = W - gap;
  if (vis(leftEl) && leftEl.firstElementChild) x0 = Math.max(x0, leftEl.getBoundingClientRect().right + gap);
  if (vis(rightEl) && rightEl.firstElementChild) x1 = Math.min(x1, rightEl.getBoundingClientRect().left - gap);
  const y0 = $('#top').getBoundingClientRect().bottom;
  let y1 = H - 86; // drawer button
  if (state.drawer.open) y1 = Math.min(y1, $('#drawerBtn').getBoundingClientRect().top - gap);
  const peek = $('#peek');
  if (peek?.classList.contains('show')) y1 = Math.min(y1, peek.getBoundingClientRect().top - gap);
  return { x: x0, y: y0, w: Math.max(0, x1 - x0), h: Math.max(0, y1 - y0) };
}
let frameNo = 0, free = null;
globe.onFrame = () => {
  if (frameNo++ % 6 === 0) { free = freeArea(); globe.setViewport(free); }
  const placed = [];
  const focus = globe.focusSet;
  // Reserve the selected label and campus first, then fit country labels into free space.
  const priority = ({ g }) => !g ? 1 : g.code === state.country ? 2 : 0;
  const ordered = labelEls.slice().sort((a, b) => priority(b) - priority(a));
  for (const { el, g } of ordered) {
    const p = g ? globe.screen(g.lat, g.lng) : globe.screen(D.HUB.lat, D.HUB.lng);
    const sel = g && state.country === g.code;
    el.classList.toggle('sel', !!sel);
    const fits = (half, height, stem) => {
      const y = p.y - stem - height / 2;
      if (free && (p.x - half < free.x || p.x + half > free.x + free.w ||
          y - height / 2 < free.y || y + height / 2 > free.y + free.h)) return false;
      if (placed.some(q => Math.abs(q.x - p.x) < half + q.half + 4 &&
          Math.abs(q.y - y) < (height + q.height) / 2 + 4)) return false;
      placed.push({ x: p.x, y, half, height });
      return true;
    };
    const full = p.vis >= .02 && fits(!g ? 98 : sel ? 118 : 47, 30, 22);
    const compact = !full && g && p.vis >= .02 && fits(28, 22, 12);
    el.hidden = !full && !compact;
    if (el.hidden) { el.style.opacity = 0; el.style.pointerEvents = 'none'; continue; }
    el.classList.toggle('compact', !!compact);
    el.classList.toggle('dim', !!(g && focus && !focus.has(g.code)));
    el.style.opacity = p.vis;
    el.style.pointerEvents = p.vis > 0.5 ? 'auto' : 'none';
    el.style.transform = `translate3d(${p.x}px, ${p.y}px, 0) translate(-50%, -100%)`;
    el.style.zIndex = sel ? 4 : g ? 2 : 3;
  }
};
globe.onPick = (code) => { if (code) selectCountry(code); };

// ================================================================ left: hero or country list
function renderLeft() {
  const left = $('#left');
  left.classList.toggle('has-country', !!state.country);
  if (state.country) {
    const g = groupOf(state.country);
    const rows = [...g.students].sort((a, b) => D.URGENCY_RANK[D.urgency(b)] - D.URGENCY_RANK[D.urgency(a)] || (D.sortDays(a.visaExpiry) - D.sortDays(b.visaExpiry)));
    left.innerHTML = `
      <div class="panel country">
        <div class="phead">
          <button class="back" data-action="close-country">${ic('chevron-left')}All countries</button>
          <h3>${esc(g.name)} <span class="code">${g.code}</span></h3>
          <div class="breakdown">
            ${['crit', 'warn', 'ok', 'done'].filter((u) => g[u]).map((u) => `<span class="chip u u-${u}"><span class="ldot"></span>${g[u]} ${URG_LABEL[u].toLowerCase()}</span>`).join('')}
          </div>
        </div>
        <div class="list">
          ${rows.map((s, i) => studentRow(s, i)).join('')}
        </div>
      </div>`;
  } else {
    const due = st.dueToday.length;
    const counts = { crit: 0, warn: 0, ok: 0, done: 0 };
    state.students.forEach((s) => { if (!s.archived) counts[D.urgency(s)]++; });
    left.innerHTML = `
      <div class="hero">
        <div class="eyebrow">${D.TODAY.toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}</div>
        <h2><b>${due}</b> ${due === 1 ? 'student needs' : 'students need'} you <span>today ${ic('sparkles')}</span></h2>
        <p class="summary"><b>${st.emailDue.length}</b>&nbsp;reminder email${st.emailDue.length === 1 ? '' : 's'} due · <b>${st.readyToStart.length}</b>&nbsp;renewal${st.readyToStart.length === 1 ? '' : 's'} ready to start · <b>${st.visaSoon.length}</b>&nbsp;visa${st.visaSoon.length === 1 ? '' : 's'} expired or within 30 days</p>
        <button class="link" data-action="open-drawer" data-v="due">Open due list ${ic('arrow-up-right')}</button>
        ${st.unplaced.length ? `<div><button class="chip u u-warn" style="margin-top:22px" data-action="open-drawer" data-v="unplaced">${ic('map-pin')}${st.unplaced.length} student(s) not on the map: country not recognised</button></div>` : ''}
        <div class="legend"><strong>Student status</strong>
          ${['crit', 'warn', 'ok', 'done'].map((u) => `<div><span class="ldot u-${u}"></span>${URG_LABEL[u]}<b>${counts[u]}</b></div>`).join('')}
        </div>
      </div>`;
  }
  icons();
}
function studentRow(s, i = 0) {
  const u = D.urgency(s), d = D.daysUntil(s.visaExpiry);
  return `<button class="srow u-${u} ${state.student === s.id ? 'sel' : ''}" data-action="student" data-id="${s.id}" style="animation-delay:${Math.min(i, 14) * 25}ms">
    <span class="ini">${initials(s.name)}</span>
    <span class="meta"><div class="nm">${esc(s.name)}</div><div class="sub">${esc(s.renewalStatus)}${s.city ? ` · ${esc(s.city)}` : ''}</div></span>
    <span class="days">${u === 'done' ? 'done' : dayTxt(d)}</span>
  </button>`;
}

// ================================================================ right: stats or student card
function renderRight() {
  const right = $('#right');
  right.classList.toggle('card-mode', !!state.student);
  right.classList.toggle('hidden', state.statsHidden && !state.student);
  if (state.student) { right.innerHTML = cardHTML(byId(state.student)); icons(); renderPeek(); return; }
  renderPeek();
  const kpi = (u, label, list, hint, tab) => `
    <button class="kpi u-${u}" data-action="open-drawer" data-v="${tab}">
      <div class="lbl">${label}</div><div class="val">${list.length}</div><div class="hint">${hint}</div>
    </button>`;
  // a chosen country shows its own numbers; otherwise everyone's
  const g = state.country && groupOf(state.country);
  const list = g ? state.students.filter((x) => x.geo?.code === g.code) : null;
  const cs = g ? D.stats(list) : st;
  const max = Math.max(1, ...cs.months.map((m) => m.count));
  const fmax = Math.max(1, ...Object.values(cs.funnel));
  const study = g ? Object.entries(list.filter((x) => !x.archived).reduce((o, x) => { const k = x.studyStatus || 'Not set'; o[k] = (o[k] || 0) + 1; return o; }, {})).sort((a, b) => b[1] - a[1]) : [];
  const smax = Math.max(1, ...study.map((x) => x[1]));
  right.innerHTML = `
    <div class="stats">
      ${g ? `<h3>${esc(g.name)} at a glance</h3>
      <div class="cstat"><div><b>${cs.total}</b><span>students</span></div><div class="u-crit"><b>${cs.dueToday.length}</b><span>due today</span></div><div class="u-ok"><b>${cs.complete.length}</b><span>complete</span></div></div>` : '<h3>Today at a glance</h3>'}
      <div class="kpis">
        ${kpi('warn', 'Emails due', cs.emailDue, `${cs.readyToStart.length} ready to start`, 'email')}
        ${kpi('crit', 'Visa ≤ 30 days', cs.visaSoon, `${cs.visaExpired.length} already expired`, 'visa')}
        ${kpi('warn', 'Missing documents', cs.missing, 'chase students', 'missing')}
        ${kpi('ok', 'Passport ≤ 6 mo', cs.passportSoon, 'remind to renew', 'passport')}
      </div>
      <div class="sec">
        <div class="sec-h"><b>Visa expiries</b><span>next 12 months</span></div>
        <div class="months">
          ${cs.months.map((m, i) => `<button class="mbar ${i === 0 ? 'now' : i < 3 ? 'near' : ''} ${state.drawer.month === m.key ? 'on' : ''}" data-action="month" data-key="${m.key}" title="${m.label} ${m.year}: ${m.count} visa(s)">
            <b>${m.count || ''}</b><i style="height:${(m.count / max) * 70}%;animation-delay:${i * 40}ms"></i>${m.label}</button>`).join('')}
        </div>
      </div>
      <div class="sec">
        <div class="sec-h"><b>Application status</b><span>${Object.values(cs.funnel).reduce((a, b) => a + b, 0)} still studying</span></div>
        <div class="funnel">
          ${D.STAGES.map((s, i) => `<div class="frow ${s === 'EMGS issue' ? 'bad' : ''}"><span>${s}</span><span class="bar"><i style="width:${(cs.funnel[s] / fmax) * 100}%;animation-delay:${i * 50}ms"></i></span><span>${cs.funnel[s]}</span></div>`).join('')}
        </div>
      </div>
      ${g ? `<div class="sec">
        <div class="sec-h"><b>Study status</b><span>${cs.total} students</span></div>
        <div class="funnel">
          ${study.map(([k, n], i) => `<div class="frow ${k === 'Quitted' ? 'bad' : ''}"><span>${esc(k)}</span><span class="bar"><i style="width:${(n / smax) * 100}%;animation-delay:${i * 50}ms"></i></span><span>${n}</span></div>`).join('')}
        </div>
      </div>` : ''}
    </div>`;
}

function ring(label, dateStr, warnDays, critDays, span) {
  const d = D.daysUntil(dateStr);
  const u = d == null ? 'done' : d <= critDays ? 'crit' : d <= warnDays ? 'warn' : 'ok';
  const C = 2 * Math.PI * 22, frac = d == null ? 0 : Math.max(0.02, Math.min(1, d / span));
  return `<div class="ring u-${u}">
    <svg width="54" height="54"><circle class="trk" cx="27" cy="27" r="22"/><circle class="val" cx="27" cy="27" r="22" stroke-dasharray="${C}" stroke-dashoffset="${C * (1 - frac)}"/></svg>
    <div><div class="lbl">${label}</div><div class="big">${d == null ? '—' : d < 0 ? `${-d}d ago` : `${d} days`}</div><div class="dt">${dmy(dateStr)}</div></div>
  </div>`;
}

function cardHTML(s) {
  const u = D.urgency(s), c = s.geo || { code: '—' };
  const main = ['Not yet', 'Waiting for documents', 'Collected', 'Submitted to EMGS', 'Done'];
  const emgs = s.renewalStatus === 'EMGS request passport' || s.renewalStatus === 'EMGS issue';
  const curIdx = emgs ? 3 : main.indexOf(s.renewalStatus);
  const missing = D.missingDocuments(s), complete = D.complete(s);
  const reminder = D.reminderDate(s);
  const rs = D.reasons(s);
  const docsDone = D.DOCS.length - missing.filter((m) => D.DOCS.some(([, l]) => l === m)).length;
  const tab = state.cardTab;
  const tabs = [['overview', 'Overview'], ['docs', `Documents ${docsDone}/${D.DOCS.length}`], ['profile', 'Profile'], ['history', 'History']];
  const body = {
    overview: `
      <div class="rings">
        ${ring('Visa expiry', s.visaExpiry, 92, 30, 365)}
        ${ring('Passport expiry', s.passportExpiry, D.PASSPORT_WARNING_DAYS, 60, 900)}
      </div>
      <div class="block">
        <div class="block-h">Application status
          <select data-change="status" aria-label="Application status">${D.STAGES.map((x) => `<option ${x === s.renewalStatus ? 'selected' : ''}>${x}</option>`).join('')}</select>
        </div>
        <div class="stepper">
          ${main.map((x, i) => `<button class="step ${i < curIdx ? 'done' : i === curIdx ? 'cur' : ''}" data-action="stage" data-v="${x}" title="Set to ${x}">
            <span class="n">${i < curIdx ? ic('check') : i + 1}</span>${x === 'Waiting for documents' ? 'Waiting docs' : x === 'Submitted to EMGS' ? 'Submitted EMGS' : x}</button>`).join('')}
        </div>
        ${curIdx === 3 ? `<div class="emgs">
          <button class="chip ${s.renewalStatus === 'EMGS request passport' ? 'u u-warn' : ''}" data-action="stage" data-v="EMGS request passport">EMGS request passport</button>
          <button class="chip ${s.renewalStatus === 'EMGS issue' ? 'u u-crit' : ''}" data-action="stage" data-v="EMGS issue">EMGS issue</button></div>` : ''}
        <div class="complete ${complete ? 'yes' : 'no'}">${ic(complete ? 'check' : 'file-warning')} Complete: <b>${complete ? 'Yes' : 'No'}</b>${complete ? ' · renewal finished' : ` · ${missing.length} item(s) missing`}</div>
      </div>
      <div class="block">
        <div class="block-h">Reminder email</div>
        <dl class="kv">
          <dt>Reminder date</dt><dd>${reminder ? dmy(D.iso(reminder)) : '—'} <span class="muted">(${D.settings.reminderMonths} months before visa)</span></dd>
          <dt>Email sent</dt><dd>${s.emailSent ? `Yes, ${dmy(s.emailSentDate)}` : '<span style="color:var(--warn)">Not yet</span>'}</dd>
        </dl>
      </div>`,
    docs: `
      <div class="block">
        <div class="checks">
          ${D.DOCS.map(([k, l]) => `<button class="check ${s[k] ? 'on' : ''}" data-action="doc" data-k="${k}" aria-pressed="${!!s[k]}"><span class="box">${ic('check')}</span><span>${l}</span>${s[k] ? '' : '<span class="tag">missing</span>'}</button>`).join('')}
          ${s.customMissingDocuments ? `<button class="check" data-action="custom-doc"><span class="box">${ic('check')}</span><span>${esc(s.customMissingDocuments)}</span><span class="tag">missing</span></button>` : ''}
        </div>
        <div class="complete ${complete ? 'yes' : 'no'}">${ic(complete ? 'check' : 'file-warning')} Complete: <b>${complete ? 'Yes' : 'No'}</b>${complete ? ' · renewal finished' : ` · ${missing.length} item(s) missing`}</div>
        <label class="ef wide" style="margin-top:10px"><span>Other missing document</span><input data-field="customMissingDocuments" value="${esc(s.customMissingDocuments)}" maxlength="300" placeholder="e.g. Medical report" autocomplete="off"></label>
        <div class="hint-line">Only <b>Complete = Yes</b> (every document received) finishes the renewal and removes the student from the reminder lists. Application status is a label.</div>
      </div>`,
    profile: `
      <div class="block">
        <div class="ef-grid">
          ${PROFILE.map(([k, l, kind]) => `<label class="ef${k === 'name' || k === 'programme' || k === 'address1' || k === 'address2' ? ' wide' : ''}"><span>${l}</span>
            <input data-field="${k}" value="${esc(s[k])}" maxlength="300" ${kind === 'email' ? 'type="email"' : ''} ${kind === 'date' ? 'placeholder="dd/mm/yyyy"' : ''} ${kind ? `list="dl-${kind}"` : ''} autocomplete="off"></label>`).join('')}
        </div>
        ${!s.geo && s.country ? '<div class="hint-line" style="color:var(--warn)">This country is not found on the map: check the spelling.</div>' : ''}
        <datalist id="dl-mode"><option>By Research</option><option>By Course work</option><option>Other</option></datalist>
        <datalist id="dl-gender"><option>Male</option><option>Female</option></datalist>
        <datalist id="dl-date"></datalist><datalist id="dl-email"></datalist>
      </div>
      <div class="block">
        <div class="block-h">Study status</div>
        <select class="inline-sel" data-change="study" aria-label="Study status">${[...new Set([...studyStatuses(), s.studyStatus])].filter(Boolean).map((x) => `<option ${x === s.studyStatus ? 'selected' : ''}>${esc(x)}</option>`).join('')}<option value="__new">+ Add new status…</option></select>
        ${state.addingStudy ? `<span class="add-row"><input data-change="study-new" maxlength="40" placeholder="e.g. Deferred (Medical)" aria-label="New study status"><button class="btn sm" data-action="study-add">Add</button><button class="btn sm" data-action="study-cancel">Cancel</button></span>` : ''}
        <button class="switch ${s.onlinePayment ? 'on' : ''}" data-action="toggle-field" data-k="onlinePayment" aria-pressed="${!!s.onlinePayment}" style="margin-top:10px">Online payment made <i class="sw"></i></button>
      </div>
      <div class="block">
        <div class="block-h">Notes</div>
        <textarea class="notes" data-change="notes" aria-label="Notes" placeholder="Add a note…" maxlength="5000">${esc(s.notes)}</textarea>
      </div>`,
    history: `
      ${(s.notesList || []).length ? `<div class="block"><div class="block-h">Notes</div><div class="timeline">${s.notesList.map((n) => `<div class="tl"><time>${esc(n.at)}</time>${esc(n.note)}</div>`).join('')}</div></div>` : ''}
      <div class="block">
        ${s.history.length ? `<div class="timeline">${s.history.map((h) => `<div class="tl"><time>${h.at ? esc(h.at) : dmy(h.date)}</time>${esc(h.text)}</div>`).join('')}</div>` : '<div class="hint-line">No changes recorded yet.</div>'}
      </div>`,
  };
  return `
  <div class="panel card u-${u}">
    <div class="phead">
      <button class="back" data-action="close-card">${ic('chevron-left')}${state.drawerReturn ? 'Back to list' : state.country ? esc(s.country) : 'Back'}</button>
      <div class="idrow">
        <span class="ini">${initials(s.name)}</span>
        <div><h3>${esc(s.name)}</h3><div class="sub mono">${esc(s.studentId) || 'No student ID'} · ${esc(c.code)}${s.city ? ` · ${esc(s.city)}` : ''}</div></div>
      </div>
      <div class="chips">
        <span class="chip u u-${u}"><span class="ldot"></span>${URG_LABEL[u]}</span>
        ${rs.map((r) => `<span class="chip u ${/Visa/.test(r) ? 'u-crit' : 'u-warn'}">${esc(r)}</span>`).join('')}
      </div>
      <div class="ctabs" role="tablist">${tabs.map(([k, l]) => `<button role="tab" aria-selected="${tab === k}" class="${tab === k ? 'on' : ''}" data-action="card-tab" data-v="${k}">${l}</button>`).join('')}</div>
    </div>
    <div class="scroll" role="tabpanel">${body[tab] || body.overview}</div>
    ${s.archived ? '<div class="ro-note">Archived: hidden from the map and the reminder lists.</div>' : ''}
    <div class="actions">
      ${s.archived ? `<button class="btn primary" data-action="unarchive" data-id="${s.id}">${ic('archive-restore')}Restore</button>` : `
      <button class="btn primary" data-action="email">${ic('mail')}Draft reminder email</button>
      <button class="btn" data-action="next-stage" ${s.renewalStatus === 'Done' ? 'disabled' : ''}>Next stage ${ic('chevron-right')}</button>`}
      ${s.archived ? '' : `<button class="iconbtn" data-action="archive" title="Archive this student" aria-label="Archive this student">${ic('archive')}</button>`}
    </div>
  </div>`;
}

// ================================================================ drawer
const TABS = [
  ['due', 'Due today', () => st.dueToday],
  ['email', 'Emails due', () => st.emailDue],
  ['visa', 'Visa ≤ 30 days', () => st.visaSoon],
  ['missing', 'Missing documents', () => st.missing],
  ['passport', 'Passport ≤ 6 months', () => st.passportSoon],
  ['unplaced', 'Not on the map', () => st.unplaced],
  ['all', 'All students', () => state.students.filter((s) => !s.archived)],
  ['archived', 'Archived', () => state.students.filter((s) => s.archived)],
];
const inCountry = (rows) => (state.country ? rows.filter((s) => s.geo?.code === state.country) : rows);
function drawerRows() {
  const d = state.drawer;
  let rows;
  if (d.tab === 'month') rows = state.students.filter((s) => !s.archived && s.visaExpiry.startsWith(d.month) && !D.complete(s) && !D.finished(s));
  else rows = TABS.find((t) => t[0] === d.tab)[2]();
  if (state.country) rows = rows.filter((s) => s.geo?.code === state.country);
  if (d.tab === 'all') {
    const q = d.q.trim().toLowerCase();
    if (q) rows = rows.filter((s) => `${s.name} ${s.studentId} ${s.country} ${s.geo?.name || ''} ${s.city} ${s.programme}`.toLowerCase().includes(q));
    if (d.status) rows = rows.filter((s) => s.renewalStatus === d.status || s.studyStatus === d.status);
  }
  return [...rows].sort((a, b) => D.sortDays(a.visaExpiry) - D.sortDays(b.visaExpiry));
}
function renderDrawer() {
  const d = state.drawer;
  document.body.classList.toggle('drawer-open', d.open);
  $('#drawer').inert = !d.open;
  $('#rail [data-action="home"]').classList.toggle('active', !d.open);
  $('#rail [data-action="open-drawer"]').classList.toggle('active', d.open);
  const rows = drawerRows();
  for (const id of state.picked) if (!rows.some((s) => s.id === id)) state.picked.delete(id);
  const picked = state.picked.size, arch = d.tab === 'archived';
  const month = d.tab === 'month' ? st.months.find((m) => m.key === d.month) : null;
  $('#drawer').innerHTML = `
    <div class="dhead">
      ${TABS.filter(([k, , f]) => (k !== 'unplaced' && k !== 'archived') || f().length).map(([k, l, f]) => `<button class="tab ${d.tab === k ? 'on' : ''}" data-action="tab" data-v="${k}">${l}<span class="c">${inCountry(f()).length}</span></button>`).join('')}
      ${state.country ? `<button class="chip u u-warn" data-action="close-country" title="Show every country">${esc(groupOf(state.country)?.name || state.country)} only ${ic('x')}</button>` : ''}
      ${month ? `<button class="tab on" data-action="month" data-key="${month.key}">Visas in ${month.label} ${month.year}<span class="c">${rows.length}</span>${ic('x')}</button>` : ''}
      <span class="grow"></span>
      ${d.tab === 'all' ? `<input data-change="q" aria-label="Search student list" placeholder="Search name, ID, country…" value="${esc(d.q)}"/>
        <select data-change="filter" aria-label="Filter by status"><option value="">Any status</option>${[...D.STAGES, ...studyStatuses()].map((x) => `<option ${d.status === x ? 'selected' : ''}>${esc(x)}</option>`).join('')}</select>` : ''}
      <button class="iconbtn" data-action="drawer" title="Close" aria-label="Close the list">${ic('x')}</button>
    </div>
    ${picked ? `<div class="bulk" role="toolbar" aria-label="Actions for the ticked students"><b>${picked} selected</b>
      ${arch ? `<button class="btn sm" data-action="bulk-unarchive">${ic('archive-restore')}Restore</button>` : `
      <button class="btn sm" data-action="bulk-sent">${ic('send')}Mark email sent</button>
      <select data-change="bulk-status" aria-label="Set application status"><option value="">Set status…</option>${D.STAGES.map((x) => `<option>${x}</option>`).join('')}</select>
      <button class="btn sm" data-action="bulk-archive">${ic('archive')}Archive</button>`}
      <button class="btn sm" data-action="bulk-clear">Clear</button></div>` : ''}
    <div class="tablewrap">
      ${rows.length ? `<table>
        <thead><tr><th class="pick"><input type="checkbox" data-change="pick-all" aria-label="Tick all students in this list" ${picked && picked === rows.length ? 'checked' : ''}></th><th>Student</th><th>Country</th><th>Application status</th><th>Visa expiry</th><th>Passport expiry</th><th>Missing</th><th>Email</th><th><span class="sr">Actions</span></th></tr></thead>
        <tbody>${rows.map((s) => {
          const u = D.urgency(s), v = D.daysUntil(s.visaExpiry), miss = D.missingDocuments(s);
          return `<tr data-action="student" data-id="${s.id}" class="u-${u}${state.picked.has(s.id) ? ' picked' : ''}">
            <td class="pick"><input type="checkbox" data-change="pick" data-id="${s.id}" aria-label="Tick ${esc(s.name)}" ${state.picked.has(s.id) ? 'checked' : ''}></td>
            <td><div class="who"><span class="ini">${initials(s.name)}</span><div>${esc(s.name)}<small>${esc(s.studentId)}</small></div></div></td>
            <td>${esc(s.geo?.name || s.country || '—')}${s.geo ? '' : ' <span style="color:var(--warn)" title="Country not recognised, so not on the globe">?</span>'}<small>${esc(s.city)}</small></td>
            <td><span class="stage ${s.renewalStatus === 'EMGS issue' ? 'bad' : ''}">${esc(s.renewalStatus)}</span></td>
            <td>${dmy(s.visaExpiry)} ${v == null ? '' : `<span class="days u-${v <= 30 ? 'crit' : v <= 92 ? 'warn' : 'ok'}">${dayTxt(v)}</span>`}</td>
            <td class="${D.passportSoon(s) ? '' : 'muted'}" style="${D.passportSoon(s) ? 'color:var(--warn)' : ''}">${dmy(s.passportExpiry)}</td>
            <td>${miss.length ? `<span title="${esc(miss.join(', '))}">${miss.length} · ${esc(miss[0])}${miss.length > 1 ? '…' : ''}</span>` : '<span style="color:var(--ok)">Complete</span>'}</td>
            <td>${s.emailSent ? `<span class="muted">${dmy(s.emailSentDate)}</span>` : D.emailDue(s) ? '<span style="color:var(--warn)">Due</span>' : '<span class="muted">—</span>'}</td>
 <td class="ract">${arch ? `<button class="iconbtn" data-action="unarchive" data-id="${s.id}" title="Restore" aria-label="Restore ${esc(s.name)}">${ic('archive-restore')}</button><button class="iconbtn danger" data-action="delete-forever" data-id="${s.id}" title="Delete for good" aria-label="Delete ${esc(s.name)} for good">${ic('trash-2')}</button>` : `${s.emailSent ? '' : `<button class="iconbtn" data-action="row-sent" data-id="${s.id}" title="Mark reminder email as sent" aria-label="Mark reminder email to ${esc(s.name)} as sent">${ic('send')}</button>`}<button class="iconbtn" data-action="row-email" data-id="${s.id}" title="Draft reminder email" aria-label="Draft reminder email to ${esc(s.name)}">${ic('mail')}</button><button class="iconbtn" data-action="student" data-id="${s.id}" title="Open" aria-label="Open ${esc(s.name)}">${ic('arrow-up-right')}</button>`}</td>
          </tr>`; }).join('')}</tbody></table>` : `<div class="empty">${arch ? 'No archived students.' : 'Nothing here. Nice work.'}</div>`}
    </div>`;
  icons();
  renderPeek();
  if (d.open) {
    const codes = new Set(rows.filter((s) => s.geo).map((s) => s.geo.code));
    if (!state.country) globe.focus(d.tab === 'all' && !d.q && !d.status ? null : [...codes]);
  }
}

// ================================================================ peek: the 3 most urgent students due today
const PEEK_KEY = 'sm-peek-closed';
const peekClosedToday = () => { try { return localStorage.getItem(PEEK_KEY) === D.iso(D.TODAY); } catch { return false; } };
function renderPeek() {
  const el = $('#peek');
  if (!el || !st) return;
  const show = !state.drawer.open && !state.student && !state.country && !peekClosedToday() && st.dueToday.length > 0;
  el.classList.toggle('show', show);
  if (!show) { el.innerHTML = ''; return; }
  const top = [...st.dueToday].sort((a, b) => D.URGENCY_RANK[D.urgency(b)] - D.URGENCY_RANK[D.urgency(a)] || D.sortDays(a.visaExpiry) - D.sortDays(b.visaExpiry)).slice(0, 3);
  el.innerHTML = `
    <div class="peek-h"><b>Most urgent today</b><button class="iconbtn" data-action="peek-close" aria-label="Hide until tomorrow" title="Hide until tomorrow">${ic('x')}</button></div>
    ${top.map((s) => { const u = D.urgency(s); return `<button class="prow u-${u}" data-action="student" data-id="${s.id}">
      <span class="ldot u-${u}"></span><span class="nm">${esc(s.name)}</span><span class="why">${esc(D.reasons(s).find((r) => !/^Visa/.test(r)) || s.renewalStatus)}</span>
      <span class="days">${dayTxt(D.daysUntil(s.visaExpiry))}</span></button>`; }).join('')}
    <button class="link peek-all" data-action="open-drawer" data-v="due">See all ${st.dueToday.length} due today ${ic('arrow-up-right')}</button>`;
  icons();
}

// ================================================================ selection
function selectCountry(code, { fly = true } = {}) {
  const g = groupOf(code); if (!g) return;
  state.country = code; state.student = null;
  state.drawerReturn = null;
  globe.focus([code]);
  if (fly) globe.flyTo(g.lat, g.lng, { dist: 2.7 });
  renderLeft(); renderRight();
  if (state.drawer.open) renderDrawer();
}
function selectStudent(id) {
  const s = byId(id); if (!s) return;
  if (state.drawer.open) {
    state.drawerReturn = { country: state.country, scrollTop: $('#drawer .tablewrap')?.scrollTop ?? 0 };
    state.drawer.open = false;
    renderDrawer();
  }
  const country = s.geo && groupOf(s.geo.code) ? s.geo : null;
  const sameCountry = state.country === country?.code;
  state.country = country?.code ?? null;
  if (state.student !== id) { state.cardTab = 'overview'; state.addingStudy = false; }
  state.student = id;
  globe.focus(country ? [country.code] : null);
  if (country && (!sameCountry || globe.camera.position.length() > 2.6)) globe.flyTo(country.lat, country.lng, { dist: 2.35 });
  renderLeft(); renderRight();
  $('#right [data-action="close-card"]').focus({ preventScroll: true });
}
function closeStudentCard() {
  const previousList = state.drawerReturn;
  state.student = null;
  state.drawerReturn = null;
  if (previousList) {
    state.country = previousList.country;
    state.drawer.open = true;
    globe.focus(state.country ? [state.country] : null);
    renderDrawer();
    $('#drawer .tab.on')?.focus({ preventScroll: true });
    $('#drawer .tablewrap').scrollTop = previousList.scrollTop;
  } else {
    // fly back out: to the country if one is open, otherwise to the whole map
    const g = state.country && groupOf(state.country);
    if (g) { globe.focus([g.code]); globe.flyTo(g.lat, g.lng, { dist: 2.7 }); } else { globe.focus(null); globe.reset(); }
  }
  renderLeft(); renderRight();
}
function clearSelection() {
  state.country = null; state.student = null; state.drawerReturn = null;
  globe.focus(null);
  globe.resumeAutoRotate();
  renderLeft(); renderRight();
  if (state.drawer.open) renderDrawer();
}

// ================================================================ mutations
// Every change goes through change(): it works out what changed, keeps it for Undo (last 20), and saves it.
const undoStack = [];
const UNDO_MAX = 20;
const snap = (s) => Object.fromEntries(EDIT_FIELDS.map((k) => [k, s[k]]));
let demoWarned = false;
function change(list, text, fn, { undoable = true } = {}) {
  list = list.filter(Boolean);
  const before = new Map(list.map((s) => [s.id, snap(s)]));
  fn();
  const items = [];
  for (const s of list) {
    const b = before.get(s.id), set = {}, old = {};
    for (const k of EDIT_FIELDS) if (b[k] !== s[k]) { set[k] = s[k]; old[k] = b[k]; }
    if (Object.keys(set).length) items.push({ s, set, old });
  }
  if (!items.length) return false;
  if (undoable) { undoStack.push({ text, items: items.map(({ s, old }) => ({ id: s.id, before: old })) }); if (undoStack.length > UNDO_MAX) undoStack.shift(); }
  if (state.source === 'data') save(items.map(({ s, set }) => ({ type: 'update', id: s.id, set })));
  else {
    for (const { s } of items) s.history.unshift({ date: D.iso(D.TODAY), text });
    if (!demoWarned) { demoWarned = true; toast("Demo data: changes aren't saved"); }
  }
  keepFocus(refresh);
  return true;
}
const mutate = (s, text, fn) => change([s], text, fn);
function undo() {
  const u = undoStack.pop();
  if (!u) return;
  if (u.added?.length) {
    if (state.source === 'data') save(u.added.map((id) => ({ type: 'remove', id })));
    else { state.students = state.students.filter((x) => !u.added.includes(x.id)); refresh(); }
    if (u.added.includes(state.student)) closeStudentCard();
  }
  if (u.items?.length) {
    change(u.items.map((i) => byId(i.id)), `Undo: ${u.text}`, () => u.items.forEach((i) => { const s = byId(i.id); if (s) Object.assign(s, i.before); }), { undoable: false });
  }
  toast('Undone');
  renderUndo();
}
function renderUndo() {
  const b = $('#undoBtn'); if (!b) return;
  const u = undoStack.at(-1);
  b.hidden = !u;
  if (u) { const label = `Undo: ${u.text} (Ctrl+Z)`; b.title = label; b.setAttribute('aria-label', label); }
}
/** Re-rendering replaces the inputs: put the cursor back where it was. */
function keepFocus(fn) {
  const a = document.activeElement;
  const key = a && ['field', 'change', 'action'].map((k) => a.dataset?.[k] && `[data-${k}="${a.dataset[k]}"]${a.dataset.v ? `[data-v="${a.dataset.v}"]` : ''}${a.dataset.id ? `[data-id="${a.dataset.id}"]` : ''}`).find(Boolean);
  const where = a?.closest?.('#right, #drawer, #left, #settingsPop');
  const sel = a && 'selectionStart' in a ? [a.selectionStart, a.selectionEnd] : null;
  fn();
  if (!key || !where || document.activeElement !== document.body) return;
  const el = $(`#${where.id} ${key}`);
  if (el) { el.focus({ preventScroll: true }); if (sel && 'setSelectionRange' in el) try { el.setSelectionRange(...sel); } catch { /* not a text input */ } }
}

// ---------------- saving to Siswa Global's data file
async function api(url, body) {
  try {
    const r = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Siswa-Global': '1' }, body: JSON.stringify(body || {}) });
    const j = await r.json().catch(() => ({ ok: false, message: `Server error (${r.status})` }));
    return r.ok ? j : { ok: false, status: r.status, message: j.message || `Server error (${r.status})` };
  } catch { return { ok: false, message: 'Could not reach the Siswa Global data server' }; }
}
let saving = Promise.resolve();
let lastSaved = 0;
/** Save changes one batch at a time, each based on the copy of the file the previous one produced. */
function save(ops) {
  const p = saving.then(async () => {
    $('#liveMeta').dataset.saving = '1';
    const r = await api('/api/ops', { ops, base: state.sourceInfo?.modified ?? 0 });
    delete $('#liveMeta').dataset.saving;
    if (r.ok) { lastSaved = r.data.modified; useData(r.data); markSaved(); return r; }
    toast(`Not saved: ${esc(r.message)}`, 'error');
    undoStack.length = 0; renderUndo();
    await reloadData();
    return r;
  });
  saving = p.catch(() => {});
  return p;
}
function useData(info) {
  state.sourceInfo = info;
  if (info.students.length || state.source === 'data') { applySource('data', info); keepFocus(refresh); }
}
async function reloadData() {
  const info = await fetchData();
  if (info?.ok) useData(info);
}
/** One short notice at a time under the title. Routine saves don't use it: the header says "saved ✓" instead. */
function toast(msg, kind = 'ok', { undo: withUndo = false } = {}) {
  const box = $('#toasts');
  box.replaceChildren();
  const el = document.createElement('div');
  el.className = `toast${kind === 'error' ? ' error' : ''}`;
  el.setAttribute('role', kind === 'error' ? 'alert' : 'status');
  el.innerHTML = `${ic(kind === 'error' ? 'circle-alert' : 'check')}<span title="${msg}">${msg}</span>${withUndo ? '<button class="toast-act" data-action="undo">Undo</button>' : ''}`;
  box.appendChild(el); icons();
  setTimeout(() => { el.classList.add('out'); setTimeout(() => el.remove(), 250); }, kind === 'error' ? 6000 : withUndo ? 5000 : 2600);
}
let savedTimer;
function markSaved() {
  const m = $('#liveMeta'); m.dataset.saved = '1';
  clearTimeout(savedTimer); savedTimer = setTimeout(() => delete m.dataset.saved, 2500);
}
function setStage(s, v) {
  if (s.renewalStatus === v) return;
  mutate(s, `Application status → ${v}`, () => D.applyStatusFlags(s, v));
}

// ================================================================ email draft
function emailText(s) {
  const miss = D.missingDocuments(s);
  return {
    subject: `Student visa renewal: documents needed (visa expires ${D.dmy(s.visaExpiry)})`,
    body: `Dear ${s.name},

Our records show that your student visa expires on ${D.dmy(s.visaExpiry)}. To start your visa renewal, please bring or send the following to the International Student Office:

${miss.length ? miss.map((m) => `  • ${m}`).join('\n') : '  • (all documents received, thank you)'}

Please reply to this email if you have any questions, or if your study status has changed.

Kind regards,
International Student Office`,
  };
}
let emailOpener = null; // focus goes back here when the dialog closes
function openEmail(s) {
  emailOpener = document.activeElement;
  state.email = { id: s.id, to: 'unikl', ...emailText(s) };
  renderEmail('[data-change="subject"]');
}
function closeEmail() {
  state.email = null;
  renderEmail();
  const back = emailOpener?.isConnected ? emailOpener : $('#right [data-action="email"]');
  back?.focus({ preventScroll: true });
  emailOpener = null;
}
async function copyEmail() {
  const text = `Subject: ${state.email.subject}\n\n${state.email.body}`;
  try {
    if (!navigator.clipboard?.writeText) throw new Error('Clipboard not available');
    await navigator.clipboard.writeText(text);
    toast('Email copied');
  } catch {
    toast('Copy failed: select the text, Ctrl+C', 'error');
  }
}
function recipients(s, to) { return to === 'unikl' ? s.email : to === 'personal' ? s.personalEmail : `${s.email}, ${s.personalEmail}`; }
/** Built from the current draft, so edits to subject and body are what the mail app receives. */
function mailtoHref() {
  const e = state.email, s = byId(e.id);
  return `mailto:${encodeURIComponent(recipients(s, e.to)).replace(/%2C%20/g, ',')}?subject=${encodeURIComponent(e.subject)}&body=${encodeURIComponent(e.body)}`;
}
function syncMailto() { const a = $('#modal a.mailto'); if (a && state.email) a.href = mailtoHref(); }
/** focusSel: what gets keyboard focus after rendering (the dialog is rebuilt when the recipient changes). */
function renderEmail(focusSel) {
  const m = $('#modal');
  if (!state.email) { m.classList.remove('show'); m.innerHTML = ''; return; }
  const s = byId(state.email.id), e = state.email;
  m.classList.add('show');
  m.innerHTML = `<div class="dialog" role="dialog" aria-modal="true" aria-label="Reminder email">
    <header><h4>Reminder email · ${esc(s.name)}</h4><button class="iconbtn" data-action="modal-close" aria-label="Close">${ic('x')}</button></header>
    <div class="body">
      <div class="seg">${[['unikl', 'UniKL email'], ['personal', 'Personal email'], ['both', 'Both']].map(([k, l]) => `<button class="${e.to === k ? 'on' : ''}" data-action="recipient" data-v="${k}">${l}</button>`).join('')}</div>
      <label>To<input readonly value="${esc(recipients(s, e.to))}"/></label>
      <label>Subject<input data-change="subject" value="${esc(e.subject)}"/></label>
      <label>Message<textarea data-change="body">${esc(e.body)}</textarea></label>
    </div>
    <footer>
      <button class="btn" data-action="email-copy">${ic('copy')}Copy</button>
      <a class="btn mailto" href="${esc(mailtoHref())}">${ic('mail')}Open in mail app</a>
      <button class="btn primary" data-action="email-sent">${ic('send')}Mark as sent</button>
    </footer>
  </div>`;
  icons();
  if (focusSel) m.querySelector(focusSel)?.focus({ preventScroll: true });
}

function addStudyStatus(s) {
  const input = $('#right [data-change="study-new"]');
  const v = (input?.value || '').replace(/\s+/g, ' ').trim().slice(0, 40);
  if (!v) { input?.focus(); return; }
  if (!studyStatuses().some((x) => x.toLowerCase() === v.toLowerCase())) {
    customStudy.push(v);
    try { localStorage.setItem(CUSTOM_KEY, JSON.stringify(customStudy)); } catch { /* not remembered */ }
  }
  const name = studyStatuses().find((x) => x.toLowerCase() === v.toLowerCase());
  state.addingStudy = false;
  mutate(s, `Study status set to ${name}`, () => { s.studyStatus = name; });
  }

// ================================================================ settings
function renderSettings(show) {
  const p = $('#settingsPop');
  p.classList.toggle('show', show);
  if (!show) { state.backups = null; return; }
  const info = state.sourceInfo;
  const has = info?.ok && info.students.length > 0;
  const fares = info?.fares;
  p.innerHTML = `<h4>Settings</h4>
    <div class="field">Data
      <div class="seg">
        <button class="${state.source === 'data' ? 'on' : ''}" data-action="source" data-v="data" ${has ? '' : 'disabled title="No students saved yet"'}>My data</button>
        <button class="${state.source === 'demo' ? 'on' : ''}" data-action="source" data-v="demo">Demo</button>
      </div>
      <span class="src-note">${!info ? 'Data server not reachable: changes cannot be saved' : !info.ok ? 'Could not read the data file' : has ? `${info.students.length} students · saved ${new Date(info.modified).toLocaleString('en-GB')}` : 'No students saved yet'}</span>
      ${info?.path ? `<details class="src-where"><summary>Show file location</summary><span class="src-path">${esc(info.path)}</span></details>` : ''}
    </div>
    <div class="field">Student list from the university
      <button class="btn sm" data-action="import-file">${ic('file-up')}Import CSV, Excel or Word…</button>
      <span class="src-note">You see a preview first. Or drop the file anywhere on the window.</span></div>
    ${fares?.available ? `<div class="field">Fares's app (Student Renewal Reminders)
      <button class="btn sm" data-action="import-fares">${ic('download')}${has ? `Replace my data with its ${fares.count} students…` : `Import its ${fares.count} students`}</button></div>` : ''}
    ${info?.exists ? `<div class="field">Backups
      <div class="row-btns"><button class="btn sm" data-action="backup-now">${ic('save')}Back up now</button><button class="btn sm" data-action="backups">${ic('history')}Restore…</button></div>
      <span class="src-note">A backup is also made automatically each day (last 14 kept).</span>
      ${state.backups ? `<div class="backups">${state.backups.length ? state.backups.map((b) => `<div class="bk"><span>${esc(new Date(b.modified).toLocaleString('en-GB'))}<small>${b.name.includes('manual') ? 'manual' : 'daily'} · ${b.count ?? '?'} students</small></span><button class="btn sm" data-action="restore" data-v="${esc(b.name)}">Restore</button></div>`).join('') : '<span class="src-note">No backups yet.</span>'}</div>` : ''}
    </div>` : ''}
    <label class="field">Send visa reminder
      <select data-change="months">${Array.from({ length: 25 }, (_, n) => `<option value="${n}" ${n === D.settings.reminderMonths ? 'selected' : ''}>${n === 0 ? 'On the expiry date' : `${n} month${n > 1 ? 's' : ''} before expiry`}</option>`).join('')}</select>
    </label>
    ${state.source === 'demo' ? `<button class="switch" data-action="regen">Generate new mock data <span class="chip">${ic('sparkles')}</span></button>` : ''}`;
  icons();
}
async function showBackups() {
  const r = await api('/api/backups');
  if (!r.ok) { toast(esc(r.message), 'error'); return; }
  state.backups = r.backups; keepFocus(() => renderSettings(true));
}
async function restoreBackup(name) {
  if (!confirm('Replace all current data with this backup?\n\nA safety copy of the current data is saved first.')) return;
  const r = await api('/api/restore', { name });
  if (!r.ok) { toast(`Restore failed: ${esc(r.message)}`, 'error'); return; }
  undoStack.length = 0; lastSaved = r.data.modified; useData(r.data);
  toast(`Restored ${r.count} students`); renderSettings(true);
}
async function importFares() {
  const has = state.sourceInfo?.students.length > 0;
  if (has && !confirm("Replace ALL your Siswa Global data with the data from Fares's app?\n\nA safety copy of your current data is saved first.")) return;
  const r = await api('/api/import-fares', { replace: has });
  if (!r.ok) { toast(`Import failed: ${esc(r.message)}`, 'error'); return; }
  undoStack.length = 0; lastSaved = r.data.modified; useData(r.data); state.source = 'data'; refresh({ animate: true });
  toast(`Imported ${r.count} students from Fares's app`); renderSettings(true);
}

// ================================================================ add a student
const NEW_FIELDS = [['name', 'Full name *'], ['studentId', 'Student ID'], ['country', 'Citizenship (country)'], ['visaExpiry', 'Visa expiry', 'date'],
  ['passportNumber', 'Passport no.'], ['passportExpiry', 'Passport expiry', 'date'], ['email', 'UniKL email', 'email'], ['personalEmail', 'Personal email', 'email'],
  ['programme', 'Programme'], ['mode', 'Mode', 'mode']];
let addOpener = null;
function openAdd() {
  addOpener = document.activeElement;
  state.adding = true;
  const m = $('#modal');
  m.classList.add('show');
  m.innerHTML = `<div class="dialog add-panel" role="dialog" aria-modal="true" aria-label="Add a student">
    <header><h4>Add a student</h4><button class="iconbtn" data-action="add-close" aria-label="Close">${ic('x')}</button></header>
    <form class="body ef-grid" id="addForm" novalidate>
      ${NEW_FIELDS.map(([k, l, kind]) => `<label class="ef${k === 'name' || k === 'programme' ? ' wide' : ''}"><span>${l}</span><input name="${k}" maxlength="300" ${kind === 'email' ? 'type="email"' : ''} ${kind === 'date' ? 'placeholder="dd/mm/yyyy"' : ''} ${kind === 'mode' ? 'list="dl-mode2"' : ''} autocomplete="off" ${k === 'name' ? 'required' : ''}></label>`).join('')}
      <datalist id="dl-mode2"><option>By Research</option><option>By Course work</option><option>Other</option></datalist>
      <p class="form-err" role="alert"></p>
    </form>
    <footer><button class="btn" data-action="add-close">Cancel</button><button class="btn primary" data-action="add-save">${ic('user-plus')}Add student</button></footer>
  </div>`;
  icons();
  m.querySelector('[name="name"]').focus();
}
function closeAdd() {
  state.adding = false;
  const m = $('#modal'); m.classList.remove('show'); m.innerHTML = '';
  (addOpener?.isConnected ? addOpener : $('#rail [data-action="add-student"]'))?.focus({ preventScroll: true });
  addOpener = null;
}
async function saveAdd() {
  const f = $('#addForm'), err = f.querySelector('.form-err');
  const student = {};
  for (const [k] of NEW_FIELDS) { const v = cleanValue(k, f.elements[k].value); if (v) student[k] = v; }
  if (!student.name) { err.textContent = 'Please enter the student\'s name.'; f.elements.name.focus(); return; }
  if (student.studentId && state.source === 'data' && state.students.some((x) => String(x.studentId).trim().toLowerCase() === student.studentId.toLowerCase())) {
    err.textContent = `A student with ID ${student.studentId} already exists.`; f.elements.studentId.focus(); return;
  }
  const btn = $('#modal [data-action="add-save"]'); btn.disabled = true;
  await saving; // after any save still on its way
  const r = await api('/api/ops', { ops: [{ type: 'add', student }], base: state.sourceInfo?.modified ?? 0 });
  btn.disabled = false;
  if (!r.ok) { err.textContent = `Not saved: ${r.message}`; if (r.status === 409) reloadData(); return; }
  lastSaved = r.data.modified;
  const wasDemo = state.source !== 'data';
  state.source = 'data'; useData(r.data);
  if (wasDemo) refresh({ animate: true });
  undoStack.push({ text: `Added ${student.name}`, added: r.ids }); renderUndo();
  closeAdd();
  selectStudent(r.ids[0]);
  toast(`Added ${esc(student.name)}`);
}
/** Tidy a typed value: trim, and turn dd/mm/yyyy dates into yyyy-mm-dd (other text is kept as typed). */
function cleanValue(k, v) {
  v = String(v ?? '').replace(/\s+/g, ' ').trim();
  if (DATE_FIELDS.has(k)) {
    const m = v.match(/^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$/);
    if (m && +m[2] >= 1 && +m[2] <= 12 && +m[1] >= 1 && +m[1] <= 31) v = `${m[3]}-${m[2].padStart(2, '0')}-${m[1].padStart(2, '0')}`;
  }
  return v;
}

// ================================================================ search
const search = $('#search'), results = $('#results');
let hi = 0;
function renderResults() {
  const q = search.value.trim().toLowerCase();
  if (!q) { results.classList.remove('show'); return; }
  const list = state.students.filter((s) => !s.archived && `${s.name} ${s.studentId} ${s.country}`.toLowerCase().includes(q)).slice(0, 8);
  hi = Math.min(hi, Math.max(0, list.length - 1));
  results.innerHTML = list.length ? list.map((s, i) => `<button class="${i === hi ? 'hi' : ''} u-${D.urgency(s)}" data-action="student" data-id="${s.id}"><span class="ldot u-${D.urgency(s)}"></span><span>${esc(s.name)}<small>${esc(s.studentId)} · ${esc(s.country)} · ${esc(s.renewalStatus)}</small></span></button>`).join('') : '<div class="empty" style="padding:14px">No match</div>';
  results.classList.add('show');
}
search.addEventListener('input', () => { hi = 0; renderResults(); });
search.addEventListener('keydown', (e) => {
  const btns = [...results.querySelectorAll('button')];
  if (e.key === 'ArrowDown') { hi = Math.min(hi + 1, btns.length - 1); renderResults(); e.preventDefault(); }
  if (e.key === 'ArrowUp') { hi = Math.max(hi - 1, 0); renderResults(); e.preventDefault(); }
  if (e.key === 'Enter' && btns[hi]) { selectStudent(+btns[hi].dataset.id); search.value = ''; renderResults(); search.blur(); }
  if (e.key === 'Escape') { search.value = ''; renderResults(); search.blur(); }
});
search.addEventListener('blur', () => setTimeout(() => results.classList.remove('show'), 150));

function bulk(text, fn) {
  const list = [...state.picked].map(byId).filter(Boolean);
  if (!list.length) return;
  change(list, `${text} (${list.length} students)`, () => list.forEach(fn));
  state.picked.clear(); renderDrawer();
  toast(`${list.length} students updated`, 'ok', { undo: true });
}
async function deleteForever(s) {
  if (!s || !confirm(`Delete ${s.name} for good?\n\nThis removes the student, their notes and history. It cannot be undone (only a backup can bring them back).`)) return;
  if (state.source === 'data') { const r = await save([{ type: 'remove', id: s.id }]); if (!r?.ok) return; }
  else { state.students = state.students.filter((x) => x !== s); refresh(); }
  undoStack.length = 0; renderUndo();
  toast(`Deleted ${esc(s.name)}`);
}

// ================================================================ events
document.addEventListener('click', (e) => {
  const t = e.target.closest('[data-action]');
  if (!t) { if (!e.target.closest('#settingsPop')) renderSettings(false); return; }
  if (e.target.matches('input[type="checkbox"]')) return; // ticking a row must not open it
  const a = t.dataset.action, v = t.dataset.v;
  const s = state.student ? byId(state.student) : null;
  if (a !== 'settings' && !t.closest('#settingsPop')) renderSettings(false);
  switch (a) {
    case 'source': setSource(v); break;
    case 'expand-nav': {
      const expanded = $('#rail').classList.toggle('expanded');
      t.setAttribute('aria-expanded', String(expanded));
      t.title = expanded ? 'Collapse navigation' : 'Expand navigation';
      t.setAttribute('aria-label', t.title);
      break;
    }
    case 'home': clearSelection(); globe.reset(); state.drawer.open = false; renderDrawer(); break;
    case 'country': selectCountry(t.dataset.code); break;
    case 'student': selectStudent(+t.dataset.id); search.value = ''; results.classList.remove('show'); break;
    case 'close-country': clearSelection(); globe.reset(); break;
    case 'close-card': closeStudentCard(); break;
    case 'theme': setTheme(v); break;
    case 'theme-toggle': setTheme(state.theme === 'dark' ? 'light' : 'dark'); break;
    case 'zoom-in': globe.zoomBy(0.75); break;
    case 'zoom-out': globe.zoomBy(1.33); break;
    case 'reset': clearSelection(); globe.reset(); break;
    case 'drawer':
      if (state.student) { closeStudentCard(); if (state.drawer.open) break; state.drawer.open = true; }
      else state.drawer.open = !state.drawer.open;
      if (!state.drawer.open && !state.country) globe.focus(null);
      renderDrawer(); break;
    case 'open-drawer':
      if (state.student) closeStudentCard();
      state.drawer.open = true; state.drawer.tab = v; state.drawer.month = null; renderDrawer(); renderRight(); break;
    case 'tab': state.drawer.tab = v; state.drawer.month = null; renderDrawer(); renderRight(); break;
    case 'month':
      if (state.drawer.month === t.dataset.key) { state.drawer.month = null; state.drawer.tab = 'due'; }
      else { state.drawer.month = t.dataset.key; state.drawer.tab = 'month'; state.drawer.open = true; }
      if (!state.drawer.month && !state.country) globe.focus(null);
      renderDrawer(); renderRight(); break;
    case 'toggle-stats': state.statsHidden = !state.statsHidden; renderRight(); t.classList.toggle('active', !state.statsHidden); break;
    case 'settings': renderSettings(!$('#settingsPop').classList.contains('show')); break;
    case 'regen':
      demoStudents = state.students = D.generateStudents(Math.floor(Math.random() * 1e6)); clearSelection(); refresh(); renderSettings(false);
      toast('New demo data'); break;
    case 'stage': setStage(s, v); break;
    case 'next-stage': {
      const order = ['Not yet', 'Waiting for documents', 'Collected', 'Submitted to EMGS', 'Done'];
      const i = ['EMGS request passport', 'EMGS issue'].includes(s.renewalStatus) ? 3 : order.indexOf(s.renewalStatus);
      setStage(s, order[Math.min(order.length - 1, i + 1)]); break;
    }
    case 'doc': {
      const k = t.dataset.k, label = D.DOCS.find((d) => d[0] === k)[1], was = D.complete(s);
      mutate(s, `${label} ${s[k] ? 'marked missing' : 'received'}`, () => { s[k] = !s[k]; });
      if (!was && D.complete(s)) toast(`${esc(s.name)}: renewal complete`);
      break;
    }
    case 'custom-doc': { const was = D.complete(s); mutate(s, `${s.customMissingDocuments} received`, () => { s.customMissingDocuments = ''; }); if (!was && D.complete(s)) toast(`${esc(s.name)}: renewal complete`); break; }
    case 'email': openEmail(s); break;
    case 'toggle-field': { const k = t.dataset.k; mutate(s, `${k === 'onlinePayment' ? 'Online payment' : k} ${s[k] ? 'off' : 'on'}`, () => { s[k] = !s[k]; }); break; }
    case 'archive': { const who = s; mutate(who, `Archived ${who.name}`, () => { who.archived = true; }); closeStudentCard(); toast(`Archived ${esc(who.name)}`, 'ok', { undo: true }); break; }
    case 'unarchive': { const who = byId(+t.dataset.id); mutate(who, `Restored ${who.name}`, () => { who.archived = false; }); toast(`Restored ${esc(who.name)}`); break; }
    case 'delete-forever': deleteForever(byId(+t.dataset.id)); break;
    case 'row-sent': { const who = byId(+t.dataset.id); mutate(who, `Reminder email to ${who.name} marked sent`, () => { who.emailSent = true; who.emailSentDate = D.iso(D.TODAY); }); break; }
    case 'bulk-sent': bulk('Reminder emails marked sent', (x) => { if (!x.emailSent) { x.emailSent = true; x.emailSentDate = D.iso(D.TODAY); } }); break;
    case 'bulk-archive': bulk('Archived', (x) => { x.archived = true; }); break;
    case 'bulk-unarchive': bulk('Restored', (x) => { x.archived = false; }); break;
    case 'bulk-clear': state.picked.clear(); renderDrawer(); break;
    case 'undo': undo(); break;
    case 'add-student': openAdd(); break;
    case 'add-close': closeAdd(); break;
    case 'add-save': saveAdd(); break;
    case 'backup-now': api('/api/backup').then((r) => toast(r.ok ? 'Backup saved' : `Backup failed: ${esc(r.message)}`, r.ok ? 'ok' : 'error')); break;
    case 'backups': showBackups(); break;
    case 'restore': restoreBackup(v); break;
    case 'import-fares': importFares(); break;
    case 'import-file': renderSettings(false); pickFile(); break;
    case 'study-cancel': state.addingStudy = false; renderRight(); break;
    case 'study-add': addStudyStatus(s); break;
    case 'row-email': openEmail(byId(+t.dataset.id)); break;
    case 'card-tab': state.cardTab = v; renderRight(); $(`#right [data-action="card-tab"][data-v="${v}"]`)?.focus({ preventScroll: true }); break;
    case 'peek-close': try { localStorage.setItem(PEEK_KEY, D.iso(D.TODAY)); } catch { /* not remembered */ } renderPeek(); break;
    case 'modal-close': closeEmail(); break;
    case 'recipient': state.email.to = v; renderEmail(`[data-action="recipient"][data-v="${v}"]`); break;
    case 'email-copy': copyEmail(); break;
    case 'email-sent': {
      const es = byId(state.email.id), to = state.email.to;
      mutate(es, `Reminder email sent (${to === 'both' ? 'UniKL + personal' : to === 'unikl' ? 'UniKL email' : 'personal email'})`, () => { es.emailSent = true; es.emailSentDate = D.iso(D.TODAY); });
      closeEmail(); toast('Marked as sent'); break;
    }
  }
});
document.addEventListener('change', (e) => {
  const k = e.target.dataset?.change; if (!k) return;
  const s = state.student ? byId(state.student) : null;
  if (k === 'pick') { const id = +e.target.dataset.id; e.target.checked ? state.picked.add(id) : state.picked.delete(id); keepFocus(renderDrawer); return; }
  if (k === 'pick-all') { const rows = drawerRows(); if (e.target.checked) rows.forEach((x) => state.picked.add(x.id)); else state.picked.clear(); keepFocus(renderDrawer); return; }
  if (k === 'bulk-status') { const v = e.target.value; if (v) bulk(`Application status → ${v}`, (x) => D.applyStatusFlags(x, v)); return; }  if (k === 'study') {
    if (e.target.value === '__new') { state.addingStudy = true; renderRight(); $('#right [data-change="study-new"]')?.focus(); return; }
    const v = e.target.value; mutate(s, `Study status set to ${v}`, () => { s.studyStatus = v; }); return;
  }
  if (k === 'status') setStage(s, e.target.value);
  if (k === 'notes') mutate(s, 'Note updated', () => { s.notes = e.target.value; });
  if (k === 'filter') { state.drawer.status = e.target.value; renderDrawer(); }
  if (k === 'months') {
    D.settings.reminderMonths = +e.target.value; refresh();
    if (state.source === 'data') save([{ type: 'settings', set: { reminderMonths: +e.target.value } }]);
  }
  if (k === 'subject') { state.email.subject = e.target.value; syncMailto(); }
  if (k === 'body') { state.email.body = e.target.value; syncMailto(); }
});
document.addEventListener('change', (e) => {
  const k = e.target.dataset?.field; if (!k) return;
  const s = byId(state.student); if (!s) return;
  const v = cleanValue(k, e.target.value);
  if (k === 'name' && !v) { toast('A name is required', 'error'); e.target.value = s.name; return; }
  const label = PROFILE.find((f) => f[0] === k)?.[1] || 'Other missing document';
  mutate(s, `${label} changed`, () => { s[k] = v; if (k === 'country') s.geo = D.countryByName?.[v] || s.geo; });
});
document.addEventListener('input', (e) => {
  if (e.target.dataset?.change === 'q') {
    state.drawer.q = e.target.value;
    const pos = e.target.selectionStart;
    renderDrawer();
    const inp = document.querySelector('[data-change="q"]'); inp.focus(); inp.setSelectionRange(pos, pos);
  }
  if (e.target.dataset?.change === 'subject' && state.email) { state.email.subject = e.target.value; syncMailto(); }
  if (e.target.dataset?.change === 'body' && state.email) { state.email.body = e.target.value; syncMailto(); }
});
document.addEventListener('keydown', (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); search.focus(); }
  if (e.key === 'Enter' && e.target.dataset?.change === 'study-new') { e.preventDefault(); addStudyStatus(byId(state.student)); return; }
  if (e.key === 'Escape' && e.target.dataset?.change === 'study-new') { state.addingStudy = false; renderRight(); return; }
  if ((e.ctrlKey || e.metaKey) && !e.shiftKey && e.key.toLowerCase() === 'z' && !state.email && !state.adding && !importOpen() && !e.target.matches?.('input, textarea, select')) { e.preventDefault(); undo(); return; }
  if (state.adding && e.key === 'Enter' && e.target.closest?.('#addForm')) { e.preventDefault(); saveAdd(); return; }
  if (state.email || state.adding || importOpen()) {
    // dialogs are modal: Esc closes it wherever focus is, and Tab stays inside it
    if (e.key === 'Escape') { e.preventDefault(); importOpen() ? closeImport() : state.adding ? closeAdd() : closeEmail(); return; }
    if (e.key === 'Tab') {
      const items = [...$('#modal .dialog').querySelectorAll('button:not([disabled]), a[href], input, textarea, select')];
      const first = items[0], last = items.at(-1);
      if (!$('#modal').contains(document.activeElement)) { e.preventDefault(); first.focus(); }
      else if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
      else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
    }
    return;
  }
  // Esc goes back one level from anywhere except a text field: card → country (or list) → overview → drawer closed
  if (e.key === 'Escape' && !e.target.matches?.('input, textarea, select')) {
    if ($('#settingsPop').classList.contains('show')) { $('#settingsPop').classList.remove('show'); return; }
    if (state.student) closeStudentCard();
    else if (state.country) { clearSelection(); globe.reset(); }
    else if (state.drawer.open) { state.drawer.open = false; globe.focus(null); renderDrawer(); }
    else globe.reset();
  }
});
$('#modal').addEventListener('click', (e) => { if (e.target.id === 'modal' && !importOpen()) (state.adding ? closeAdd() : closeEmail()); });

// ================================================================ data source: Siswa Global's own file, or demo data when it is empty
let demoStudents = state.students;
async function fetchData() {
  try { const r = await fetch('/api/data', { cache: 'no-store' }); return await r.json(); }
  catch { return null; }
}
function applySource(source, info) {
  if (source === 'data') {
    state.source = 'data'; state.students = info.students;
    D.settings.reminderMonths = info.reminderMonths;
  } else {
    state.source = 'demo'; state.students = demoStudents;
    D.settings.reminderMonths = 3;
  }
  // keep the current selection if it still exists in the new data
  if (state.student && !byId(state.student)) closeStudentCard();
  if (state.country && !state.students.some((s) => s.geo?.code === state.country && !s.archived)) { state.country = null; globe.focus(null); }
  if (state.email && !byId(state.email.id)) { state.email = null; renderEmail(); }
}
async function setSource(v) {
  if (v === 'data') {
    const info = await fetchData();
    state.sourceInfo = info;
    if (!(info?.ok && info.students.length)) { toast('No students saved yet', 'error'); renderSettings(true); return; }
    applySource('data', info);

  } else {
    applySource('demo');

  }
  undoStack.length = 0;
  refresh({ animate: true });
  renderSettings(true);
}
function listenForChanges() {
  if (!window.EventSource) return;
  const es = new EventSource('/api/events');
  let timer;
  es.onmessage = (ev) => {
    if (Math.abs(+ev.data - lastSaved) < 2) return; // our own save
    clearTimeout(timer);
    timer = setTimeout(async () => {
      const info = await fetchData();
      if (!info?.ok || Math.abs(info.modified - (state.sourceInfo?.modified ?? -1)) < 2) return;
      state.sourceInfo = info;
      if (state.source === 'data' || info.students.length) { applySource('data', info); keepFocus(refresh); toast('Updated from another window'); }
      if ($('#settingsPop').classList.contains('show')) renderSettings(true);
    }, 400);
  };
}

// ================================================================ import a student list (src/import)
initImport({
  api, esc, ic, icons, toast,
  busy: () => !!(state.email || state.adding || importOpen()),
  setOpen: () => {},
  records: () => state.sourceInfo?.students || [],
  statuses: () => studyStatuses(),
  /** Saves the whole import as one change (the server keeps a backup first); one Ctrl+Z undoes all of it. */
  async apply(plan, statuses, fileName) {
    await saving;
    const saved = new Map((state.sourceInfo?.students || []).map((s) => [s.id, s]));
    const items = plan.ops.filter((o) => o.type === 'update').map((o) => ({ id: o.id, before: Object.fromEntries(Object.keys(o.set).map((k) => [k, saved.get(o.id)?.[k]])) }));
    const r = await api('/api/ops', { ops: plan.ops, base: state.sourceInfo?.modified ?? 0, import: true });
    if (!r.ok) { if (r.status === 409) reloadData(); return r; }
    for (const st of statuses) if (!studyStatuses().includes(st)) customStudy.push(st);
    try { localStorage.setItem(CUSTOM_KEY, JSON.stringify(customStudy.slice(0, 30))); } catch { /* storage off */ }
    lastSaved = r.data.modified;
    const wasDemo = state.source !== 'data';
    state.source = 'data'; useData(r.data);
    refresh({ animate: wasDemo });
    undoStack.push({ text: `Import of ${fileName}`, added: r.ids, items }); if (undoStack.length > UNDO_MAX) undoStack.shift();
    renderUndo(); markSaved();
    return r;
  },
});

// ================================================================ start
icons();
(async () => {
  const info = await fetchData();
  state.sourceInfo = info;
  const has = info?.ok && info.students.length > 0;
  applySource(has ? 'data' : 'demo', info);
  refresh({ animate: true });
  globe.intro();
  listenForChanges();
  // only problems pop up on open; "Demo data (not saved)" is already in the header
  if (!info) setTimeout(() => toast("Data server not reachable: changes can't be saved", 'error'), 1200);
  else if (!info.ok) setTimeout(() => toast("Couldn't read your data file: showing demo data", 'error'), 1200);
})();
// like the desktop app (3.1), the most urgent students show on open, as a compact peek that leaves the globe visible
window.__app = { state, globe, D };
setTheme(state.theme);
