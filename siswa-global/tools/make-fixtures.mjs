// Writes FAKE import fixtures in the university export layout (title line, blank line, header row),
// built from the seeded demo generator. No real student data.
// Usage (from siswa-global): npm run fixtures
// Dates are relative to the day it runs; re-run only when the fixtures need to change.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { generateStudents } from '../src/data.js';

const outDir = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'test', 'fixtures');
export const HEADER = ['NO', 'STUDENT ID', 'STUDENT NAME', 'CITIZENSHIP STS', 'PASSPORT NO', 'GENDER', 'INTAKE SEMESTER', 'INTAKE ADMISSION',
  'PROGRAMME TITLE', 'MODE', 'STUDENT STATUS', 'ADDRESS01', 'ADDRESS02', 'CITY', 'STATE', 'POSTCODE', 'HP NUMBER',
  'EMAIL ADD', 'EMAIL1 ADD', 'Passport Expiry Dat', 'Visa Expiry Date'];
const TITLE = 'LIST OF INTERNATIONAL STUDENTS (TEST DATA - NOT REAL)';

const cell = (v) => { const s = String(v ?? ''); return /[",\r\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s; };
const line = (cells) => cells.map(cell).join(',');
const dmy = (isoDate) => { const [y, m, d] = isoDate.split('-'); return `${d}/${m}/${y}`; };
const upper = (s) => s.toUpperCase();

function row(s, no, over = {}) {
  const r = {
    no, id: s.studentId, name: upper(s.name), country: upper(s.country), passport: s.passportNumber, gender: upper(s.gender),
    semester: s.intakeSemester, admission: s.intakeAdmission, programme: upper(s.programme), mode: s.mode, status: s.studyStatus,
    a1: `No. ${10 + no}, Jalan Ujian ${no % 9}`, a2: 'Taman Contoh', city: 'Kuala Lumpur', state: 'WP Kuala Lumpur', postcode: '50000',
    phone: s.phone, email: s.email, email1: s.personalEmail, passportExpiry: s.passportExpiry, visaExpiry: s.visaExpiry,
    ...over,
  };
  return line([r.no, r.id, r.name, r.country, r.passport, r.gender, r.semester, r.admission, r.programme, r.mode, r.status,
    r.a1, r.a2, r.city, r.state, r.postcode, r.phone, r.email, r.email1, r.passportExpiry, r.visaExpiry]);
}

const students = generateStudents(101);
const head = [line([TITLE]), '', line(HEADER)];

// 1. clean: 40 well-formed rows
const clean = [...head, ...students.slice(0, 40).map((s, i) => row(s, i + 1))];

// 2. messy: real-world problems the importer must survive
const m = students.slice(40, 70);
const messyRows = m.map((s, i) => row(s, i + 1));
const set = (i, over) => { messyRows[i] = row(m[i], i + 1, over); };
set(0, { country: '' });                                        // blank citizenship
set(1, { country: 'WAKANDA' });                                 // unknown country
set(2, { country: 'Indonesian' });                              // nationality instead of country
set(3, { country: 'Iran (Islamic Republic of)' });              // official long name
set(4, { visaExpiry: dmy(m[4].visaExpiry), passportExpiry: dmy(m[4].passportExpiry) }); // dd/mm/yyyy dates
set(5, { visaExpiry: 'Pending EMGS' });                         // free-text date
set(6, { visaExpiry: '' });                                     // blank visa date
set(7, { a1: 'No. 5, Jalan Satu, Seksyen 2', name: 'O\'BRIEN, TEST "TJ"' }); // commas and quotes inside cells
set(8, { id: m[9].studentId });                                 // duplicate student ID (same as next row)
set(10, { name: '   ', id: '' });                               // empty name and ID: should be rejected
set(11, { name: '=HYPERLINK("http://example.invalid","click")' }); // formula injection payload
set(12, { name: '<img src=x onerror=alert(1)>' });              // HTML injection payload
set(13, { status: 'studying' });                                // non-standard study status
const messy = '﻿' + [...head, ...messyRows, ',,,,,,,,,,,,,,,,,,,,'].join('\r\n') + '\r\n'; // BOM, CRLF, trailing empty row

// 3. broken: no recognisable header row at all
const broken = ['some,random,columns', '1,2,3', 'a,b,c'].join('\n') + '\n';

fs.mkdirSync(outDir, { recursive: true });
fs.writeFileSync(path.join(outDir, 'university-clean.csv'), clean.join('\n') + '\n');
fs.writeFileSync(path.join(outDir, 'university-messy.csv'), messy);
fs.writeFileSync(path.join(outDir, 'broken-no-header.csv'), broken);
console.log(`fixtures written: clean 40 rows, messy ${messyRows.length} rows, broken`);
