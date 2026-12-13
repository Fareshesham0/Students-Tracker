import { defineConfig } from 'vite';
import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';
import { createStore, StoreError } from './server/store.mjs';

const require = createRequire(import.meta.url);
const WORLD = require('world-countries/countries.json');

/**
 * Siswa Global's own data folder: SG_DATA, else %APPDATA%\SiswaGlobal. Same file layout as Fares's app.
 * Fares's app folder (for the one-click import): RR_DATA, else %APPDATA%\StudentRenewalReminders. Never written.
 */
function appData(sub, envName) {
  if (process.env[envName]) return process.env[envName];
  if (process.env.APPDATA) return path.join(process.env.APPDATA, sub);
  return path.join(process.env.HOME || '', `.${sub.toLowerCase()}`);
}
const dataDir = () => appData('SiswaGlobal', 'SG_DATA');
const faresFile = () => path.join(appData('StudentRenewalReminders', 'RR_DATA'), 'renewal_data.json');

// ------------------------------------------------------------ country spelling → coordinates
const norm = (s) => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()
  .replace(/\(.*?\)/g, ' ').replace(/\b(the|republic|of|federal|democratic|islamic|people'?s|state|kingdom|arab)\b/g, ' ').replace(/[^a-z]/g, '');
const INDEX = new Map();
const add = (k, c) => { const n = norm(k); if (n && !INDEX.has(n)) INDEX.set(n, c); };
for (const c of WORLD) {
  const geo = { code: c.cca3, name: c.name.common, lat: c.capitalInfo?.latlng?.[0] ?? c.latlng[0], lng: c.capitalInfo?.latlng?.[1] ?? c.latlng[1] };
  [c.name.common, c.name.official, c.cca3, c.cca2, ...(c.altSpellings || []), c.demonyms?.eng?.m, c.demonyms?.eng?.f].forEach((k) => add(k, geo));
}
const ALIASES = { palestinian: 'PSE', palestine: 'PSE', gaza: 'PSE', uk: 'GBR', british: 'GBR', england: 'GBR', usa: 'USA', american: 'USA', us: 'USA', uae: 'ARE', emirati: 'ARE', ksa: 'SAU', saudi: 'SAU', korean: 'KOR', southkorea: 'KOR', northkorea: 'PRK', burmese: 'MMR', burma: 'MMR', ivorycoast: 'CIV', drc: 'COD', congodr: 'COD', turkiye: 'TUR', chinese: 'CHN', prc: 'CHN', bangladeshi: 'BGD', filipino: 'PHL', kazakh: 'KAZ', uzbek: 'UZB', iranian: 'IRN', persia: 'IRN', syrian: 'SYR', iraqi: 'IRQ' };
for (const [k, code] of Object.entries(ALIASES)) { const g = WORLD.find((c) => c.cca3 === code); if (g) add(k, INDEX.get(norm(g.cca3))); }
const KEYS = [...INDEX.keys()].filter((k) => k.length >= 5).sort((a, b) => b.length - a.length);
function resolveCountry(text) {
  const n = norm(text);
  if (!n) return null;
  if (INDEX.has(n)) return INDEX.get(n);
  const k = KEYS.find((key) => n.includes(key)); // "INDONESIA WNI", "Republic of Yemen (YE)"
  return k ? INDEX.get(k) : null;
}
function editDistance(a, b, max) {
  if (Math.abs(a.length - b.length) > max) return max + 1;
  let prev = Array.from({ length: b.length + 1 }, (_, j) => j);
  for (let i = 1; i <= a.length; i++) {
    const cur = [i];
    let best = i;
    for (let j = 1; j <= b.length; j++) {
      cur[j] = Math.min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
      if (a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1]) cur[j] = Math.min(cur[j], (prev[j - 2] ?? i) + 1); // swapped letters
      best = Math.min(best, cur[j]);
    }
    if (best > max) return max + 1;
    prev = cur;
  }
  return prev[b.length];
}
const TYPO_KEYS = [...INDEX.keys()].filter((k) => k.length >= 4);
/** For the import preview: exact or contained spelling, else the closest spelling (1-2 letters off), else nothing. */
export function checkCountry(text) {
  const hit = resolveCountry(text);
  if (hit) return { name: hit.name, code: hit.code, how: String(text).replace(/\s+/g, ' ').trim().toLowerCase() === hit.name.toLowerCase() ? 'same' : 'spelling' };
  const n = norm(text);
  if (n.length < 4) return null;
  const max = n.length >= 8 ? 2 : 1;
  let best = null, bestD = max + 1;
  for (const k of TYPO_KEYS) { const d = editDistance(n, k, max); if (d < bestD) { bestD = d; best = INDEX.get(k); } }
  return best ? { name: best.name, code: best.code, how: 'typo' } : null;
}

// ------------------------------------------------------------ mapping (mirrors Student.fromMap)
const str = (v) => (v == null ? '' : String(v));
const bool = (v) => v === true || v === 1 || str(v) === '1' || str(v).toLowerCase() === 'true';
const STUDY = ['In Study', 'Defer (NonMC)', 'Deferred (UnReg)', 'VIVA (PG)', 'Extended VIVA (PG)', 'Study Completed', 'Quitted'];
function migrateStudyStatus(v) {
  const n = str(v).toLowerCase().replace(/[^a-z0-9]/g, '');
  if (!n) return '';
  const hit = STUDY.find((s) => s.toLowerCase().replace(/[^a-z0-9]/g, '') === n);
  if (hit) return hit;
  const map = { studying: 'In Study', study: 'In Study', active: 'In Study', defer: 'Defer (NonMC)', deferred: 'Defer (NonMC)', ondeferment: 'Defer (NonMC)', nonmc: 'Defer (NonMC)', deferunreg: 'Deferred (UnReg)', unreg: 'Deferred (UnReg)', viva: 'VIVA (PG)', extendedviva: 'Extended VIVA (PG)', completed: 'Study Completed', complete: 'Study Completed', graduated: 'Study Completed', finished: 'Study Completed', studycomplete: 'Study Completed', quit: 'Quitted', withdrawn: 'Quitted', left: 'Quitted', droppedout: 'Quitted', discontinued: 'Quitted' };
  return map[n] || '';
}
function mapStudent(m, histBy, notesBy) {
  const id = Number(m.id) || 0;
  const s = {
    id, name: str(m.name), studentId: str(m.student_id), country: str(m.country).replace(/\s+/g, ' ').trim(),
    email: str(m.email), personalEmail: str(m.personal_email), phone: str(m.phone),
    visaExpiry: str(m.visa_expiry), passportNumber: str(m.passport_number), passportExpiry: str(m.passport_expiry),
    notes: str(m.notes), studyStatus: migrateStudyStatus(m.study_status), renewalStatus: str(m.renewal_status) || 'Waiting for documents',
    emailSent: bool(m.email_sent), emailSentDate: str(m.email_sent_date),
    documentsReceived: bool(m.documents_received), passportReceived: bool(m.passport_received), applicationSubmitted: bool(m.application_submitted), renewalComplete: bool(m.renewal_complete),
    passportReturned: bool(m.passport_returned), archived: bool(m.archived), onlinePayment: bool(m.online_payment),
    checklistPassportReceived: bool(m.checklist_passport_received), photoReceived: bool(m.visa_copy_received), formsReceived: bool(m.attendance_slip_received),
    otherDocumentsReceived: bool(m.other_documents_received), lastResultReceived: bool(m.last_result_received), customMissingDocuments: str(m.custom_missing_documents),
    gender: str(m.gender), intakeSemester: str(m.intake_semester), intakeAdmission: str(m.intake_admission), programme: str(m.programme), mode: str(m.mode),
  };
  Object.assign(s, { address1: str(m.address1), address2: str(m.address2), state: str(m.state), postcode: str(m.postcode) });
  if (!s.address1 && !s.address2 && !str(m.city) && !s.state && !s.postcode && m.home_address) s.address1 = str(m.home_address);
  const addr = [m.address1, m.address2, m.city, m.postcode, m.state].map(str).map((x) => x.trim()).filter(Boolean);
  s.address = addr.length ? addr.join(', ') : str(m.home_address);
  s.city = str(m.city);
  s.geo = resolveCountry(s.country);
  s.notesList = notesBy.get(id) || [];
  s.history = histBy.get(id) || [];
  return s;
}

function faresInfo() {
  try {
    const f = faresFile();
    if (!fs.existsSync(f)) return { available: false, count: 0 };
    const root = JSON.parse(fs.readFileSync(f, 'utf8').replace(/^﻿/, ''));
    return { available: Array.isArray(root.students) && root.students.length > 0, count: Array.isArray(root.students) ? root.students.length : 0 };
  } catch { return { available: false, count: 0 }; }
}

function readData(store) {
  const root = store.read();
  const histBy = new Map(), notesBy = new Map();
  for (const h of root.history || []) {
    const id = Number(h.student) || 0;
    if (!histBy.has(id)) histBy.set(id, []);
    histBy.get(id).push({ date: str(h.at).slice(0, 10), at: str(h.at), text: h.field ? `${h.field}: ${str(h.old) || '—'} → ${str(h.new) || '—'}` : str(h.new) });
  }
  for (const n of root.notes || []) {
    const id = Number(n.student) || 0;
    if (!notesBy.has(id)) notesBy.set(id, []);
    notesBy.get(id).push({ at: str(n.at), note: str(n.note) });
  }
  for (const list of histBy.values()) list.sort((a, b) => (a.at < b.at ? 1 : -1));
  for (const list of notesBy.values()) list.sort((a, b) => (a.at < b.at ? 1 : -1));
  const students = (root.students || []).map((m) => mapStudent(m, histBy, notesBy));
  const months = Number(root.settings?.visa_reminder_months);
  return {
    ok: true, source: 'data', path: store.file, exists: store.exists(), modified: store.modified(),
    reminderMonths: root.settings?.visa_reminder_months !== undefined && Number.isFinite(months) ? Math.max(0, Math.min(24, months)) : 3,
    students, fares: faresInfo(),
  };
}

// ------------------------------------------------------------ HTTP helpers
const MAX_BODY = 2 * 1024 * 1024;
function sendJson(res, status, body) {
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Cache-Control', 'no-store');
  res.end(JSON.stringify(body));
}
/** Only Siswa Global's own page may change data: POST, JSON, our custom header (other sites can't send it without CORS, which we never allow), same origin. */
function guard(req) {
  if (req.method !== 'POST') throw new StoreError(405, 'Use POST');
  if (req.headers['x-siswa-global'] !== '1') throw new StoreError(403, 'Missing request header');
  if (!String(req.headers['content-type'] || '').startsWith('application/json')) throw new StoreError(415, 'Send JSON');
  const origin = req.headers.origin;
  if (origin && origin !== `http://${req.headers.host}`) throw new StoreError(403, 'Wrong origin');
}
function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0; const chunks = [];
    req.on('data', (c) => { size += c.length; if (size > MAX_BODY) { reject(new StoreError(413, 'Request too large')); req.destroy(); } else chunks.push(c); });
    req.on('end', () => { try { resolve(chunks.length ? JSON.parse(Buffer.concat(chunks).toString('utf8')) : {}); } catch { reject(new StoreError(400, 'Bad JSON')); } });
    req.on('error', reject);
  });
}

function studentData() {
  return {
    name: 'student-data',
    configureServer(server) {
      const store = createStore({ dir: dataDir() });
      const route = (url, handler) => server.middlewares.use(url, async (req, res) => {
        try { guard(req); sendJson(res, 200, await handler(await readBody(req))); }
        catch (e) {
          const status = e instanceof StoreError ? e.status : 500;
          if (status === 500) server.config.logger.error(`[student-data] ${e.stack || e}`);
          sendJson(res, status, { ok: false, message: status === 500 ? 'Could not save: ' + String(e.message) : e.message });
        }
      });
      server.middlewares.use('/api/data', (req, res) => {
        if (req.method !== 'GET') return sendJson(res, 405, { ok: false, message: 'Use GET' });
        try { sendJson(res, 200, readData(store)); }
        catch (e) { sendJson(res, 500, { ok: false, reason: 'unreadable', message: String(e.message) }); }
      });
      route('/api/ops', (body) => { const r = store.apply(body.ops, { base: body.base, safetyCopy: body.import ? 'import' : null }); return { ok: true, ...r, data: readData(store) }; });
      route('/api/countries', (body) => {
        const names = Array.isArray(body.names) ? body.names.slice(0, 2000).map((x) => String(x).slice(0, 120)) : [];
        return { ok: true, countries: Object.fromEntries(names.map((x) => [x, checkCountry(x)])) };
      });
      route('/api/backups', () => ({ ok: true, backups: store.listBackups() }));
      route('/api/backup', () => ({ ok: true, name: store.backupNow() }));
      route('/api/restore', (body) => { const r = store.restore(body.name); return { ok: true, ...r, data: readData(store) }; });
      route('/api/import-fares', (body) => {
        if (!fs.existsSync(faresFile())) throw new StoreError(404, "Fares's app has no data file on this PC");
        const r = store.importFile(faresFile(), { replace: body.replace === true });
        return { ok: true, ...r, data: readData(store) };
      });
      // Server-sent events: tell the page when the data file changes on disk (another window, a restore)
      server.middlewares.use('/api/events', (req, res) => {
        res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-store', Connection: 'keep-alive' });
        res.write('retry: 3000\n\n');
        const onChange = (cur, prev) => { if (cur.mtimeMs !== prev.mtimeMs) res.write(`data: ${cur.mtimeMs}\n\n`); };
        fs.watchFile(store.file, { interval: 1000 }, onChange);
        const ping = setInterval(() => res.write(': ping\n\n'), 25000);
        req.on('close', () => { fs.unwatchFile(store.file, onChange); clearInterval(ping); });
      });
    },
  };
}

export default defineConfig({
  plugins: [studentData()],
  optimizeDeps: { include: ['three', 'three/addons/controls/OrbitControls.js', 'lucide'] },
  server: { host: 'localhost' },
});
