import fs from 'node:fs';
import path from 'node:path';
import { defineConfig } from '@playwright/test';

// Browser tests never touch real data. Two test servers:
// - demo (port 5199): Siswa Global's folder (SG_DATA) and Fares's folder (RR_DATA) are empty, so the app shows demo data
// - data (port 5198): a fresh, empty Siswa Global folder for the editing tests, plus a fake copy of Fares's file (2 made-up students)
const dir = (name, fresh = false) => {
  const d = path.resolve('test-results', name);
  if (fresh) fs.rmSync(d, { recursive: true, force: true });
  fs.mkdirSync(d, { recursive: true });
  return d;
};
const emptyData = dir('empty-data');
const emptyFares = dir('empty-fares');
for (const f of ['renewal_data.json']) { fs.rmSync(path.join(emptyData, f), { force: true }); fs.rmSync(path.join(emptyFares, f), { force: true }); }
const editData = dir('edit-data', true);
const fakeFares = dir('fake-fares', true);
fs.writeFileSync(path.join(fakeFares, 'renewal_data.json'), JSON.stringify({
  format: 'student-renewal-reminders', version: 1, next_id: 3,
  students: [
    { id: 1, name: 'Fake Fares One', student_id: 'FF001', country: 'Indonesia', visa_expiry: '2027-03-01', email: 'one@example.edu', study_status: 'In Study', renewal_status: 'Not yet' },
    { id: 2, name: 'Fake Fares Two', student_id: 'FF002', country: 'Pakistan', visa_expiry: '2027-06-01', email: 'two@example.edu', study_status: 'In Study', renewal_status: 'Collected' },
  ],
  history: [], notes: [], settings: { visa_reminder_months: '3' },
}));

const server = (port, env) => ({
  command: `npx vite --port ${port} --strictPort --bypass-lock`,
  url: `http://localhost:${port}`,
  reuseExistingServer: false,
  timeout: 60_000,
  env,
});

export default defineConfig({
  testDir: 'test/e2e',
  timeout: 45_000,
  workers: process.env.PW_WORKERS ? Number(process.env.PW_WORKERS) : 2, // each worker is a Chrome drawing WebGL: keep memory low
  retries: 0,
  reporter: [['list']],
  use: {
    channel: 'chrome', // the installed Google Chrome: no browser download
    viewport: { width: 1366, height: 768 },
  },
  projects: [
    { name: 'demo', testIgnore: /edit\.spec\.js/, use: { baseURL: 'http://localhost:5199' } },
    { name: 'data', testMatch: /edit\.spec\.js/, use: { baseURL: 'http://localhost:5198' } },
  ],
  webServer: [
    server(5199, { SG_DATA: emptyData, RR_DATA: emptyFares }),
    server(5198, { SG_DATA: editData, RR_DATA: fakeFares }),
  ],
});
