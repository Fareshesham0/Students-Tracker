// The 3.1 reminder rules (ported from the desktop app's Util.java). Fake data only.
import { afterEach, describe, expect, test } from 'vitest';
import {
  TODAY, addDays, iso, asDate, dmy, daysUntil, settings, DOCS,
  missingDocuments, finished, complete, hasMissingDocuments,
  emailDue, visaSoon, readyToStart, passportSoon, dueToday, urgency, reasons,
  applyStatusFlags, byCountry, stats,
} from '../../src/data.js';

const inDays = (n) => iso(addDays(TODAY, n));

/** An active student, nothing received, visa a year away, passport valid for years. */
function student(over = {}) {
  const s = {
    name: 'Test Student', studentId: 'T0001', studyStatus: 'In Study', renewalStatus: 'Not yet',
    visaExpiry: inDays(365), passportExpiry: inDays(2000),
    emailSent: false, archived: false, customMissingDocuments: '',
    geo: { code: 'IDN', name: 'Indonesia', lat: 0, lng: 0 },
  };
  for (const [k] of DOCS) s[k] = false;
  return { ...s, ...over };
}
const allDocs = () => Object.fromEntries(DOCS.map(([k]) => [k, true]));

afterEach(() => { settings.reminderMonths = 3; });

describe('dates', () => {
  test('reads yyyy-MM-dd and dd/mm/yyyy', () => {
    expect(iso(asDate('2026-03-05'))).toBe('2026-03-05');
    expect(iso(asDate('05/03/2026'))).toBe('2026-03-05');
    expect(iso(asDate(' 2026-3-5 '))).toBe('2026-03-05');
  });
  test('free text and blanks are not dates', () => {
    for (const v of ['Pending EMGS', '', null, undefined, '2026/03/05', '5 Mar 2026']) expect(asDate(v)).toBeNull();
  });
  test('dmy shows dates as dd/mm/yyyy and keeps free text as typed', () => {
    expect(dmy('2026-03-05')).toBe('05/03/2026');
    expect(dmy('Pending EMGS')).toBe('Pending EMGS');
    expect(dmy('')).toBe('—');
  });
  test('daysUntil counts from today', () => {
    expect(daysUntil(inDays(10))).toBe(10);
    expect(daysUntil(inDays(-4))).toBe(-4);
    expect(daysUntil('free text')).toBeNull();
  });
});

describe('documents', () => {
  test('all five standard documents are missing by default', () => {
    expect(missingDocuments(student())).toHaveLength(5);
  });
  test('custom missing documents are added once, split on , ; and new lines', () => {
    const s = student({ ...allDocs(), customMissingDocuments: 'Medical report; Bank letter\nMedical report, ' });
    expect(missingDocuments(s)).toEqual(['Medical report', 'Bank letter']);
  });
  test('complete means nothing missing', () => {
    expect(complete(student(allDocs()))).toBe(true);
    expect(complete(student({ ...allDocs(), photoReceived: false }))).toBe(false);
  });
  test('missing documents only count once a renewal is under way', () => {
    expect(hasMissingDocuments(student({ renewalStatus: 'Not yet' }))).toBe(false);
    expect(hasMissingDocuments(student({ renewalStatus: 'Submitted to EMGS' }))).toBe(false);
    expect(hasMissingDocuments(student({ renewalStatus: 'Waiting for documents' }))).toBe(true);
    expect(hasMissingDocuments(student({ renewalStatus: 'Waiting for documents', studyStatus: 'Quitted' }))).toBe(false);
  });
});

describe('finished students', () => {
  test('Study Completed and Quitted are finished', () => {
    expect(finished(student({ studyStatus: 'Study Completed' }))).toBe(true);
    expect(finished(student({ studyStatus: 'Quitted' }))).toBe(true);
    expect(finished(student({ studyStatus: 'VIVA (PG)' }))).toBe(false);
  });
  test('finished students get no reminders', () => {
    const s = student({ studyStatus: 'Quitted', visaExpiry: inDays(5), passportExpiry: inDays(10) });
    expect([emailDue(s), visaSoon(s), readyToStart(s), passportSoon(s), dueToday(s)].every((v) => !v)).toBe(true);
    expect(urgency(s)).toBe('done');
  });
});

describe('reminder email (default 3 months before visa expiry)', () => {
  test('due once the reminder date has passed', () => {
    expect(!!emailDue(student({ visaExpiry: inDays(60) }))).toBe(true);
    expect(!!emailDue(student({ visaExpiry: inDays(120) }))).toBe(false);
  });
  test('not due once sent, archived or complete', () => {
    const v = { visaExpiry: inDays(60) };
    expect(!!emailDue(student({ ...v, emailSent: true }))).toBe(false);
    expect(!!emailDue(student({ ...v, archived: true }))).toBe(false);
    expect(!!emailDue(student({ ...v, ...allDocs() }))).toBe(false);
  });
  test('reminder months are clamped to 0..24', () => {
    settings.reminderMonths = 99;
    expect(!!emailDue(student({ visaExpiry: inDays(400) }))).toBe(true);
    settings.reminderMonths = -5;
    expect(!!emailDue(student({ visaExpiry: inDays(1) }))).toBe(false);
  });
  test('free-text visa expiry never triggers a reminder', () => {
    expect(!!emailDue(student({ visaExpiry: 'Pending EMGS' }))).toBe(false);
  });
});

describe('ready to start', () => {
  test('only while the application status is Not yet', () => {
    expect(!!readyToStart(student({ visaExpiry: inDays(60) }))).toBe(true);
    expect(!!readyToStart(student({ visaExpiry: inDays(60), renewalStatus: 'Collected' }))).toBe(false);
  });
});

describe('visa soon (within 30 days, including expired)', () => {
  test.each([[-10, true], [0, true], [30, true], [31, false]])('%i days → %s', (days, expected) => {
    expect(!!visaSoon(student({ visaExpiry: inDays(days), emailSent: true, renewalStatus: 'Collected' }))).toBe(expected);
  });
  test('complete renewals are not urgent', () => {
    expect(!!visaSoon(student({ visaExpiry: inDays(5), ...allDocs() }))).toBe(false);
  });
});

describe('passport soon (within 183 days)', () => {
  test.each([[183, true], [184, false], [-3, true]])('%i days → %s', (days, expected) => {
    expect(!!passportSoon(student({ passportExpiry: inDays(days) }))).toBe(expected);
  });
  test('still shown when the renewal is complete', () => {
    expect(!!passportSoon(student({ ...allDocs(), passportExpiry: inDays(20) }))).toBe(true);
  });
});

describe('due today = email due OR ready to start OR visa soon', () => {
  test('each reason alone makes a student due today', () => {
    expect(!!dueToday(student({ visaExpiry: inDays(60), renewalStatus: 'Collected' }))).toBe(true); // email due
    expect(!!dueToday(student({ visaExpiry: inDays(60), emailSent: true }))).toBe(true); // ready to start
    expect(!!dueToday(student({ visaExpiry: inDays(10), emailSent: true, renewalStatus: 'Collected' }))).toBe(true); // visa soon
  });
  test('passport expiry alone does not make a student due today', () => {
    expect(!!dueToday(student({ passportExpiry: inDays(20) }))).toBe(false);
  });
});

describe('urgency and reasons', () => {
  test('crit > warn > ok > done', () => {
    expect(urgency(student({ visaExpiry: inDays(10) }))).toBe('crit');
    expect(urgency(student({ visaExpiry: inDays(60) }))).toBe('warn');
    expect(urgency(student())).toBe('ok');
    expect(urgency(student(allDocs()))).toBe('done');
  });
  test('reasons describe expired visas in days', () => {
    expect(reasons(student({ visaExpiry: inDays(-3) }))[0]).toBe('Visa expired 3 d ago');
  });
});

describe('application status flags', () => {
  test.each([
    ['Not yet', [false, false, false, false]],
    ['Collected', [true, true, false, false]],
    ['Submitted to EMGS', [true, true, true, false]],
    ['EMGS issue', [true, true, true, false]],
    ['Done', [true, true, true, true]],
  ])('%s', (status, flags) => {
    const s = student();
    applyStatusFlags(s, status);
    expect(s.renewalStatus).toBe(status);
    expect([s.documentsReceived, s.passportReceived, s.applicationSubmitted, s.renewalComplete]).toEqual(flags);
  });
});

describe('aggregation', () => {
  const list = [
    student({ visaExpiry: inDays(10) }),
    student({ visaExpiry: inDays(60) }),
    student(),
    student({ archived: true, visaExpiry: inDays(5) }),
    student({ geo: null, visaExpiry: inDays(5) }),
    student({ geo: { code: 'YEM', name: 'Yemen', lat: 0, lng: 0 }, ...allDocs() }),
  ];
  test('byCountry skips archived and unplaced students and takes the worst urgency', () => {
    const groups = byCountry(list);
    const idn = groups.find((g) => g.code === 'IDN');
    expect(idn.students).toHaveLength(3);
    expect(idn.urgency).toBe('crit');
    expect(groups.find((g) => g.code === 'YEM').urgency).toBe('done');
  });
  test('stats counts active students only', () => {
    const st = stats(list);
    expect(st.total).toBe(5);
    expect(st.countries).toBe(2);
    expect(st.unplaced).toHaveLength(1);
    expect(st.dueToday).toHaveLength(3);
    expect(st.visaSoon).toHaveLength(2);
    expect(st.complete).toHaveLength(1);
    expect(st.months).toHaveLength(12);
  });
});
