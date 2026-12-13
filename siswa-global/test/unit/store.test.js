// The data store (server/store.mjs). Every test uses its own temporary folder: never real data.
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { afterEach, describe, expect, it } from 'vitest';
import { createStore, parseRoot, StoreError, writeAtomic } from '../../server/store.mjs';

const dirs = [];
const tmp = () => { const d = fs.mkdtempSync(path.join(os.tmpdir(), 'sm-store-')); dirs.push(d); return d; };
afterEach(() => { while (dirs.length) fs.rmSync(dirs.pop(), { recursive: true, force: true }); });

const day = (n) => new Date(2026, 11, n, 10, 0, 0);
const raw = (store) => JSON.parse(fs.readFileSync(store.file, 'utf8'));
const err = (fn) => { try { fn(); } catch (e) { return e; } throw new Error('expected an error'); };

describe('store: adding and editing', () => {
  it('starts empty when there is no file, and adds a student in the desktop app layout', () => {
    const store = createStore({ dir: tmp() });
    expect(store.read().students).toEqual([]);
    const { ids } = store.apply([{ type: 'add', student: { name: 'Test Student', studentId: 'T001', country: 'Indonesia', visaExpiry: '2027-01-31', onlinePayment: true } }], { base: 0 });
    expect(ids).toEqual([1]);
    const root = raw(store);
    expect(root.format).toBe('student-renewal-reminders');
    expect(root.next_id).toBe(2);
    expect(root.students[0]).toMatchObject({ id: 1, name: 'Test Student', student_id: 'T001', country: 'Indonesia', visa_expiry: '2027-01-31', online_payment: true, study_status: 'In Study', renewal_status: 'Not yet', email_sent: false });
    expect(root.history.at(-1)).toMatchObject({ student: 1, new: 'Student added' });
  });

  it('records each changed field in the history with old and new values, like the desktop app', () => {
    const store = createStore({ dir: tmp() });
    store.apply([{ type: 'add', student: { name: 'A' } }], { base: 0 });
    store.apply([{ type: 'update', id: 1, set: { renewalStatus: 'Collected', emailSent: true, name: 'A' } }], { base: store.modified() });
    const h = raw(store).history.filter((x) => x.field);
    expect(h).toEqual([
      expect.objectContaining({ field: 'Application status', old: 'Not yet', new: 'Collected', name: 'A' }),
      expect.objectContaining({ field: 'Email sent', old: 'No', new: 'Yes' }),
    ]); // unchanged name: no entry
  });

  it('keeps fields it does not know about (written by other versions)', () => {
    const dir = tmp();
    fs.writeFileSync(path.join(dir, 'renewal_data.json'), JSON.stringify({ students: [{ id: 4, name: 'B', future_field: 'keep me' }], settings: { theme: 'dark' }, extra: [1] }));
    const store = createStore({ dir });
    store.apply([{ type: 'update', id: 4, set: { notes: 'hi' } }], { base: store.modified() });
    const root = raw(store);
    expect(root.students[0]).toMatchObject({ id: 4, future_field: 'keep me', notes: 'hi' });
    expect(root.settings.theme).toBe('dark');
    expect(root.extra).toEqual([1]);
    expect(root.next_id).toBe(5);
  });

  it('adds notes and settings', () => {
    const store = createStore({ dir: tmp() });
    store.apply([{ type: 'add', student: { name: 'A' } }, { type: 'note', id: 1, note: '  called today ' }, { type: 'settings', set: { reminderMonths: 6 } }], { base: 0 });
    const root = raw(store);
    expect(root.notes).toEqual([expect.objectContaining({ student: 1, note: 'called today' })]);
    expect(root.settings.visa_reminder_months).toBe('6');
  });

  it('removes a student with their notes and history', () => {
    const store = createStore({ dir: tmp() });
    store.apply([{ type: 'add', student: { name: 'A' } }, { type: 'add', student: { name: 'B' } }, { type: 'note', id: 1, note: 'x' }], { base: 0 });
    store.apply([{ type: 'remove', id: 1 }], { base: store.modified() });
    const root = raw(store);
    expect(root.students.map((s) => s.name)).toEqual(['B']);
    expect(root.notes).toEqual([]);
    expect(root.history.every((h) => h.student === 2)).toBe(true);
    expect(root.next_id).toBe(3); // ids are never reused
  });
});

describe('store: refuses bad input and saves nothing', () => {
  const cases = [
    ['unknown field', [{ type: 'update', id: 1, set: { isAdmin: true } }], 400],
    ['wrong type', [{ type: 'update', id: 1, set: { emailSent: 'yes' } }], 400],
    ['text too long', [{ type: 'update', id: 1, set: { name: 'x'.repeat(301) } }], 400],
    ['unknown student', [{ type: 'update', id: 99, set: { name: 'x' } }], 404],
    ['add without name', [{ type: 'add', student: { country: 'X' } }], 400],
    ['bad setting', [{ type: 'settings', set: { reminderMonths: 99 } }], 400],
    ['unknown op', [{ type: 'drop' }], 400],
  ];
  for (const [label, ops, status] of cases) {
    it(label, () => {
      const store = createStore({ dir: tmp() });
      store.apply([{ type: 'add', student: { name: 'A' } }], { base: 0 });
      const before = fs.readFileSync(store.file, 'utf8');
      const e = err(() => store.apply([{ type: 'update', id: 1, set: { notes: 'first' } }, ...ops], { base: store.modified() }));
      expect(e).toBeInstanceOf(StoreError);
      expect(e.status).toBe(status);
      expect(fs.readFileSync(store.file, 'utf8')).toBe(before); // all or nothing
    });
  }

  it('empty change list', () => {
    expect(err(() => createStore({ dir: tmp() }).apply([])).status).toBe(400);
  });

  it('refuses a save based on an older copy of the file (409)', () => {
    const store = createStore({ dir: tmp() });
    store.apply([{ type: 'add', student: { name: 'A' } }], { base: 0 });
    const old = store.modified();
    const t = new Date(Date.now() + 5000);
    fs.utimesSync(store.file, t, t); // someone else saved
    expect(err(() => store.apply([{ type: 'update', id: 1, set: { name: 'B' } }], { base: old })).status).toBe(409);
  });

  it('rejects files that are not data files', () => {
    expect(() => parseRoot('not json')).toThrow(StoreError);
    expect(() => parseRoot('{"students": 3}')).toThrow(StoreError);
    expect(parseRoot('﻿{"students": []}').students).toEqual([]);
  });
});

describe('store: safe saving', () => {
  it('a crash while writing leaves the old file intact', () => {
    const store = createStore({ dir: tmp() });
    store.apply([{ type: 'add', student: { name: 'A' } }], { base: 0 });
    const before = fs.readFileSync(store.file, 'utf8');
    // make the temp file impossible to create: a folder with its name
    fs.mkdirSync(`${store.file}.tmp`);
    expect(() => store.apply([{ type: 'update', id: 1, set: { name: 'B' } }], { base: store.modified() })).toThrow();
    expect(fs.readFileSync(store.file, 'utf8')).toBe(before);
  });

  it('writeAtomic leaves no temp file behind', () => {
    const dir = tmp(), f = path.join(dir, 'x.json');
    writeAtomic(f, '{"a":1}');
    expect(fs.readdirSync(dir)).toEqual(['x.json']);
  });
});

describe('store: backups', () => {
  it('makes one automatic backup per day, before the first save of that day', () => {
    const store = createStore({ dir: tmp() });
    store.apply([{ type: 'add', student: { name: 'A' } }], { base: 0, when: day(1) }); // no file yet: nothing to back up
    expect(store.listBackups()).toEqual([]);
    store.apply([{ type: 'update', id: 1, set: { name: 'B' } }], { base: store.modified(), when: day(2) });
    store.apply([{ type: 'update', id: 1, set: { name: 'C' } }], { base: store.modified(), when: day(2) });
    const list = store.listBackups();
    expect(list.map((b) => b.name)).toEqual(['renewal_auto_20261202.json']);
    const saved = JSON.parse(fs.readFileSync(path.join(store.dir, 'backups', list[0].name), 'utf8'));
    expect(saved.students[0].name).toBe('A'); // the state before that day's changes
  });

  it('keeps only the newest N automatic backups', () => {
    const store = createStore({ dir: tmp(), backupKeep: 3 });
    store.apply([{ type: 'add', student: { name: 'A' } }], { base: 0, when: day(1) });
    for (let d = 2; d <= 7; d++) store.apply([{ type: 'update', id: 1, set: { name: `N${d}` } }], { base: store.modified(), when: day(d) });
    expect(fs.readdirSync(path.join(store.dir, 'backups')).sort()).toEqual(['renewal_auto_20261205.json', 'renewal_auto_20261206.json', 'renewal_auto_20261207.json']);
  });

  it('backs up by hand and restores, keeping a safety copy of the current data', () => {
    const store = createStore({ dir: tmp() });
    store.apply([{ type: 'add', student: { name: 'Before' } }], { base: 0 });
    const name = store.backupNow(day(3));
    store.apply([{ type: 'update', id: 1, set: { name: 'After' } }], { base: store.modified() });
    const r = store.restore(name, day(4));
    expect(r.count).toBe(1);
    expect(raw(store).students[0].name).toBe('Before');
    expect(JSON.parse(fs.readFileSync(path.join(store.dir, r.safety), 'utf8')).students[0].name).toBe('After');
  });

  it('restore only accepts backup file names from the backup folder', () => {
    const store = createStore({ dir: tmp() });
    store.apply([{ type: 'add', student: { name: 'A' } }], { base: 0 });
    expect(err(() => store.restore('../renewal_data.json')).status).toBe(400);
    expect(err(() => store.restore('renewal_auto_20200101.json')).status).toBe(404);
  });
});

describe("store: importing a file from Fares's app", () => {
  it('copies it into an empty Siswa Global, and refuses to overwrite students unless asked', () => {
    const src = path.join(tmp(), 'renewal_data.json');
    fs.writeFileSync(src, JSON.stringify({ format: 'student-renewal-reminders', students: [{ id: 1, name: 'From Fares' }], history: [], notes: [], settings: {} }));
    const store = createStore({ dir: tmp() });
    expect(store.importFile(src).count).toBe(1);
    expect(raw(store).students[0].name).toBe('From Fares');
    expect(err(() => store.importFile(src)).status).toBe(409);
    const r = store.importFile(src, { replace: true });
    expect(fs.existsSync(path.join(store.dir, r.safety))).toBe(true);
  });
});
