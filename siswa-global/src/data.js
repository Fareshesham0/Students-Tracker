// Mock data + the same reminder rules as the desktop app (rr/Util.java, version 3.1).
// All names, IDs and contacts are randomly generated: no real student data.

export const DAY = 864e5;
export const TODAY = (() => { const d = new Date(); d.setHours(0, 0, 0, 0); return d; })();

const pad = (n) => String(n).padStart(2, '0');
export const addDays = (d, n) => new Date(d.getTime() + n * DAY);
export const iso = (d) => (d ? `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}` : '');
/** yyyy-MM-dd (how the desktop app stores dates) or dd/mm/yyyy; anything else (free text) is not a date. */
export const asDate = (s) => {
  if (!s) return null;
  let m = /^(\d{4})-(\d{1,2})-(\d{1,2})/.exec(s.trim());
  if (m) return new Date(+m[1], m[2] - 1, +m[3]);
  m = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(s.trim());
  if (m) return new Date(+m[3], m[2] - 1, +m[1]);
  return null;
};
export const dmy = (s) => { const d = asDate(s); return d ? `${pad(d.getDate())}/${pad(d.getMonth() + 1)}/${d.getFullYear()}` : (s || '—'); };
/** For sorting: students without a usable date go last. */
export const sortDays = (s) => daysUntil(s) ?? 1e6;
export const daysUntil = (s) => { const d = asDate(s); return d ? Math.round((d - TODAY) / DAY) : null; };
export const minusMonths = (d, m) => {
  const target = new Date(d.getFullYear(), d.getMonth() - m, 1);
  const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate();
  target.setDate(Math.min(d.getDate(), lastDay));
  return target;
};

export const HUB = { name: 'UniKL', city: 'Kuala Lumpur', code: 'MYS', lat: 3.139, lng: 101.687 };

export const STAGES = ['Not yet', 'Waiting for documents', 'Collected', 'Submitted to EMGS', 'EMGS request passport', 'EMGS issue', 'Done'];
export const STUDY_STATUSES = ['In Study', 'Defer (NonMC)', 'Deferred (UnReg)', 'VIVA (PG)', 'Extended VIVA (PG)', 'Study Completed', 'Quitted'];
export const DOCS = [
  ['checklistPassportReceived', 'Passport'],
  ['photoReceived', 'Visa copy'],
  ['formsReceived', 'Attendance slip'],
  ['lastResultReceived', 'Last result'],
  ['otherDocumentsReceived', 'Other required documents'],
];
export const PASSPORT_WARNING_DAYS = 183;

export const settings = { reminderMonths: 3 };

// ---------------------------------------------------------------- rules (ported from Util.java)
export const reminderDate = (s) => { const d = asDate(s.visaExpiry); return d ? minusMonths(d, Math.max(0, Math.min(24, settings.reminderMonths))) : null; };
export const missingDocuments = (s) => {
  const out = DOCS.filter(([k]) => !s[k]).map(([, l]) => l);
  for (const p of (s.customMissingDocuments || '').split(/[,\n;]/)) if (p.trim() && !out.includes(p.trim())) out.push(p.trim());
  return out;
};
export const finished = (s) => s.studyStatus === 'Study Completed' || s.studyStatus === 'Quitted';
export const complete = (s) => missingDocuments(s).length === 0;
export const hasMissingDocuments = (s) => !finished(s) && s.renewalStatus !== 'Not yet' && s.renewalStatus !== 'Submitted to EMGS' && !complete(s);
export const emailDue = (s) => { const due = reminderDate(s); return !s.emailSent && !s.archived && !finished(s) && !complete(s) && due && due <= TODAY; };
export const visaSoon = (s) => { const e = asDate(s.visaExpiry); return e && !s.archived && !finished(s) && !complete(s) && e <= addDays(TODAY, 30); };
export const readyToStart = (s) => { const due = reminderDate(s); return !s.archived && !finished(s) && !complete(s) && s.renewalStatus === 'Not yet' && due && due <= TODAY; };
export const passportSoon = (s) => { const p = asDate(s.passportExpiry); return p && !finished(s) && p <= addDays(TODAY, PASSPORT_WARNING_DAYS); };
export const dueToday = (s) => emailDue(s) || readyToStart(s) || visaSoon(s);

/** crit (visa expired / within 30 days) > warn (something to do) > ok > done (complete or finished studies). */
export const URGENCY_RANK = { crit: 3, warn: 2, ok: 1, done: 0 };
export function urgency(s) {
  if (finished(s) || complete(s)) return 'done';
  if (visaSoon(s)) return 'crit';
  if (emailDue(s) || readyToStart(s) || hasMissingDocuments(s) || passportSoon(s)) return 'warn';
  return 'ok';
}
export function reasons(s) {
  const r = [];
  const v = daysUntil(s.visaExpiry);
  if (visaSoon(s)) r.push(v < 0 ? `Visa expired ${-v} d ago` : `Visa expires in ${v} d`);
  if (readyToStart(s)) r.push('Renewal ready to start');
  if (emailDue(s)) r.push('Reminder email due');
  if (hasMissingDocuments(s)) r.push(`${missingDocuments(s).length} document(s) missing`);
  if (passportSoon(s)) r.push('Passport expiring');
  return r;
}

export function applyStatusFlags(s, status) {
  s.renewalStatus = status;
  const set = (d, p, a, c) => { s.documentsReceived = d; s.passportReceived = p; s.applicationSubmitted = a; s.renewalComplete = c; };
  if (status === 'Collected') set(true, true, false, false);
  else if (['Submitted to EMGS', 'EMGS request passport', 'EMGS issue'].includes(status)) set(true, true, true, false);
  else if (status === 'Done') set(true, true, true, true);
  else set(false, false, false, false);
}

// ---------------------------------------------------------------- countries
export const COUNTRIES = [
  { name: 'Indonesia', code: 'IDN', lat: -6.2, lng: 106.82, cities: ['Jakarta', 'Surabaya', 'Bandung', 'Medan'], pool: 'malay', w: 18, dial: '+62' },
  { name: 'Bangladesh', code: 'BGD', lat: 23.81, lng: 90.41, cities: ['Dhaka', 'Chattogram', 'Sylhet'], pool: 'bengal', w: 15, dial: '+880' },
  { name: 'Yemen', code: 'YEM', lat: 15.37, lng: 44.19, cities: ["Sana'a", 'Aden', 'Taiz', 'Mukalla'], pool: 'arab', w: 13, dial: '+967' },
  { name: 'Nigeria', code: 'NGA', lat: 9.06, lng: 7.49, cities: ['Abuja', 'Lagos', 'Kano'], pool: 'westafrica', w: 10, dial: '+234' },
  { name: 'Pakistan', code: 'PAK', lat: 33.69, lng: 73.05, cities: ['Islamabad', 'Lahore', 'Karachi'], pool: 'southasia', w: 9, dial: '+92' },
  { name: 'China', code: 'CHN', lat: 39.9, lng: 116.4, cities: ['Beijing', 'Guangzhou', 'Kunming'], pool: 'chinese', w: 8, dial: '+86' },
  { name: 'Iraq', code: 'IRQ', lat: 33.31, lng: 44.36, cities: ['Baghdad', 'Erbil', 'Basra'], pool: 'arab', w: 7, dial: '+964' },
  { name: 'Egypt', code: 'EGY', lat: 30.04, lng: 31.24, cities: ['Cairo', 'Alexandria', 'Giza'], pool: 'arab', w: 6, dial: '+20' },
  { name: 'Sudan', code: 'SDN', lat: 15.5, lng: 32.56, cities: ['Khartoum', 'Omdurman'], pool: 'arab', w: 5, dial: '+249' },
  { name: 'India', code: 'IND', lat: 28.61, lng: 77.21, cities: ['New Delhi', 'Chennai', 'Hyderabad'], pool: 'southasia', w: 5, dial: '+91' },
  { name: 'Somalia', code: 'SOM', lat: 2.05, lng: 45.32, cities: ['Mogadishu', 'Hargeisa'], pool: 'eastafrica', w: 4, dial: '+252' },
  { name: 'Libya', code: 'LBY', lat: 32.89, lng: 13.19, cities: ['Tripoli', 'Benghazi'], pool: 'arab', w: 4, dial: '+218' },
  { name: 'Iran', code: 'IRN', lat: 35.69, lng: 51.39, cities: ['Tehran', 'Isfahan', 'Shiraz'], pool: 'persian', w: 3, dial: '+98' },
  { name: 'Jordan', code: 'JOR', lat: 31.95, lng: 35.93, cities: ['Amman', 'Irbid'], pool: 'arab', w: 3, dial: '+962' },
  { name: 'Kazakhstan', code: 'KAZ', lat: 51.17, lng: 71.45, cities: ['Astana', 'Almaty'], pool: 'central', w: 3, dial: '+7' },
  { name: 'Thailand', code: 'THA', lat: 13.75, lng: 100.5, cities: ['Bangkok', 'Hat Yai', 'Pattani'], pool: 'thai', w: 3, dial: '+66' },
  { name: 'Uzbekistan', code: 'UZB', lat: 41.3, lng: 69.24, cities: ['Tashkent', 'Samarkand'], pool: 'central', w: 2, dial: '+998' },
  { name: 'Tanzania', code: 'TZA', lat: -6.79, lng: 39.21, cities: ['Dar es Salaam', 'Zanzibar'], pool: 'eastafrica', w: 2, dial: '+255' },
  { name: 'Syria', code: 'SYR', lat: 33.51, lng: 36.29, cities: ['Damascus', 'Aleppo'], pool: 'arab', w: 2, dial: '+963' },
];
export const countryByName = Object.fromEntries(COUNTRIES.map((c) => [c.name, c]));
export const countryByCode = Object.fromEntries(COUNTRIES.map((c) => [c.code, c]));

const NAMES = {
  malay: [['Ahmad', 'Rizky', 'Dewi', 'Putri', 'Budi', 'Siti', 'Fajar', 'Ayu', 'Hendra', 'Nadia'], ['Pratama', 'Santoso', 'Wijaya', 'Hidayat', 'Saputra', 'Lestari', 'Nugroho', 'Kusuma']],
  bengal: [['Rahim', 'Farhana', 'Tanvir', 'Nusrat', 'Imran', 'Sadia', 'Arif', 'Mehnaz', 'Rakib', 'Tasnim'], ['Hossain', 'Rahman', 'Islam', 'Chowdhury', 'Akter', 'Uddin', 'Sarker']],
  arab: [['Omar', 'Layla', 'Yousef', 'Mariam', 'Khaled', 'Huda', 'Ali', 'Noor', 'Hamza', 'Salma', 'Faisal', 'Amal'], ['Al-Haddad', 'Saleh', 'Mansour', 'Al-Amri', 'Nasser', 'Haddad', 'Qasem', 'Al-Saidi', 'Ibrahim']],
  westafrica: [['Chinedu', 'Amina', 'Emeka', 'Ngozi', 'Ibrahim', 'Funmi', 'Tunde', 'Zainab'], ['Okafor', 'Bello', 'Adeyemi', 'Eze', 'Musa', 'Okonkwo', 'Balogun']],
  southasia: [['Usman', 'Ayesha', 'Bilal', 'Sana', 'Rohan', 'Priya', 'Hassan', 'Anjali', 'Zain'], ['Khan', 'Malik', 'Qureshi', 'Sharma', 'Iyer', 'Siddiqui', 'Reddy']],
  chinese: [['Wei', 'Xin', 'Hao', 'Mei', 'Jun', 'Ling', 'Yu', 'Chen'], ['Zhang', 'Wang', 'Li', 'Liu', 'Chen', 'Huang', 'Zhou']],
  eastafrica: [['Abdi', 'Hodan', 'Mohamed', 'Fadumo', 'Juma', 'Neema', 'Asha'], ['Warsame', 'Hassan', 'Mwangi', 'Omar', 'Mollel', 'Abdullahi']],
  persian: [['Reza', 'Sara', 'Amir', 'Neda', 'Kian', 'Parisa'], ['Hosseini', 'Karimi', 'Rahimi', 'Moradi', 'Ahmadi']],
  central: [['Aidar', 'Dana', 'Timur', 'Madina', 'Bekzod', 'Aigerim'], ['Nurlanov', 'Sultanova', 'Karimov', 'Tursunov', 'Abenova']],
  thai: [['Somchai', 'Ananya', 'Arif', 'Nurhayati', 'Kittipong', 'Fatimah'], ['Wongsakul', 'Saelim', 'Hayeemasae', 'Srisuk', 'Dueramae']],
};
const PROGRAMMES = [
  ['PhD in Engineering', 'By Research'],
  ['PhD in Information Technology', 'By Research'],
  ['Master of Science (Engineering Technology)', 'By Research'],
  ['Master of Business Administration', 'By Course work'],
  ['Master of Computer Science', 'By Course work'],
  ['Bachelor of Computer Science (Hons)', 'By Course work'],
  ['Bachelor of Engineering Technology (Electrical)', 'By Course work'],
  ['Bachelor of Aircraft Engineering Technology', 'By Course work'],
  ['Master in Medical Science', 'By Research'],
];
const NOTES = [
  'Asked to send documents by email instead of in person.',
  'Passport is with the embassy for renewal; follow up next week.',
  'Paid online, waiting for receipt.',
  'Requested an appointment slot on Thursday.',
  'Supervisor confirmed attendance for last semester.',
  '',
  '',
  '',
];

function rng(seed) {
  return () => {
    seed |= 0; seed = (seed + 0x6d2b79f5) | 0;
    let t = Math.imul(seed ^ (seed >>> 15), 1 | seed);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
function weighted(r, pairs) { let x = r() * pairs.reduce((a, p) => a + p[1], 0); for (const [v, w] of pairs) { if ((x -= w) <= 0) return v; } return pairs[0][0]; }

export function generateStudents(seed = 7) {
  const r = rng(seed);
  const int = (a, b) => a + Math.floor(r() * (b - a + 1));
  const pick = (arr) => arr[Math.floor(r() * arr.length)];
  const students = [];
  let id = 1;
  for (const c of COUNTRIES) {
    const n = c.w + int(-1, 2);
    for (let k = 0; k < n; k++) {
      const [firsts, lasts] = NAMES[c.pool];
      const first = pick(firsts), last = pick(lasts);
      const [programme, mode] = pick(PROGRAMMES);
      const intakeYear = 2026 - int(0, 4);
      const intakeMonth = pick(['Feb', 'Sep', 'Oct']);
      const x = r();
      const visaDays = x < 0.07 ? -int(1, 25) : x < 0.22 ? int(0, 30) : x < 0.48 ? int(31, 95) : int(96, 520);
      const s = {
        id: id++,
        name: `${first} ${last}`,
        studentId: `${String(intakeYear).slice(2)}${int(100, 999)}${int(10000, 99999)}`,
        country: c.name, city: pick(c.cities),
        gender: r() < 0.55 ? 'Male' : 'Female',
        email: `${first}.${last}`.toLowerCase().replace(/[^a-z.]/g, '') + '@student.example.edu',
        personalEmail: `${first}${last}${int(1, 99)}`.toLowerCase().replace(/[^a-z0-9]/g, '') + '@mail.example.com',
        phone: `${c.dial} ${int(100, 999)} ${int(100, 999)} ${int(1000, 9999)}`,
        programme, mode,
        intakeSemester: `${intakeMonth} ${intakeYear}`,
        intakeAdmission: iso(new Date(intakeYear, intakeMonth === 'Feb' ? 1 : intakeMonth === 'Sep' ? 8 : 9, int(1, 20))),
        studyStatus: weighted(r, [['In Study', 78], ['Defer (NonMC)', 4], ['Deferred (UnReg)', 3], ['VIVA (PG)', 4], ['Extended VIVA (PG)', 2], ['Study Completed', 6], ['Quitted', 3]]),
        visaExpiry: iso(addDays(TODAY, visaDays)),
        passportExpiry: iso(addDays(TODAY, r() < 0.12 ? int(20, 183) : int(184, 2600))),
        passportNumber: `${String.fromCharCode(65 + int(0, 25))}${int(1000000, 9999999)}`,
        renewalStatus: 'Not yet', emailSent: false, emailSentDate: '',
        documentsReceived: false, passportReceived: false, applicationSubmitted: false, renewalComplete: false,
        checklistPassportReceived: false, photoReceived: false, formsReceived: false, lastResultReceived: false, otherDocumentsReceived: false,
        customMissingDocuments: '', onlinePayment: false, passportReturned: false, archived: false,
        notes: pick(NOTES), history: [], notesList: [],
        geo: { code: c.code, name: c.name, lat: c.lat, lng: c.lng },
      };
      s.address = `${s.city}, ${c.name}`;
      const imported = addDays(TODAY, -int(120, 400));
      s.history.push({ date: iso(imported), text: 'Imported from Excel' });
      const inWindow = visaDays <= 95;
      if (inWindow) {
        const stage = weighted(r, [['Not yet', 15], ['Waiting for documents', 30], ['Collected', 20], ['Submitted to EMGS', 18], ['EMGS request passport', 7], ['EMGS issue', 5], ['Done', 5]]);
        applyStatusFlags(s, stage);
        const idx = STAGES.indexOf(stage);
        const p = [0.05, 0.45, 0.85, 0.93, 0.93, 0.9, 1][idx];
        for (const [k] of DOCS) s[k] = r() < p;
        s.emailSent = stage !== 'Not yet' ? r() < 0.9 : r() < 0.15;
        if (s.emailSent) {
          const sent = addDays(asDate(s.visaExpiry), -int(85, 100));
          s.emailSentDate = iso(sent > TODAY ? TODAY : sent);
          s.history.push({ date: s.emailSentDate, text: 'Reminder email sent (UniKL email)' });
        }
        if (stage !== 'Not yet') s.history.push({ date: iso(addDays(TODAY, -int(1, 30))), text: `Application status → ${stage}` });
        s.onlinePayment = idx >= 3 ? r() < 0.7 : r() < 0.1;
        if (r() < 0.07) s.customMissingDocuments = 'Medical report';
      } else if (r() < 0.35) {
        applyStatusFlags(s, 'Done');
        for (const [k] of DOCS) s[k] = true;
        s.onlinePayment = true;
        s.history.push({ date: iso(addDays(TODAY, -int(60, 200))), text: 'Complete → Yes (renewal finished)' });
      }
      s.history.sort((a, b) => (a.date < b.date ? 1 : -1));
      students.push(s);
    }
  }
  return students;
}

// ---------------------------------------------------------------- aggregation
export function byCountry(students) {
  const map = new Map();
  for (const s of students) {
    const c = s.geo;
    if (!c || s.archived) continue; // no recognised country: listed in the drawer, but not on the globe
    if (!map.has(c.code)) map.set(c.code, { ...c, students: [], urgency: 'done', crit: 0, warn: 0, ok: 0, done: 0, due: 0 });
    const g = map.get(c.code);
    const u = urgency(s);
    g.students.push(s); g[u]++;
    if (dueToday(s)) g.due++;
    if (URGENCY_RANK[u] > URGENCY_RANK[g.urgency]) g.urgency = u;
  }
  return [...map.values()].sort((a, b) => b.students.length - a.students.length);
}

export function stats(students) {
  const active = students.filter((s) => !s.archived);
  const months = [];
  for (let i = 0; i < 12; i++) {
    const d = new Date(TODAY.getFullYear(), TODAY.getMonth() + i, 1);
    months.push({ key: `${d.getFullYear()}-${pad(d.getMonth() + 1)}`, label: d.toLocaleString('en', { month: 'short' }), year: d.getFullYear(), count: 0 });
  }
  const funnel = Object.fromEntries(STAGES.map((s) => [s, 0]));
  for (const s of active) {
    if (finished(s)) continue;
    funnel[s.renewalStatus] = (funnel[s.renewalStatus] || 0) + 1;
    const m = months.find((m) => s.visaExpiry.startsWith(m.key));
    if (m && !complete(s)) m.count++;
  }
  const visaSoonList = active.filter(visaSoon);
  return {
    total: active.length,
    countries: new Set(active.filter((s) => s.geo).map((s) => s.geo.code)).size,
    unplaced: active.filter((s) => !s.geo),
    dueToday: active.filter(dueToday),
    emailDue: active.filter(emailDue),
    readyToStart: active.filter(readyToStart),
    visaSoon: visaSoonList,
    visaExpired: visaSoonList.filter((s) => daysUntil(s.visaExpiry) < 0),
    missing: active.filter(hasMissingDocuments),
    passportSoon: active.filter(passportSoon),
    complete: active.filter((s) => complete(s) && !finished(s)),
    funnel, months,
  };
}
