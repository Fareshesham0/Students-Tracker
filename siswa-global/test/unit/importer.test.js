// Import rules (ported from Fares's Importer.java, plus the agreed upgrades). Fake data only.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, test } from 'vitest';
import { readTable } from '../../src/import/readers.js';
import * as I from '../../src/import/importer.js';
import { checkCountry } from '../../vite.config.js';

const fixtures = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'fixtures');
const table = async (f) => (await readTable(f, fs.readFileSync(path.join(fixtures, f)))).sheets[0].rows;

describe('finding the header and matching columns', () => {
  test('the university export: header is row 3 and every column is understood', async () => {
    const rows = await table('university-clean.csv');
    const h = I.findHeaderRow(rows);
    expect(h).toBe(2);
    const m = I.detectColumns(rows[h]);
    expect(m).toMatchObject({
      studentId: 1, name: 2, country: 3, passportNumber: 4, gender: 5, intakeSemester: 6, intakeAdmission: 7, programme: 8,
      mode: 9, studyStatus: 10, address1: 11, address2: 12, city: 13, state: 14, postcode: 15, phone: 16, email: 17,
      personalEmail: 18, passportExpiry: 19, visaExpiry: 20,
    });
  });
  test('the broken file has no name column', async () => {
    const rows = await table('broken-no-header.csv');
    expect(I.detectColumns(rows[I.findHeaderRow(rows)]).name).toBeUndefined();
  });
  test('two columns for the same detail: the first is used, both are offered', () => {
    const headers = ['Name', 'Email', 'Phone', 'E-mail'];
    expect(I.detectColumns(headers).email).toBe(1);
    expect(I.columnChoices(headers).email).toEqual([1, 3]);
  });
});

describe('dates, like Fares\'s app (day before month)', () => {
  test.each([
    ['07/05/2028', '2028-05-07'], ['7/5/2028', '2028-05-07'], ['02/13/2027', '2027-02-13'], ['13-02-2027', '2027-02-13'],
    ['2028-05-07', '2028-05-07'], ['2028-05-07T00:00:00', '2028-05-07'], ['7 May 2028', '2028-05-07'], ['7 Sept 2028', '2028-09-07'],
    ['May 7, 2028', '2028-05-07'], ['September 7, 2028', '2028-09-07'], ['7 September 2028', '2028-09-07'],
    ['45658', '2025-01-01'], ['45658.75', '2025-01-01'],
    ['soon', 'soon'], ['31/02/2027', '31/02/2027'], ['', ''],
  ])('%s → %s', (input, out) => expect(I.parseDate(input)).toBe(out));
  test('intake columns show Excel dates as dd/mm/yyyy and keep other text', () => {
    expect(I.excelDateText('45658')).toBe('01/01/2025');
    expect(I.excelDateText('1 Oct 2025')).toBe('01/10/2025');
    expect(I.excelDateText('Feb 2024')).toBe('Feb 2024');
  });
});

describe('cleaning a row', () => {
  const headers = ['Name', 'Student ID', 'Gender', 'Student Status', 'Visa Expiry', 'Email', 'Renewal Status', 'Intake Admission'];
  const m = I.detectColumns(headers);
  const row = (...v) => I.normalizeRow(v, m);
  test('gender, study status words, application status flags and intake dates', () => {
    const s = row('Test Alpha', 'TA001', 'F', 'deferred', '07/05/2028', 'ta@example.edu', 'submitted', '45658');
    expect(s).toMatchObject({ gender: 'Female', studyStatus: 'Defer (NonMC)', visaExpiry: '2028-05-07', renewalStatus: 'Submitted to EMGS',
      documentsReceived: true, passportReceived: true, applicationSubmitted: true, renewalComplete: false, intakeAdmission: '01/01/2025' });
    expect(s._problems).toEqual([]);
  });
  test('UPGRADE: a date or email it cannot read is left out and listed', () => {
    const s = row('Test Alpha', 'TA001', '', '', 'soon', 'not-an-email', '', '');
    expect(s.visaExpiry).toBe('');
    expect(s.email).toBe('');
    expect(s._problems).toEqual(['Visa expiry "soon" is not a date', 'Email "not-an-email" is not an email address']);
  });
  test('UPGRADE: an unknown study status becomes a new status; a custom one already known is matched', () => {
    expect(row('A', '', '', 'PROBATION').studyStatus).toBe('Probation');
    expect(row('A', '', '', 'PROBATION')._newStatus).toBe('Probation');
    const known = I.normalizeRow(['A', '', '', 'on leave'], m, { knownStatuses: ['In Study', 'On Leave'] });
    expect(known.studyStatus).toBe('On Leave');
    expect(known._newStatus).toBeUndefined();
  });
  test('UPGRADE: ALL-CAPS names can be tidied, Malay name words stay small', () => {
    expect(I.titleCase('SALMA AL-AMRI')).toBe('Salma Al-Amri');
    expect(I.titleCase('AHMAD BIN ALI')).toBe('Ahmad bin Ali');
    expect(I.titleCase("RAJ A/L KUMAR O'NEIL")).toBe("Raj a/l Kumar O'Neil");
    expect(I.titleCase('Already Mixed case')).toBe('Already Mixed case');
  });
});

describe('UPGRADE: country spellings (server list of every country)', () => {
  test.each([
    ['Pakistan', 'Pakistan', 'same'], ['PAK', 'Pakistan', 'spelling'], ['Republic of Yemen (YE)', 'Yemen', 'spelling'],
    ['Malysia', 'Malaysia', 'typo'], ['Bangaldesh', 'Bangladesh', 'typo'], ['Indonesian', 'Indonesia', 'spelling'],
  ])('%s → %s (%s)', (text, name, how) => expect(checkCountry(text)).toMatchObject({ name, how }));
  test.each(['WAKANDA', 'xx', ''])('%s is not a country', (text) => expect(checkCountry(text)).toBeNull());
});

describe('preview and saving', () => {
  const headers = ['Name', 'Student ID', 'Visa Expiry', 'Passport No', 'Email', 'Citizenship', 'Student Status'];
  const m = I.detectColumns(headers);
  const saved = [
    { id: 1, name: 'Test Alpha', studentId: 'TA001', visaExpiry: '2027-01-01', passportNumber: 'P1', email: 'ta@example.edu', country: 'Pakistan', studyStatus: 'In Study', renewalStatus: 'Done' },
    { id: 2, name: 'Test Beta', studentId: 'TB002', visaExpiry: '2027-03-01', passportNumber: 'P2', email: 'tb@example.edu', country: 'Yemen', studyStatus: 'In Study' },
    { id: 3, name: 'Test Gamma', studentId: '', visaExpiry: '2027-05-01', passportNumber: 'P3', email: '', country: 'Egypt', studyStatus: 'Study Completed' },
  ];
  const country = (t) => checkCountry(t);
  const rows = [
    headers,
    ['Test Alpha', 'TA001', '01/01/2029', 'P1', 'ta@example.edu', 'Pakistan', 'In Study'], // later visa → update + next renewal
    ['Test Beta', 'TB002', '01/03/2027', 'P2', 'tb@example.edu', 'Yemen', 'In Study'], // same → duplicate
    ['TEST DELTA', 'TD004', '05/06/2028', 'P4', 'td@example.edu', 'Malysia', 'In Study'], // new, typo country, caps name
    ['', '', '01/01/2028', '', 'nameless@example.edu', 'Egypt', ''], // incomplete
    ['Test Delta', 'TD004', '05/06/2028', 'P4', 'td@example.edu', 'Malaysia', 'In Study'], // the same new student again in one file
    ['Test Beta', 'TB002', 'soon', 'P2', 'tb@example.edu', 'WAKANDA', 'In Study'], // bad date + unknown country never overwrite
    ['Test Gamma', '', '01/01/2030', 'P3', '', 'Egypt', ''], // finished student: update visa without starting a renewal
  ];
  const items = I.preview(rows, m, saved, { country, titleCaseNames: true });
  const byRow = Object.fromEntries(items.map((it) => [it.row, it]));

  test('statuses: Update, Duplicate, New, Incomplete', () => {
    expect(byRow[2].status).toBe('Update');
    expect(byRow[2].changes).toEqual({ visaExpiry: ['2027-01-01', '2029-01-01'] });
    expect(byRow[2].nextRenewal).toBe(true);
    expect(byRow[3].status).toBe('Duplicate');
    expect(byRow[4].status).toBe('New');
    expect(byRow[5].status).toBe('Incomplete');
    expect(byRow[5].missing).toEqual(['Name']);
    expect(byRow[6].status).toBe('Duplicate'); // the same new student twice in one file
  });
  test('upgrades show in the preview: name tidied, country fixed, problems listed', () => {
    expect(byRow[4].student.name).toBe('Test Delta');
    expect(byRow[4].countryFix).toEqual({ from: 'Malysia', to: 'Malaysia', typo: true });
    expect(byRow[7].problems).toEqual(['Visa expiry "soon" is not a date', 'Country "WAKANDA" is not on the map']);
    expect(byRow[7].status).toBe('Duplicate'); // nothing readable is different, so nothing is overwritten
  });
  test('a finished student gets the new visa date but no new renewal', () => {
    expect(byRow[8].status).toBe('Update');
    expect(byRow[8].nextRenewal).toBe(false);
  });
  test('planImport: adds, updates, next renewal reset; unticked and incomplete rows stay out', () => {
    const take = (it) => it.status !== 'Incomplete';
    const plan = I.planImport(items, take);
    expect(plan).toMatchObject({ added: 1, updated: 2, renewals: 1 });
    const add = plan.ops.find((o) => o.type === 'add');
    expect(add.student).toMatchObject({ name: 'Test Delta', studentId: 'TD004', country: 'Malaysia', visaExpiry: '2028-06-05', renewalStatus: 'Not yet' });
    expect(Object.keys(add.student).some((k) => k.startsWith('_'))).toBe(false);
    const upd = plan.ops.find((o) => o.type === 'update' && o.id === 1);
    expect(upd.set).toMatchObject({ visaExpiry: '2029-01-01', renewalStatus: 'Not yet', renewalComplete: false, emailSent: false, archived: false });
    expect(I.planImport(items, () => false).ops).toEqual([]);
    expect(I.planImport(items).added).toBe(1); // even when ticked, an incomplete row with no name is never added
  });
  test('a file with no student rows explains itself', () => {
    expect(() => I.preview([headers], m, saved)).toThrow(/header row and student data/);
    expect(() => I.preview([headers, ['', '', '', '', '', '', '']], m, saved)).toThrow(/No student rows/);
  });
});

describe('the fake university files import cleanly', () => {
  test.each(['university-clean.csv', 'university-messy.csv'])('%s', async (f) => {
    const rows = await table(f);
    const h = I.findHeaderRow(rows);
    const items = I.preview(rows.slice(h), I.detectColumns(rows[h]), [], { country: checkCountry });
    expect(items.length).toBeGreaterThan(20);
    expect(items.filter((it) => it.status === 'New').length).toBeGreaterThan(20);
    const plan = I.planImport(items);
    expect(plan.added).toBe(items.filter((it) => it.status === 'New' || (it.status === 'Incomplete' && it.student.name)).length);
  });
});
