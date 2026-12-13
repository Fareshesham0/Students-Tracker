// Import screen: pick a file → preview (columns, New / Update / Same / Problems) → import. Runs in the browser.
import { readTable, MAX_BYTES } from './readers.js';
import * as I from './importer.js';

const MAP_KEY = 'sg-import-columns';
let ctx = null, imp = null, picker = null;

export function initImport(c) {
  ctx = c;
  picker = Object.assign(document.createElement('input'), { type: 'file', accept: '.csv,.tsv,.txt,.xlsx,.xls,.docx', hidden: true });
  picker.addEventListener('change', () => { if (picker.files[0]) openFile(picker.files[0]); picker.value = ''; });
  document.body.appendChild(picker);
  const clearDrop = () => document.body.classList.remove('file-hover');
  window.addEventListener('dragleave', e => { if (!e.relatedTarget) clearDrop(); });
  window.addEventListener('drop', clearDrop);
  window.addEventListener('dragover', (e) => { if ([...(e.dataTransfer?.types || [])].includes('Files')) { e.preventDefault(); if (!ctx.busy()) document.body.classList.add('file-hover'); } });
  window.addEventListener('drop', (e) => { const f = e.dataTransfer?.files?.[0]; if (f) { e.preventDefault(); if (!ctx.busy()) openFile(f); } });
  const m = document.getElementById('modal');
  m.addEventListener('click', onClick);
  m.addEventListener('change', onChange);
}
export const pickFile = () => picker.click();
export const isOpen = () => !!imp;

async function openFile(file) {
  if (file.size > MAX_BYTES) { ctx.toast('The file is over 10 MB', 'error'); return; }
  let t;
  try { t = await readTable(file.name, new Uint8Array(await file.arrayBuffer())); } catch (e) { ctx.toast(ctx.esc(e.message), 'error'); return; }
  const score = (rows) => { const h = I.findHeaderRow(rows), m = I.detectColumns(rows[h] || []); return Object.keys(m).length + ('name' in m ? 3 : 0); };
  const sheet = t.sheets.reduce((b, s, i) => (score(s.rows) > score(t.sheets[b].rows) ? i : b), 0);
  imp = { name: file.name, sheets: t.sheets, sheet, update: true, titleCase: true, filter: 'all', untick: new Set(), countries: {}, opener: document.activeElement };
  ctx.setOpen(true);
  await useSheet(sheet);
}

async function useSheet(i) {
  imp.sheet = i;
  setHeader(I.findHeaderRow(imp.sheets[i].rows));
  await rebuild();
}
function setHeader(h) {
  imp.headerRow = h;
  imp.headers = (imp.sheets[imp.sheet].rows[h] || []).map((x) => String(x ?? '').trim());
  imp.choices = I.columnChoices(imp.headers);
  imp.mapping = I.detectColumns(imp.headers);
  const saved = remembered()[signature()];
  if (saved) for (const [f, text] of Object.entries(saved)) { const k = imp.headers.indexOf(text); if (k >= 0) imp.mapping[f] = k; else if (text === '') delete imp.mapping[f]; }
}
const signature = () => imp.headers.map(I.cleanHeader).join('|');
function remembered() { try { return JSON.parse(localStorage.getItem(MAP_KEY) || '{}') || {}; } catch { return {}; } }
function remember() {
  const all = remembered();
  all[signature()] = Object.fromEntries(I.FIELD_CHOICES.map(([f]) => [f, imp.mapping[f] != null ? imp.headers[imp.mapping[f]] : '']));
  const keys = Object.keys(all); if (keys.length > 20) delete all[keys[0]];
  try { localStorage.setItem(MAP_KEY, JSON.stringify(all)); } catch { /* storage off */ }
}

async function rebuild() {
  const rows = imp.sheets[imp.sheet].rows.slice(imp.headerRow);
  const ci = imp.mapping.country;
  if (ci != null) {
    const need = [...new Set(rows.slice(1).map((r) => String(r?.[ci] ?? '').trim()).filter((x) => x && !(x in imp.countries)))];
    if (need.length) { const r = await ctx.api('/api/countries', { names: need }); if (r.ok) Object.assign(imp.countries, r.countries); }
  }
  try {
    imp.error = '';
    imp.items = I.preview(rows, imp.mapping, ctx.records(), {
      updateExisting: imp.update, titleCaseNames: imp.titleCase, knownStatuses: ctx.statuses(),
      country: Object.keys(imp.countries).length ? (t) => imp.countries[t] ?? null : null,
    });
  } catch (e) { imp.items = []; imp.error = e.message; }
  render();
}

const takeable = (it) => it.status === 'New' || it.status === 'Update';
const taken = (it) => takeable(it) && !imp.untick.has(it.row);
const FILTERS = [['all', 'All', () => true], ['New', 'New', (it) => it.status === 'New'], ['Update', 'Updates', (it) => it.status === 'Update'],
  ['Duplicate', 'Same', (it) => it.status === 'Duplicate'], ['Incomplete', 'No name', (it) => it.status === 'Incomplete'],
  ['problems', 'Check', (it) => it.problems.length || it.countryFix || it.newStatus]];

function render(focusSel) {
  const { esc, ic } = ctx;
  const items = imp.items, f = FILTERS.find((x) => x[0] === imp.filter) || FILTERS[0];
  const shown = items.filter(f[2]);
  const plan = I.planImport(items, taken);
  const d = (v) => (/^\d{4}-\d{2}-\d{2}$/.test(v) ? `${v.slice(8)}/${v.slice(5, 7)}/${v.slice(0, 4)}` : v);
  const dupCols = Object.entries(imp.choices).filter(([, c]) => c.length > 1);
  const colOpts = (field) => `<option value="">— not in the file —</option>${imp.headers.map((h, i) => (h ? `<option value="${i}" ${imp.mapping[field] === i ? 'selected' : ''}>${esc(h)}</option>` : '')).join('')}`;
  const detail = (it) => [
    ...Object.entries(it.changes).map(([k, [o, n]]) => `${esc(I.LABELS[k] || k)}: ${esc(d(o) || '—')} → <b>${esc(d(n))}</b>`),
    it.nextRenewal ? '<span class="imp-tag">starts next renewal</span>' : '',
    it.countryFix ? `<span class="imp-fix">${esc(it.countryFix.from)} → ${esc(it.countryFix.to)}</span>` : '',
    it.newStatus ? `<span class="imp-fix">new study status: ${esc(it.newStatus)}</span>` : '',
    ...it.problems.map((p) => `<span class="imp-warn">${esc(p)}</span>`),
  ].filter(Boolean).join(' · ');
  const m = document.getElementById('modal');
  m.classList.add('show');
  m.innerHTML = `<div class="dialog import" role="dialog" aria-modal="true" aria-label="Import a student list">
    <header><h4>Import <span class="imp-file">${esc(imp.name)}</span></h4><button class="iconbtn" data-imp="close" aria-label="Close">${ic('x')}</button></header>
    <div class="body">
      <div class="guide">1 &nbsp; Check the sheet and columns</div><div class="imp-top">
        ${imp.sheets.length > 1 ? `<label>Sheet <select data-imp-change="sheet">${imp.sheets.map((s, i) => `<option value="${i}" ${i === imp.sheet ? 'selected' : ''}>${esc(s.name)}</option>`).join('')}</select></label>` : ''}
        <label>Header row <select data-imp-change="header">${imp.sheets[imp.sheet].rows.slice(0, 15).map((_, i) => `<option value="${i}" ${i === imp.headerRow ? 'selected' : ''}>Row ${i + 1}</option>`).join('')}</select></label>
        <label class="imp-check"><input type="checkbox" data-imp-change="update" ${imp.update ? 'checked' : ''}> Update saved students</label>
        <label class="imp-check"><input type="checkbox" data-imp-change="titlecase" ${imp.titleCase ? 'checked' : ''}> Tidy ALL-CAPS names</label>
      </div>
      <details class="imp-cols" ${dupCols.length || imp.error ? 'open' : ''}><summary>Columns: ${Object.keys(imp.mapping).length} matched${dupCols.length ? ` · <span class="imp-warn">${dupCols.map(([k]) => esc(I.LABELS[k] || k)).join(', ')}: more than one column, pick one</span>` : ''} · change</summary>
        <div class="imp-grid">${I.FIELD_CHOICES.map(([k, l]) => `<label${imp.choices[k]?.length > 1 ? ' class="dup"' : ''}><span>${esc(l)}</span><select data-imp-change="col" data-field="${k}">${colOpts(k)}</select></label>`).join('')}</div>
      </details>
      ${imp.error ? `<p class="form-err">${esc(imp.error)}</p>` : `
      <div class="guide">2 &nbsp; Review selected rows · Open “Check” to review missing fields and spelling</div><div class="imp-tabs" role="tablist">${FILTERS.map(([k, l, fn]) => `<button role="tab" data-imp="filter" data-v="${k}" aria-selected="${k === f[0]}">${l} <span>${items.filter(fn).length}</span></button>`).join('')}</div>
      <div class="imp-wrap"><table class="imp-table"><thead><tr><th><input type="checkbox" data-imp-change="all" aria-label="Tick all" ${items.filter(takeable).every(taken) ? 'checked' : ''}></th><th>Row</th><th>Name</th><th>Student ID</th><th>Country</th><th>Visa expiry</th><th>Result</th><th>Details</th></tr></thead>
      <tbody>${shown.slice(0, 400).map((it) => `<tr class="${taken(it) ? '' : 'off'}"><td><input type="checkbox" data-imp-change="tick" data-row="${it.row}" ${taken(it) ? 'checked' : ''} ${takeable(it) ? '' : 'disabled'} aria-label="Import row ${it.row + imp.headerRow}"></td>
        <td class="mono">${it.row + imp.headerRow}</td><td>${esc(it.student.name || '—')}</td><td class="mono">${esc(it.student.studentId)}</td><td>${esc(it.student.country)}</td><td class="mono">${esc(d(it.student.visaExpiry))}</td>
        <td><span class="imp-st st-${it.status}">${{ New: 'New', Update: 'Update', Duplicate: 'Same', Incomplete: 'No name' }[it.status]}</span></td><td class="imp-det">${detail(it)}</td></tr>`).join('')}</tbody></table>
      ${shown.length > 400 ? `<p class="src-note">Showing the first 400 of ${shown.length} rows.</p>` : ''}</div>`}
    </div>
    <footer><span class="src-note">3 &nbsp; Confirm import · A backup is saved first · Ctrl+Z undoes the whole import</span>
      <button class="btn" data-imp="close">Cancel</button>
      <button class="btn primary" data-imp="go" ${plan.ops.length ? '' : 'disabled'}>${ic('download')}${plan.ops.length ? `Import ${plan.added} new${plan.updated ? ` · update ${plan.updated}` : ''}` : 'Nothing to import'}</button></footer>
  </div>`;
  ctx.icons();
  ((focusSel && m.querySelector(focusSel)) || m.querySelector('[data-imp="go"]:not([disabled])') || m.querySelector('[data-imp="close"]'))?.focus();
}

export function closeImport() {
  if (!imp) return;
  const opener = imp.opener;
  imp = null; ctx.setOpen(false);
  const m = document.getElementById('modal'); m.classList.remove('show'); m.innerHTML = '';
  if (opener?.isConnected) opener.focus({ preventScroll: true });
}

async function onClick(e) {
  if (!imp) return;
  if (e.target.id === 'modal') { closeImport(); return; }
  const t = e.target.closest('[data-imp]'); if (!t) return;
  const a = t.dataset.imp;
  if (a === 'close') closeImport();
  else if (a === 'filter') { imp.filter = t.dataset.v; render(`[data-imp="filter"][data-v="${t.dataset.v}"]`); }
  else if (a === 'go') {
    const plan = I.planImport(imp.items, taken);
    if (!confirm(`Import ${plan.added} new students and update ${plan.updated} saved records?`)) return;
    t.disabled = true;
    const statuses = [...new Set(imp.items.filter((it) => taken(it) && it.newStatus).map((it) => it.newStatus))];
    const r = await ctx.apply(plan, statuses, imp.name);
    if (!r.ok) { t.disabled = false; ctx.toast(`Import failed: ${ctx.esc(r.message)}`, 'error'); return; }
    closeImport();
    ctx.toast(`Imported ${plan.added} new${plan.updated ? `, updated ${plan.updated}` : ''}`, 'ok', { undo: true });
  }
}
async function onChange(e) {
  if (!imp) return;
  const t = e.target, k = t.dataset.impChange; if (!k) return;
  const keep = `[data-imp-change="${k}"]${t.dataset.field ? `[data-field="${t.dataset.field}"]` : ''}${t.dataset.row ? `[data-row="${t.dataset.row}"]` : ''}`;
  if (k === 'sheet') { await useSheet(+t.value); return; }
  if (k === 'header') { setHeader(+t.value); await rebuild(); return; }
  if (k === 'update') imp.update = t.checked;
  if (k === 'titlecase') imp.titleCase = t.checked;
  if (k === 'col') { if (t.value === '') delete imp.mapping[t.dataset.field]; else imp.mapping[t.dataset.field] = +t.value; remember(); }
  if (k === 'tick') { const row = +t.dataset.row; if (t.checked) imp.untick.delete(row); else imp.untick.add(row); render(keep); return; }
  if (k === 'all') { imp.items.filter(takeable).forEach((it) => (t.checked ? imp.untick.delete(it.row) : imp.untick.add(it.row))); render(keep); return; }
  await rebuild();
  document.querySelector(`#modal ${keep}`)?.focus();
}
