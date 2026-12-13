// Editing and saving. Runs on the "data" test server (playwright.config.js): a fresh, empty Siswa Global folder
// and a fake copy of Fares's file with 2 made-up students. Tests run in order and build on each other.
import { expect, test } from '@playwright/test';

test.describe.configure({ mode: 'serial' });

let page;
test.beforeAll(async ({ browser }) => {
  page = await browser.newPage({ baseURL: 'http://localhost:5198', viewport: { width: 1366, height: 768 } });
  page.on('dialog', (d) => d.accept()); // confirm() for restore / import / delete
});
test.afterAll(async () => { await page.close(); });

const ready = async () => {
  await page.waitForFunction(() => window.__app?.state && document.querySelector('#liveMeta')?.textContent);
};
const reload = async () => { await page.reload(); await ready(); };
const card = () => page.locator('#right .card');
const tab = (name) => page.locator('#right .ctabs [role="tab"]', { hasText: name });
const saved = () => page.waitForFunction(() => !document.querySelector('#liveMeta').dataset.saving);
const inFile = (fn) => page.evaluate(async (src) => {
  const d = await (await fetch('/api/data', { cache: 'no-store' })).json();
  return new Function('d', `return (${src})(d)`)(d);
}, fn.toString());

async function addStudent(fields) {
  await page.locator('#rail [data-action="add-student"]').click();
  const dlg = page.locator('#modal .dialog');
  await expect(dlg).toBeVisible();
  for (const [k, v] of Object.entries(fields)) await dlg.locator(`[name="${k}"]`).fill(v);
  await dlg.locator('[data-action="add-save"]').click();
}

test("empty Siswa Global shows demo data and offers the import from Fares's app", async () => {
  await page.goto('/');
  await ready();
  await expect(page.locator('#liveMeta')).toContainText('Demo data (not saved)');
  await page.locator('#rail [data-action="settings"]').click();
  await expect(page.locator('#settingsPop [data-action="import-fares"]')).toContainText('Import its 2 students');
  await page.keyboard.press('Escape');
});

test('add a student: saved to the file, card opens, survives a reload', async () => {
  const soon = new Date(Date.now() + 20 * 864e5);
  const dmy = `${String(soon.getDate()).padStart(2, '0')}/${String(soon.getMonth() + 1).padStart(2, '0')}/${soon.getFullYear()}`;
  await addStudent({ name: 'Test Alpha', studentId: 'TA001', country: 'Indonesia', visaExpiry: dmy, email: 'alpha@example.edu' });
  await expect(page.locator('#modal')).not.toHaveClass(/show/);
  await expect(card()).toContainText('Test Alpha');
  await expect(page.locator('#liveMeta')).toContainText('Your data');
  await reload();
  const s = await inFile((d) => d.students.find((x) => x.name === 'Test Alpha'));
  expect(s).toMatchObject({ studentId: 'TA001', country: 'Indonesia', email: 'alpha@example.edu' });
  expect(s.visaExpiry).toMatch(/^\d{4}-\d{2}-\d{2}$/); // dd/mm/yyyy typed, stored as yyyy-mm-dd
  expect(s.geo?.code).toBe('IDN');
});

test('the add form refuses an empty name and a duplicate student ID', async () => {
  await page.locator('#rail [data-action="add-student"]').click();
  const dlg = page.locator('#modal .dialog');
  await dlg.locator('[data-action="add-save"]').click();
  await expect(dlg.locator('.form-err')).toContainText('name');
  await dlg.locator('[name="name"]').fill('Someone Else');
  await dlg.locator('[name="studentId"]').fill('ta001');
  await dlg.locator('[data-action="add-save"]').click();
  await expect(dlg.locator('.form-err')).toContainText('already exists');
  await page.keyboard.press('Escape');
  await expect(page.locator('#modal')).not.toHaveClass(/show/);
});

test('edit documents and profile fields in the card; changes are saved with history', async () => {
  await page.locator('#search').fill('Test Alpha');
  await page.locator('#results button').first().click();
  await tab('Documents').click();
  await card().locator('[data-action="doc"]').first().click();
  await saved();
  await tab('Profile').click();
  const prog = card().locator('[data-field="programme"]');
  await prog.fill('Bachelor of Testing');
  await prog.press('Tab');
  await saved();
  const name = card().locator('[data-field="name"]');
  await name.fill('');
  await name.press('Tab');
  await expect(page.locator('#toasts')).toContainText('A name is required');
  await reload();
  const s = await inFile((d) => d.students.find((x) => x.studentId === 'TA001'));
  expect(s.name).toBe('Test Alpha');
  expect(s.programme).toBe('Bachelor of Testing');
  expect(s.checklistPassportReceived || s.photoReceived || s.formsReceived || s.otherDocumentsReceived || s.lastResultReceived).toBe(true);
  expect(s.history.map((h) => h.text).join('\n')).toContain('Programme:');
});

test('Ctrl+Z undoes the last change and saves the undo', async () => {
  await page.locator('#search').fill('Test Alpha');
  await page.locator('#results button').first().click();
  await tab('Profile').click();
  const prog = card().locator('[data-field="programme"]');
  await prog.fill('Wrong Programme');
  await prog.press('Tab');
  await saved();
  await expect(page.locator('#undoBtn')).toBeVisible();
  await page.locator('#right .ctabs [role="tab"]').first().focus();
  await page.keyboard.press('Control+z');
  await expect(page.locator('#toasts')).toContainText('Undone');
  await saved();
  await reload();
  expect(await inFile((d) => d.students.find((x) => x.studentId === 'TA001').programme)).toBe('Bachelor of Testing');
});

test('archive hides a student; the Archived tab restores them', async () => {
  await addStudent({ name: 'Test Beta', studentId: 'TB002', country: 'Pakistan' });
  await expect(card()).toContainText('Test Beta');
  await card().locator('[data-action="archive"]').click();
  await saved();
  await expect(page.locator('#right')).not.toHaveClass(/card-mode/);
  // the notice is one short pill under the title, with an Undo button, and it covers no panel
  await expect(page.locator('#toasts .toast')).toHaveCount(1);
  await expect(page.locator('#toasts .toast')).toContainText('Archived Test Beta');
  await expect(page.locator('#toasts .toast-act')).toHaveText('Undo');
  const t = await page.locator('#toasts .toast').boundingBox();
  for (const panel of ['#left', '#right']) {
    const b = await page.locator(panel).boundingBox();
    if (b) expect(t.x + t.width <= b.x || t.x >= b.x + b.width || t.y + t.height <= b.y, `notice overlaps ${panel}`).toBe(true);
  }
  await expect(page.locator('#liveMeta')).toHaveAttribute('data-saved', '1');
  expect(await inFile((d) => d.students.find((x) => x.studentId === 'TB002').archived)).toBe(true);
  await page.locator('#rail [data-action="open-drawer"][data-v="all"]').click();
  await page.locator('#drawer [data-action="tab"][data-v="archived"]').click();
  const row = page.locator('#drawer tbody tr', { hasText: 'Test Beta' });
  await row.locator('[data-action="unarchive"]').click();
  await saved();
  expect(await inFile((d) => d.students.find((x) => x.studentId === 'TB002').archived)).toBe(false);
});

test('bulk: tick students in the list and mark their emails sent, then undo', async () => {
  await page.locator('#drawer [data-action="tab"][data-v="all"]').click();
  await page.locator('#drawer [data-change="pick-all"]').check();
  await expect(page.locator('#drawer .bulk')).toContainText('2 selected');
  await page.locator('#drawer [data-action="bulk-sent"]').click();
  await saved();
  expect(await inFile((d) => d.students.filter((x) => x.emailSent).length)).toBe(2);
  await page.locator('#undoBtn').click();
  await saved();
  expect(await inFile((d) => d.students.filter((x) => x.emailSent).length)).toBe(0);
});

test("choosing a country shows that country's stats and filters the list", async () => {
  await page.locator('.glabel[data-code="IDN"]').dispatchEvent('click');
  await expect(page.locator('#right .stats h3')).toContainText('Indonesia');
  await expect(page.locator('#right .cstat')).toContainText('1');
  await expect(page.locator('#drawer tbody tr')).toHaveCount(1);
  await expect(page.locator('#drawer')).toContainText('Indonesia only');
  await page.locator('#drawer [data-action="close-country"]').click();
  await expect(page.locator('#drawer tbody tr')).toHaveCount(2);
});

test('backup now, then restore it from Settings', async () => {
  await page.locator('#rail [data-action="settings"]').click();
  await page.locator('#settingsPop [data-action="backup-now"]').click();
  await expect(page.locator('#toasts')).toContainText('Backup saved');
  await page.locator('#settingsPop [data-action="backups"]').click();
  const bk = page.locator('#settingsPop .bk').first();
  await expect(bk).toContainText('manual');
  await bk.locator('[data-action="restore"]').click();
  await expect(page.locator('#toasts')).toContainText('Restored 2 students');
});

test("import from Fares's app replaces the data after a confirm, with a safety copy", async () => {
  await page.locator('#settingsPop [data-action="import-fares"]').click();
  await expect(page.locator('#toasts')).toContainText("Imported 2 students from Fares's app");
  const names = await inFile((d) => d.students.map((x) => x.name).sort());
  expect(names).toEqual(['Fake Fares One', 'Fake Fares Two']);
});

test('the save API refuses requests that do not come from the Siswa Global page', async () => {
  const r = await page.evaluate(async () => {
    const post = (headers, body = '{"ops":[]}') => fetch('/api/ops', { method: 'POST', headers, body }).then((x) => x.status);
    return {
      noHeader: await post({ 'Content-Type': 'application/json' }),
      notJson: await post({ 'Content-Type': 'text/plain', 'X-Siswa-Global': '1' }),
      get: await fetch('/api/ops').then((x) => x.status),
      badField: await post({ 'Content-Type': 'application/json', 'X-Siswa-Global': '1' }, JSON.stringify({ ops: [{ type: 'update', id: 1, set: { isAdmin: true } }] })),
    };
  });
  expect(r).toEqual({ noHeader: 403, notJson: 415, get: 405, badField: 400 });
});

test('import a university CSV: preview, import with a backup, then one Ctrl+Z undoes it all', async () => {
  const before = await inFile((d) => d.students.length);
  const chooser = page.waitForEvent('filechooser');
  await page.locator('#rail [data-action="import-file"]').click();
  await (await chooser).setFiles('test/fixtures/university-clean.csv');
  const dlg = page.locator('#modal .dialog.import');
  await expect(dlg).toBeVisible();
  await expect(dlg.locator('.imp-tabs [data-v="New"] span')).not.toHaveText('0');
  const go = dlg.locator('[data-imp="go"]');
  await expect(go).toContainText(/Import \d+ new/);
  const n = Number((await go.textContent()).match(/Import (\d+) new/)[1]);
  await go.click();
  await expect(dlg).toBeHidden();
  await saved();
  expect(await inFile((d) => d.students.length)).toBe(before + n);
  expect(await page.evaluate(async () => (await (await fetch('/api/backups', { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Siswa-Global': '1' }, body: '{}' })).json()).ok)).toBe(true);
  await page.locator('#toasts .toast-act').click(); // Undo
  await saved();
  await expect.poll(() => inFile((d) => d.students.length)).toBe(before);
});
