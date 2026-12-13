// Import rules, ported from Fares's Importer.java (3.1) so a file imports the same way in both apps:
// find the header row, match columns by name, clean each row, then compare with the saved students.
import * as D from '../data.js';

/** Fields the user can map a column to, in the order Fares's app lists them. */
export const FIELD_CHOICES = [
  ['name', 'Student name *'], ['studentId', 'Student ID'], ['country', 'Country'], ['email', 'Email'],
  ['personalEmail', 'Personal email'], ['phone', 'Phone / HP number'], ['visaExpiry', 'Visa expiry date'], ['passportNumber', 'Passport number'],
  ['passportExpiry', 'Passport expiry date'], ['studyStatus', 'Student status'], ['gender', 'Gender'],
  ['intakeSemester', 'Intake semester'], ['intakeAdmission', 'Intake admission'], ['programme', 'Programme title'], ['mode', 'Mode'],
  ['address1', 'Address 1'], ['address2', 'Address 2'], ['city', 'City'], ['state', 'State'], ['postcode', 'Postcode'],
  ['homeAddress', 'Home address (one line)'], ['notes', 'Notes'], ['renewalStatus', 'Application status'], ['onlinePayment', 'Online payment'],
];

/** Details an import may change on a saved student (Fares's PROFILE_FIELDS). */
export const PROFILE_FIELDS = ['name', 'studentId', 'country', 'email', 'personalEmail', 'phone', 'visaExpiry', 'passportNumber', 'passportExpiry',
  'studyStatus', 'gender', 'intakeSemester', 'intakeAdmission', 'programme', 'mode', 'address1', 'address2', 'city', 'state', 'postcode', 'notes'];
export const LABELS = {
  name: 'Name', studentId: 'Student ID', country: 'Country', email: 'Email', phone: 'Phone', visaExpiry: 'Visa expiry',
  passportNumber: 'Passport number', passportExpiry: 'Passport expiry', studyStatus: 'Study status', homeAddress: 'Home address', notes: 'Notes',
  personalEmail: 'Personal email', gender: 'Gender', intakeSemester: 'Intake semester', intakeAdmission: 'Intake admission',
  programme: 'Programme', mode: 'Mode', address1: 'Address 1', address2: 'Address 2', city: 'City', state: 'State', postcode: 'Postcode',
};

const HEADERS = new Map(Object.entries({
  name: 'name student studentname fullname studentfullname',
  studentId: 'studentid studentidnumber idnumber id studentnumber studentno matricnumber matricno',
  email: 'email emailadd emailaddress studentemail unikl uniklemail',
  personalEmail: 'email1add email1 personalemail emailpersonal otheremail',
  gender: 'gender sex',
  intakeSemester: 'intakesemester semester intake',
  intakeAdmission: 'intakeadmission admission admissionintake',
  programme: 'programmetitle programme program programtitle course',
  mode: 'mode modeofstudy',
  address1: 'address01 address1 addressline1 addressline01',
  address2: 'address02 address2 addressline2 addressline02',
  city: 'city town',
  state: 'state province',
  postcode: 'postcode postalcode zip zipcode',
  phone: 'phone telephone mobile contact extension ext hpnumber hp hpno handphone mobilenumber',
  visaExpiry: 'visaexpiry visaexpiration visaend visaenddate visaexpirydate expirydate expirationdate',
  passportNumber: 'passportnumber passportno passportnum travel_document_number',
  notes: 'notes note comments',
  studyStatus: 'studentstatus studystatus studyphase educationstatus academicstatus enrollmentstatus programstatus',
  homeAddress: 'homeaddress address residentialaddress studentaddress permanentaddress',
  country: 'country nationality homecountry countryoforigin citizenship citizenshipsts nation countryname origin countrynationality nationalitycountry',
  passportExpiry: 'passportexpiry passportexpirydate passportexpirydat passportexpiration passportexpirationdate passportvalidity passportvaliduntil passportvalidto',
  renewalStatus: 'renewalstatus renewalprogress progress',
  emailSent: 'emailstatus emailsent emailsentstatus',
  emailSentDate: 'emailsentdate',
  documentsReceived: 'documentsreceived',
  passportReceived: 'passportreceived',
  applicationSubmitted: 'applicationsubmitted',
  renewalComplete: 'renewalcomplete',
  passportReturned: 'passportreturned passportgiventostudent',
  onlinePayment: 'onlinepayment paidonline onlinepaid paymentonline onlinepay',
  archived: 'archived isarchived',
  checklistPassportReceived: 'checklistpassportreceived passportdocumentreceived originalpassportreceived',
  photoReceived: 'visacopyreceived visacopy photoreceived photo photodocumentreceived',
  formsReceived: 'attendanceslipreceived attendanceslip formsreceived formreceived forms renewalformsreceived',
  otherDocumentsReceived: 'otherdocumentsreceived otherdocsreceived otherdocuments',
  customMissingDocuments: 'missingdocuments custommissingdocuments additionalmissingdocuments',
  lastResultReceived: 'lastresultreceived lastresult finalresultreceived',
}).map(([k, v]) => [k, new Set(v.split(' '))]));

const BOOLEAN_FIELDS = new Set(['emailSent', 'documentsReceived', 'passportReceived', 'applicationSubmitted', 'renewalComplete', 'passportReturned',
  'archived', 'checklistPassportReceived', 'photoReceived', 'formsReceived', 'otherDocumentsReceived', 'lastResultReceived', 'onlinePayment']);

const nz = (v) => (v == null ? '' : String(v));
export const cleanHeader = (v) => nz(v).toLowerCase().replace(/[^a-z0-9]/g, '');
export const norm = (v) => nz(v).replace(/\s+/g, ' ').trim().toLowerCase();

/** Every column that could hold each detail: { field: [columnIndex, ...] }. */
export function columnChoices(headers) {
  const out = {};
  headers.forEach((h, i) => {
    const key = cleanHeader(h);
    for (const [field, aliases] of HEADERS) if (aliases.has(key)) { (out[field] ||= []).push(i); break; }
  });
  return out;
}
/** Guesses which column holds which detail: { field: columnIndex }. When two columns match, the first is used
 *  and the preview offers the other (an upgrade: Fares's app silently used the last one). */
export function detectColumns(headers) {
  return Object.fromEntries(Object.entries(columnChoices(headers)).map(([f, cols]) => [f, cols[0]]));
}

/** Exports often have a title line and a blank line before the header: pick the best-looking row of the first 15. */
export function findHeaderRow(rows) {
  let best = 0, bestScore = -1;
  for (let i = 0; i < Math.min(rows.length, 15); i++) {
    const m = detectColumns((rows[i] || []).map((c) => nz(c).trim()));
    const score = Object.keys(m).length + ('name' in m ? 3 : 0);
    if (score > bestScore) { bestScore = score; best = i; }
  }
  return best;
}

// ---------------------------------------------------------------- dates (Util.parseDate)
const MONTHS = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec'];
const FULL_MONTHS = ['january', 'february', 'march', 'april', 'may', 'june', 'july', 'august', 'september', 'october', 'november', 'december'];
const pad = (n) => String(n).padStart(2, '0');
function ymd(y, m, d) {
  y = +y; m = +m; d = +d;
  if (!(m >= 1 && m <= 12 && d >= 1 && d <= 31 && y >= 1 && y <= 9999)) return null;
  const t = new Date(Date.UTC(y, m - 1, d));
  if (t.getUTCFullYear() !== y || t.getUTCMonth() !== m - 1 || t.getUTCDate() !== d) return null;
  return `${String(y).padStart(4, '0')}-${pad(m)}-${pad(d)}`;
}
const monthNo = (name, full) => {
  const n = name.toLowerCase();
  const i = full ? FULL_MONTHS.indexOf(n) : MONTHS.indexOf(n);
  return i < 0 ? null : i + 1;
};

/** Many date spellings (and Excel serial numbers) become yyyy-mm-dd; day comes before month like in Malaysia. Unknown text is kept. */
export function parseDate(value) {
  if (value == null || !String(value).trim()) return '';
  let s = String(value).trim();
  if (/^\d+(\.\d+)?$/.test(s)) {
    const serial = Number(s);
    if (serial > 20000 && serial < 80000) {
      const t = new Date(Date.UTC(1899, 11, 30) + Math.floor(serial) * 864e5);
      return `${t.getUTCFullYear()}-${pad(t.getUTCMonth() + 1)}-${pad(t.getUTCDate())}`;
    }
  }
  if (s.length > 10 && /^\d{4}-\d{2}-\d{2}[T ]/.test(s)) s = s.slice(0, 10);
  s = s.replace(/\bSept\b/i, 'Sep'); // Fares's app replaced 'Sept' inside 'September' too, so full September dates failed
  const tries = [
    [/^(\d{4})-(\d{1,2})-(\d{1,2})$/, (m) => ymd(m[1], m[2], m[3])],
    [/^(\d{1,2})\/(\d{1,2})\/(\d{4})$/, (m) => ymd(m[3], m[2], m[1]) || ymd(m[3], m[1], m[2])],
    [/^(\d{1,2})-(\d{1,2})-(\d{4})$/, (m) => ymd(m[3], m[2], m[1]) || ymd(m[3], m[1], m[2])],
    [/^(\d{1,2}) ([A-Za-z]{3}) (\d{4})$/, (m) => monthNo(m[2]) && ymd(m[3], monthNo(m[2]), m[1])],
    [/^([A-Za-z]{3}) (\d{1,2}), (\d{4})$/, (m) => monthNo(m[1]) && ymd(m[3], monthNo(m[1]), m[2])],
    [/^([A-Za-z]{4,9}) (\d{1,2}), (\d{4})$/, (m) => monthNo(m[1], true) && ymd(m[3], monthNo(m[1], true), m[2])],
    [/^(\d{1,2}) ([A-Za-z]{4,9}) (\d{4})$/, (m) => monthNo(m[2], true) && ymd(m[3], monthNo(m[2], true), m[1])],
  ];
  for (const [re, fn] of tries) { const m = re.exec(s); if (m) { const r = fn(m); if (r) return r; } }
  return s;
}
const isIsoDate = (v) => /^\d{4}-\d{2}-\d{2}$/.test(v);

/** Intake columns: Excel serials and "1 Oct 2025" become dd/mm/yyyy; other text is kept as written (Util.excelDateText). */
export function excelDateText(v) {
  const t = nz(v).trim();
  if (/^\d{1,2} [A-Za-z]{3,9} \d{4}$/.test(t) || /^\d{5}(\.\d+)?$/.test(t)) {
    const d = parseDate(t);
    if (isIsoDate(d)) return `${d.slice(8)}/${d.slice(5, 7)}/${d.slice(0, 4)}`;
  }
  return nz(v);
}

/** Matches a typed or old study status to the list ("" when unknown). */
export function migrateStudyStatus(v) {
  const n = nz(v).toLowerCase().replace(/[^a-z0-9]/g, '');
  if (!n) return '';
  for (const s of D.STUDY_STATUSES) if (s.toLowerCase().replace(/[^a-z0-9]/g, '') === n) return s;
  const map = {
    'In Study': ['studying', 'study', 'active', 'instudy'],
    'Defer (NonMC)': ['defer', 'deferred', 'ondeferment', 'defernonmc', 'nonmc'],
    'Deferred (UnReg)': ['deferunreg', 'unreg', 'deferredunreg'],
    'VIVA (PG)': ['viva', 'vivapg'],
    'Extended VIVA (PG)': ['extendedviva', 'extendedvivapg'],
    'Study Completed': ['completed', 'complete', 'graduated', 'finished', 'studycomplete'],
    Quitted: ['quit', 'withdrawn', 'left', 'droppedout', 'discontinued'],
  };
  for (const [status, words] of Object.entries(map)) if (words.includes(n)) return status;
  return '';
}

const yes = (raw) => ['yes', 'y', 'true', '1', 'sent', 'complete', 'completed'].includes(raw.toLowerCase());
const STAGE_WORDS = {
  'not yet': 'Not yet', 'not due': 'Not yet', 'not due yet': 'Not yet',
  'waiting for documents': 'Waiting for documents', 'waiting for docs': 'Waiting for documents',
  collected: 'Collected', 'documents collected': 'Collected',
  'submitted to emgs': 'Submitted to EMGS', submitted: 'Submitted to EMGS',
  'emgs request passport': 'EMGS request passport', 'emgs requested passport': 'EMGS request passport', 'request passport': 'EMGS request passport',
  'emgs issue': 'EMGS issue', 'emgs issued': 'EMGS issue', 'emgs issued visa': 'EMGS issue',
  done: 'Done', 'renewal complete': 'Done', complete: 'Done',
};

export const EMAIL_RE = /^[^\s@,;<>]+@[^\s@,;<>]+\.[^\s@,;<>]{2,}$/;
const tidySpaces = (v) => nz(v).replace(/\s+/g, ' ').trim();
const LOWER_WORDS = new Set(['bin', 'binti', 'bte', 'bt', 'a/l', 'a/p', 'van', 'von', 'de', 'da', 'del', 'el']);
/** 'SALMA AL-AMRI' → 'Salma Al-Amri', 'AHMAD BIN ALI' → 'Ahmad bin Ali'. Names that already use small letters are kept. */
export function titleCase(name) {
  const t = tidySpaces(name);
  if (!t || /[a-z]/.test(t)) return t;
  return t.toLowerCase().split(' ').map((w, i) => (i > 0 && LOWER_WORDS.has(w) ? w : w.replace(/(^|[-'’(])(\p{L})/gu, (_, a, b) => a + b.toUpperCase()))).join(' ');
}

/**
 * One file row → a student object (camelCase fields, same as the app). Only mapped fields are set.
 * Upgrades on Fares's rules: a date or email that can't be read is left out and listed in s._problems
 * (s._bad says which fields, so a good saved value is never overwritten), and an unknown study status is kept as a new status.
 */
export function normalizeRow(values, mapping, { knownStatuses = D.STUDY_STATUSES } = {}) {
  const s = { studyStatus: '', renewalStatus: '', _problems: [], _bad: new Set() };
  const bad = (field, raw, why) => { s._problems.push(`${LABELS[field] || field} "${raw}" ${why}`); s._bad.add(field); };
  for (const [field, idx] of Object.entries(mapping)) {
    if (idx == null || idx < 0) continue;
    const raw = nz(values[idx]).trim();
    if (field.endsWith('Expiry') || field === 'emailSentDate') {
      const d = parseDate(raw);
      if (d && !isIsoDate(d)) { bad(field, raw, 'is not a date'); s[field] = ''; } else s[field] = d;
    } else if (field === 'email' || field === 'personalEmail') {
      if (raw && !EMAIL_RE.test(raw)) { bad(field, raw, 'is not an email address'); s[field] = ''; } else s[field] = raw;
    } else if (field === 'studyStatus') {
      const known = migrateStudyStatus(raw) || knownStatuses.find((k) => norm(k) === norm(raw)) || '';
      if (known || !raw) s.studyStatus = known;
      else { s.studyStatus = titleCase(raw).slice(0, 60); s._newStatus = s.studyStatus; }
    }
    else if (BOOLEAN_FIELDS.has(field)) s[field] = yes(raw);
    else if (field === 'renewalStatus') s.renewalStatus = STAGE_WORDS[raw.toLowerCase()] || '';
    else if (field === 'intakeAdmission' || field === 'intakeSemester') s[field] = excelDateText(raw);
    else if (field === 'gender') { const g = raw.toLowerCase(); s.gender = g.startsWith('f') ? 'Female' : g.startsWith('m') ? 'Male' : ''; }
    else if (field === 'homeAddress') s.address1 = raw;
    else s[field] = raw;
  }
  for (const f of PROFILE_FIELDS) if (s[f] == null) s[f] = '';
  if (s.renewalStatus) D.applyStatusFlags(s, s.renewalStatus);
  else s.renewalStatus = s.renewalComplete ? 'Done' : s.applicationSubmitted ? 'Submitted to EMGS' : s.documentsReceived && s.passportReceived ? 'Collected' : 'Not yet';
  return s;
}

const passportKey = (v) => norm(v).replace(/ /g, '');
export const identity = (name, visa, passport) => `${norm(name)}|${parseDate(visa)}|${passportKey(passport)}`;

/** The saved student this row is about: same Student ID, or same name with no conflicting passport / ID. */
export function findExisting(st, records) {
  const sid = norm(st.studentId);
  if (sid) { const r = records.find((x) => norm(x.studentId) === sid); if (r) return r; }
  const name = norm(st.name);
  if (!name) return null;
  const sameName = records.filter((r) => norm(r.name) === name);
  const passport = passportKey(st.passportNumber);
  if (passport) {
    const hits = sameName.filter((r) => passportKey(r.passportNumber) === passport);
    if (hits.length === 1) return hits[0];
  }
  if (sameName.length === 1) {
    const o = sameName[0], op = passportKey(o.passportNumber), oid = norm(o.studentId);
    if ((!passport || !op || passport === op) && (!sid || !oid || sid === oid)) return o;
  }
  return null;
}

/** { field: [old, new] } for the details the file has a different (non-empty, readable) value for.
 *  A name that differs only in capitals is not a change. */
export function changes(st, record) {
  const out = {};
  for (const f of PROFILE_FIELDS) {
    if (st._bad?.has(f)) continue;
    const n = nz(st[f]).trim(), o = nz(record[f]).trim();
    if (!n || n === o || (f === 'name' && norm(n) === norm(o))) continue;
    out[f] = [o, n];
  }
  return out;
}

/** A later visa expiry for a still-studying student starts their next renewal. */
export function startsNextRenewal(record, ch) {
  const v = ch.visaExpiry;
  if (!v || D.finished(record)) return false;
  const a = D.asDate(v[0]), b = D.asDate(v[1]);
  return !!(a && b && b > a);
}

export class ImportRuleError extends Error {}

/**
 * Compares the file with the saved students.
 * rows: the table with the header first; mapping: { field: column }.
 * options: updateExisting; knownStatuses; titleCaseNames; country(text) → { name, code, how: same|spelling|typo } | null.
 * Each item: { row, student, status: New | Update | Duplicate | Incomplete, missing[], problems[], countryFix, newStatus,
 *   match, changes, nextRenewal }.
 */
export function preview(rows, mapping, records, { updateExisting = true, knownStatuses, titleCaseNames = false, country = null } = {}) {
  if (rows.length < 2) throw new ImportRuleError("I couldn't find a table with a header row and student data.");
  const mapped = [];
  rows.slice(1).forEach((r, i) => {
    const s = normalizeRow(r || [], mapping, { knownStatuses });
    if (!(s.name || s.email)) return;
    if (titleCaseNames && s.name) s.name = titleCase(s.name);
    let countryFix = null;
    if (country && s.country) {
      const c = country(s.country);
      if (!c) { s._problems.push(`Country "${s.country}" is not on the map`); s._bad.add('country'); }
      else if (c.how !== 'same') { countryFix = { from: s.country, to: c.name, typo: c.how === 'typo' }; s.country = c.name; }
    }
    mapped.push({ row: i + 2, student: s, countryFix });
  });
  if (!mapped.length) throw new ImportRuleError('No student rows found. Include a Name or Student column and a Visa Expiry column.');
  const live = records.filter((r) => r);
  const known = new Set(live.map((r) => identity(r.name, r.visaExpiry, r.passportNumber)));
  return mapped.map(({ row, student: st, countryFix }) => {
    const it = { row, student: st, status: 'New', missing: [], problems: st._problems, countryFix, newStatus: st._newStatus || '', match: null, changes: {}, nextRenewal: false };
    if (!st.name) it.missing.push('Name');
    const match = updateExisting && st.name ? findExisting(st, live) : null;
    const sid = norm(st.studentId);
    const sameId = sid ? live.find((r) => norm(r.studentId) === sid) : null;
    if (match) {
      it.match = match;
      it.changes = changes(st, match);
      it.status = Object.keys(it.changes).length ? 'Update' : 'Duplicate';
      it.nextRenewal = it.status === 'Update' && startsNextRenewal(match, it.changes);
    } else if (sameId) {
      it.match = sameId; // never add a second copy of a student whose ID is already saved
      it.status = 'Duplicate';
    } else {
      const id = identity(st.name, st.visaExpiry, st.passportNumber);
      const dup = known.has(id);
      if (!dup) known.add(id);
      it.status = dup ? 'Duplicate' : it.missing.length ? 'Incomplete' : 'New';
    }
    return it;
  });
}

/** Fields an import may write when adding a student (the store refuses anything else). */
const ADD_FIELDS = [...PROFILE_FIELDS, 'renewalStatus', 'documentsReceived', 'passportReceived', 'applicationSubmitted', 'renewalComplete',
  'emailSent', 'emailSentDate', 'passportReturned', 'archived', 'onlinePayment', 'checklistPassportReceived', 'photoReceived', 'formsReceived',
  'otherDocumentsReceived', 'lastResultReceived', 'customMissingDocuments'];

/** The values that start the next renewal (Dialogs.startNextRenewal in Fares's app). */
export function nextRenewalReset(newVisa) {
  return {
    visaExpiry: newVisa, renewalStatus: 'Not yet', documentsReceived: false, passportReceived: false, applicationSubmitted: false, renewalComplete: false,
    passportReturned: false, emailSent: false, emailSentDate: '', checklistPassportReceived: false, photoReceived: false, formsReceived: false,
    lastResultReceived: false, otherDocumentsReceived: false, customMissingDocuments: '', archived: false,
  };
}

/**
 * Turns the chosen preview rows into store changes.
 * take(item) says whether the user kept that row ticked. Returns { ops, added, updated, renewals }.
 */
export function planImport(items, take = () => true) {
  // fields the file could not read stay out of the change (they are listed as problems in the preview)
  const ops = [];
  let added = 0, updated = 0, renewals = 0;
  const seen = new Set();
  for (const it of items) {
    if (!take(it) || !(it.status === 'New' || (it.status === 'Incomplete' && it.student.name))) continue;
    const id = identity(it.student.name, it.student.visaExpiry, it.student.passportNumber);
    if (seen.has(id)) continue;
    seen.add(id);
    const student = {};
    for (const f of ADD_FIELDS) if (it.student[f] !== undefined && it.student[f] !== '') student[f] = it.student[f];
    if (it.student._bad?.has('country')) student.country = it.student.country; // kept as written, so it can be fixed in the card
    if (!student.studyStatus) delete student.studyStatus; // the store starts new students as In Study
    ops.push({ type: 'add', student });
    added++;
  }
  for (const it of items) {
    if (it.status !== 'Update' || !take(it) || !it.match) continue;
    const set = {};
    for (const [f, [, v]] of Object.entries(it.changes)) set[f] = v;
    if (it.nextRenewal) { Object.assign(set, nextRenewalReset(it.changes.visaExpiry[1])); renewals++; }
    ops.push({ type: 'update', id: it.match.id, set });
    updated++;
  }
  return { ops, added, updated, renewals };
}
