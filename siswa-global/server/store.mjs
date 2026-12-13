// Siswa Global's data store. One JSON file in the same layout as Fares's Student Renewal Reminders
// (rr/Store.java), so data can move either way. Node only: used by the Vite dev server now and the Electron app later.
//
// Safety rules:
// - every save writes a temporary file, flushes it to disk, then renames it over the real file
// - the first save of each day first copies the current file to backups/ (keep 14 by default)
// - fields and value types are checked against a whitelist; unknown fields already in the file are kept untouched
// - a save based on an older copy of the file is refused (409), so two windows can't overwrite each other
import fs from 'node:fs';
import path from 'node:path';

export const FILE_NAME = 'renewal_data.json';

/** Client field name → file field name and type. */
export const FIELDS = {
  name: ['name', 'text'], studentId: ['student_id', 'text'], country: ['country', 'text'],
  email: ['email', 'text'], personalEmail: ['personal_email', 'text'], phone: ['phone', 'text'],
  visaExpiry: ['visa_expiry', 'text'], passportNumber: ['passport_number', 'text'], passportExpiry: ['passport_expiry', 'text'],
  notes: ['notes', 'long'], studyStatus: ['study_status', 'text'], renewalStatus: ['renewal_status', 'text'],
  emailSent: ['email_sent', 'bool'], emailSentDate: ['email_sent_date', 'text'],
  documentsReceived: ['documents_received', 'bool'], passportReceived: ['passport_received', 'bool'],
  applicationSubmitted: ['application_submitted', 'bool'], renewalComplete: ['renewal_complete', 'bool'],
  passportReturned: ['passport_returned', 'bool'], archived: ['archived', 'bool'], onlinePayment: ['online_payment', 'bool'],
  checklistPassportReceived: ['checklist_passport_received', 'bool'], photoReceived: ['visa_copy_received', 'bool'],
  formsReceived: ['attendance_slip_received', 'bool'], otherDocumentsReceived: ['other_documents_received', 'bool'],
  lastResultReceived: ['last_result_received', 'bool'], customMissingDocuments: ['custom_missing_documents', 'text'],
  gender: ['gender', 'text'], intakeSemester: ['intake_semester', 'text'], intakeAdmission: ['intake_admission', 'text'],
  programme: ['programme', 'text'], mode: ['mode', 'text'],
  address1: ['address1', 'text'], address2: ['address2', 'text'], city: ['city', 'text'], state: ['state', 'text'], postcode: ['postcode', 'text'],
};
/** Labels used in the history, as in the desktop app. */
const LABEL = {
  name: 'Name', studentId: 'Student ID', country: 'Country', email: 'UniKL email', personalEmail: 'Personal email', phone: 'Phone',
  visaExpiry: 'Visa expiry', passportNumber: 'Passport number', passportExpiry: 'Passport expiry', notes: 'Notes',
  studyStatus: 'Study status', renewalStatus: 'Application status', emailSent: 'Email sent', emailSentDate: 'Email sent date',
  documentsReceived: 'Documents received', passportReceived: 'Passport received', applicationSubmitted: 'Application submitted',
  renewalComplete: 'Renewal complete', passportReturned: 'Passport returned', archived: 'Archived', onlinePayment: 'Online payment',
  checklistPassportReceived: 'Checklist passport', photoReceived: 'Visa copy', formsReceived: 'Attendance slip',
  otherDocumentsReceived: 'Other documents', lastResultReceived: 'Last result', customMissingDocuments: 'Other missing document',
  gender: 'Gender', intakeSemester: 'Intake semester', intakeAdmission: 'Intake admission', programme: 'Programme', mode: 'Mode',
  address1: 'Address 1', address2: 'Address 2', city: 'City', state: 'State', postcode: 'Postcode',
};
const SETTINGS = { reminderMonths: ['visa_reminder_months', (v) => Number.isInteger(v) && v >= 0 && v <= 24] };
const MAX_TEXT = 300, MAX_LONG = 5000, MAX_OPS = 2000;
const BACKUP_NAME = /^renewal_(auto_\d{8}|manual_\d{8}_\d{6})\.json$/;

export class StoreError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

const pad = (n) => String(n).padStart(2, '0');
const stamp = (d = new Date()) => `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}_${pad(d.getHours())}${pad(d.getMinutes())}${pad(d.getSeconds())}`;
const dayStamp = (d = new Date()) => `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}`;
const nowText = (d = new Date()) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
const str = (v) => (v == null ? '' : String(v));
const asBool = (v) => v === true || v === 1 || str(v) === '1' || str(v).toLowerCase() === 'true';

export const emptyRoot = () => ({ format: 'student-renewal-reminders', version: 1, next_id: 1, students: [], history: [], notes: [], settings: {} });

/** A file is ours if it parses and has a students list. */
export function parseRoot(text) {
  let root;
  try { root = JSON.parse(String(text).replace(/^﻿/, '')); } catch { throw new StoreError(422, "This file isn't a valid Siswa Global / renewal app data file."); }
  if (!root || typeof root !== 'object' || !Array.isArray(root.students)) throw new StoreError(422, "This file isn't a valid Siswa Global / renewal app data file.");
  root.history = Array.isArray(root.history) ? root.history : [];
  root.notes = Array.isArray(root.notes) ? root.notes : [];
  root.settings = root.settings && typeof root.settings === 'object' ? root.settings : {};
  return root;
}

/** Write text safely: temp file, flush, rename. A crash part-way leaves the old file as it was. */
export function writeAtomic(file, text) {
  const tmp = `${file}.tmp`;
  const fd = fs.openSync(tmp, 'w');
  try { fs.writeFileSync(fd, text, 'utf8'); fs.fsyncSync(fd); } finally { fs.closeSync(fd); }
  fs.renameSync(tmp, file);
}

function checkValue(field, value) {
  const spec = FIELDS[field];
  if (!spec) throw new StoreError(400, `Unknown field: ${field}`);
  const [, type] = spec;
  if (type === 'bool') { if (typeof value !== 'boolean') throw new StoreError(400, `${field} must be true or false`); return value; }
  if (typeof value !== 'string') throw new StoreError(400, `${field} must be text`);
  const max = type === 'long' ? MAX_LONG : MAX_TEXT;
  if (value.length > max) throw new StoreError(400, `${field} is too long (max ${max} characters)`);
  return type === 'long' ? value.replace(/\r\n/g, '\n') : value.replace(/[\r\n\t]+/g, ' ');
}

export function createStore({ dir, backupKeep } = {}) {
  if (!dir) throw new Error('createStore needs a folder');
  const file = path.join(dir, FILE_NAME);

  const exists = () => fs.existsSync(file);
  const modified = () => (exists() ? fs.statSync(file).mtimeMs : 0);
  const read = () => (exists() ? parseRoot(fs.readFileSync(file, 'utf8')) : emptyRoot());
  const backupDir = (root) => (str(root.settings.auto_backup_dir).trim() || path.join(dir, 'backups'));
  const keep = (root) => {
    const n = Number(backupKeep ?? root.settings.auto_backup_keep ?? 14);
    return Number.isInteger(n) ? Math.max(1, Math.min(365, n)) : 14;
  };

  /** Copy today's starting state to backups/renewal_auto_YYYYMMDD.json once per day, then prune old ones. */
  function dailyBackup(when = new Date()) {
    if (!exists()) return null;
    const root = read();
    if (str(root.settings.auto_backup_enabled || '1') !== '1') return null;
    const folder = backupDir(root);
    const target = path.join(folder, `renewal_auto_${dayStamp(when)}.json`);
    if (fs.existsSync(target)) return null;
    fs.mkdirSync(folder, { recursive: true });
    fs.copyFileSync(file, target);
    const names = fs.readdirSync(folder).filter((n) => /^renewal_auto_\d{8}\.json$/.test(n)).sort();
    for (const n of names.slice(0, Math.max(0, names.length - keep(root)))) fs.rmSync(path.join(folder, n), { force: true });
    return target;
  }

  function write(root, when = new Date()) {
    fs.mkdirSync(dir, { recursive: true });
    dailyBackup(when);
    let max = 0;
    for (const s of root.students) max = Math.max(max, Number(s.id) || 0);
    root.next_id = Math.max(max + 1, Number(root.next_id) || 1);
    writeAtomic(file, JSON.stringify(root, null, 2));
  }

  function record(root, s, field, oldValue, newValue, at) {
    const o = str(oldValue), n = str(newValue);
    if (o === n) return;
    root.history.push({ student: Number(s.id), name: str(s.name), number: str(s.student_id), at, field, old: o, new: n });
  }

  function findStudent(byId, id) {
    const s = byId.get(Number(id));
    if (!s) throw new StoreError(404, `No student with id ${id}`);
    return s;
  }

  /**
   * Apply a list of changes and save once. All or nothing: a bad change saves none of them.
   * ops: { type: 'update', id, set: { field: value } } | { type: 'add', student: { field: value } }
   *    | { type: 'remove', id } (permanent) | { type: 'note', id, note } | { type: 'settings', set: { reminderMonths } }
   * base: the file's modified time the client last saw (0 when there was no file). Returns { ids } of added students.
   */
  function apply(ops, { base, when = new Date(), safetyCopy = null } = {}) {
    if (!Array.isArray(ops) || !ops.length) throw new StoreError(400, 'Nothing to save');
    if (ops.length > MAX_OPS) throw new StoreError(400, 'Too many changes at once');
    if (base !== undefined && Math.abs(Number(base) - modified()) > 1) {
      throw new StoreError(409, 'The data file was changed somewhere else. The latest copy is loaded now: please make your change again.');
    }
    const root = read();
    const at = nowText(when);
    const byId = new Map(root.students.map((s) => [Number(s.id), s]));
    const added = [];
    let nextId = Math.max(Number(root.next_id) || 1, ...root.students.map((s) => (Number(s.id) || 0) + 1));
    for (const op of ops) {
      if (!op || typeof op !== 'object') throw new StoreError(400, 'Bad change');
      if (op.type === 'update' || op.type === 'add') {
        const values = op.type === 'add' ? op.student : op.set;
        if (!values || typeof values !== 'object' || Array.isArray(values)) throw new StoreError(400, 'Bad change');
        let s;
        if (op.type === 'add') {
          if (!str(values.name).trim()) throw new StoreError(400, 'A new student needs a name');
          s = { id: nextId++ };
          for (const [key, type] of Object.values(FIELDS)) s[key] = type === 'bool' ? false : '';
          s.study_status = 'In Study'; s.renewal_status = 'Not yet';
          root.students.push(s); byId.set(s.id, s); added.push(s.id);
        } else {
          s = findStudent(byId, op.id);
        }
        for (const [field, raw] of Object.entries(values)) {
          const value = checkValue(field, raw);
          const [key, type] = FIELDS[field];
          if (op.type === 'update') {
            const show = (v) => (type === 'bool' ? (asBool(v) ? 'Yes' : 'No') : str(v));
            record(root, s, LABEL[field], show(s[key]), show(value), at);
          }
          s[key] = value;
        }
        if (op.type === 'add') record(root, s, '', '', 'Student added', at);
      } else if (op.type === 'remove') {
        const s = findStudent(byId, op.id);
        root.students = root.students.filter((x) => x !== s);
        root.notes = root.notes.filter((n) => Number(n.student) !== Number(s.id));
        root.history = root.history.filter((h) => Number(h.student) !== Number(s.id));
        byId.delete(Number(s.id));
      } else if (op.type === 'note') {
        const s = findStudent(byId, op.id);
        const note = checkValue('notes', op.note).trim();
        if (!note) throw new StoreError(400, 'The note is empty');
        root.notes.push({ student: Number(s.id), at, note });
      } else if (op.type === 'settings') {
        for (const [k, v] of Object.entries(op.set || {})) {
          const spec = SETTINGS[k];
          if (!spec || !spec[1](v)) throw new StoreError(400, `Bad setting: ${k}`);
          root.settings[spec[0]] = String(v);
        }
      } else throw new StoreError(400, `Unknown change type: ${op.type}`);
    }
    root.next_id = nextId;
    // a file import keeps a copy of the file as it was, made only once every change has passed the checks
    let safety = null;
    if (safetyCopy === 'import' && exists()) { safety = path.join(dir, `renewal_backup_before_import_${stamp(when)}.json`); fs.copyFileSync(file, safety); }
    write(root, when);
    return { ids: added, safety: safety && path.basename(safety) };
  }

  function listBackups() {
    const folder = backupDir(read());
    if (!fs.existsSync(folder)) return [];
    return fs.readdirSync(folder).filter((n) => BACKUP_NAME.test(n)).sort((a, b) => fs.statSync(path.join(folder, b)).mtimeMs - fs.statSync(path.join(folder, a)).mtimeMs).map((name) => {
      const p = path.join(folder, name);
      let count = null;
      try { count = parseRoot(fs.readFileSync(p, 'utf8')).students.length; } catch { /* listed, but restore will refuse it */ }
      return { name, size: fs.statSync(p).size, modified: fs.statSync(p).mtime.toISOString(), count };
    });
  }

  function backupNow(when = new Date()) {
    if (!exists()) throw new StoreError(404, 'Nothing to back up yet');
    const folder = backupDir(read());
    fs.mkdirSync(folder, { recursive: true });
    const target = path.join(folder, `renewal_manual_${stamp(when)}.json`);
    fs.copyFileSync(file, target);
    return path.basename(target);
  }

  /** Replace the data with a backup, after saving a safety copy of what is there now. */
  function restore(name, when = new Date()) {
    if (!BACKUP_NAME.test(str(name))) throw new StoreError(400, 'Not a backup file name');
    const p = path.join(backupDir(read()), name);
    if (!fs.existsSync(p)) throw new StoreError(404, 'That backup no longer exists');
    const root = parseRoot(fs.readFileSync(p, 'utf8'));
    let safety = null;
    if (exists()) { safety = path.join(dir, `renewal_backup_before_restore_${stamp(when)}.json`); fs.copyFileSync(file, safety); }
    write(root, when);
    return { safety: safety && path.basename(safety), count: root.students.length };
  }

  /** Bring in a whole data file from Fares's app (or another copy). Refuses to replace students unless asked. */
  function importFile(sourceFile, { when = new Date(), replace = false } = {}) {
    const root = parseRoot(fs.readFileSync(sourceFile, 'utf8'));
    if (read().students.length && !replace) throw new StoreError(409, 'Siswa Global already has students');
    let safety = null;
    if (exists()) { safety = path.join(dir, `renewal_backup_before_import_${stamp(when)}.json`); fs.copyFileSync(file, safety); }
    write(root, when);
    return { safety: safety && path.basename(safety), count: root.students.length };
  }

  return { dir, file, exists, modified, read, apply, listBackups, backupNow, restore, importFile, dailyBackup };
}
