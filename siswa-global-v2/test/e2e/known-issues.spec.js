// Step 1 findings (see CHECK_REPORT.md). All are fixed now and run as normal tests. A finding that is still open is described by its CORRECT behaviour and marked
// `test.fail()` while the bug exists, so `npm run check` stays green. When a fix lands, Playwright reports
// "expected to fail but passed": remove the `test.fail()` line for that finding.
// Demo data only (RR_DATA points at an empty folder); fake students are added in memory.
import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await page.waitForFunction(() => window.__app?.state && document.querySelector('[data-code]'));
  await page.evaluate(() => {
    const { state, D } = window.__app;
    // re-render through the app's own path: the reminder-months change handler calls refresh()
    window.__refresh = async () => {
      const sel = document.createElement('select');
      sel.dataset.change = 'months';
      sel.innerHTML = `<option value="${D.settings.reminderMonths}" selected>x</option>`;
      document.body.appendChild(sel);
      sel.dispatchEvent(new Event('change', { bubbles: true }));
      sel.remove();
      await new Promise((r) => setTimeout(r, 200));
    };
    window.__fake = (over) => {
      const base = state.students.find((s) => !s.archived && s.geo?.code === 'IDN');
      const s = { ...structuredClone({ ...base, geo: null }), geo: base.geo, history: [], notesList: [], archived: false, ...over };
      state.students.push(s);
      return s;
    };
  });
});

test('SEC-01 student text is never rendered as HTML (drawer, search, card)', async ({ page }) => {
  const ran = await page.evaluate(async () => {
    window.__xss = [];
    const p = (f) => `<img src=x onerror="window.__xss.push('${f}')">`;
    const fields = ['name', 'studentId', 'country', 'city', 'gender', 'programme', 'notes', 'visaExpiry', 'passportExpiry', 'intakeAdmission', 'emailSentDate'];
    const s = window.__fake({ id: 90001, renewalStatus: 'Waiting for documents', emailSent: true });
    for (const f of fields) s[f] = p(f);
    s.history = [{ date: p('history.date'), text: p('history.text') }];
    await window.__refresh();
    document.querySelector('.rail-btn[data-v="all"]').click();
    const search = document.querySelector('#search');
    search.value = 'img'; search.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, 300));
    document.querySelector('#drawer tr[data-id="90001"]').click();
    await new Promise((r) => setTimeout(r, 1200));
    return [...new Set(window.__xss)];
  });
  expect(ran).toEqual([]);
});

test('OUT-01 hero legend counts only active (non-archived) students', async ({ page }) => {
  const r = await page.evaluate(async () => {
    window.__fake({ id: 90002, archived: true });
    await window.__refresh();
    const legend = [...document.querySelectorAll('.legend b')].reduce((a, b) => a + +b.textContent, 0);
    return { legend, total: window.__app.D.stats(window.__app.state.students).total };
  });
  expect(r.legend).toBe(r.total);
});

test('OUT-02 a month bar and its list show the same number (archived excluded)', async ({ page }) => {
  const r = await page.evaluate(async () => {
    const { D, state } = window.__app;
    const s = window.__fake({ id: 90003, archived: true, visaExpiry: D.iso(D.addDays(D.TODAY, 3)), renewalStatus: 'Not yet' });
    await window.__refresh();
    const key = s.visaExpiry.slice(0, 7);
    const bar = D.stats(state.students).months.find((m) => m.key === key).count;
    document.querySelector(`#right .mbar[data-key="${key}"]`).click();
    await new Promise((res) => setTimeout(res, 300));
    return { bar, rows: document.querySelectorAll('#drawer tbody tr').length };
  });
  expect(r.rows).toBe(r.bar);
});

test('OUT-03 archived students are not offered in the top search', async ({ page }) => {
  const found = await page.evaluate(async () => {
    window.__fake({ id: 90004, name: 'Archived Testperson', studentId: 'ZZARCH1', archived: true });
    const i = document.querySelector('#search');
    i.value = 'zzarch1'; i.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, 200));
    return !!document.querySelector('#results [data-id="90004"]');
  });
  expect(found).toBe(false);
});

test('OUT-04 settings shows the real reminder period (desktop allows 0–24 months)', async ({ page }) => {
  await page.evaluate(() => { window.__app.D.settings.reminderMonths = 9; });
  await page.locator('[data-action="settings"]').click();
  await expect(page.locator('#settingsPop [data-change="months"]')).toHaveValue('9');
});

test('BTN-01 "Open in mail app" uses the edited subject and body', async ({ page }) => {
  await page.locator('.glabel[data-code="IDN"]').dispatchEvent('click');
  await page.locator('#left [data-action="student"]').first().click();
  await page.locator('#right [data-action="email"]').click();
  await page.locator('#modal [data-change="subject"]').fill('Edited subject');
  await page.locator('#modal [data-change="subject"]').blur();
  await page.locator('#modal [data-change="body"]').fill('Edited body text');
  const href = page.locator('#modal a[href^="mailto:"]');
  await expect(href).toHaveAttribute('href', /Edited%20subject/);
  await expect(href).toHaveAttribute('href', /Edited%20body%20text/);
});

test('BTN-02 Copy reports a failure instead of "copied"', async ({ page }) => {
  await page.evaluate(() => Object.defineProperty(navigator, 'clipboard', { value: { writeText: () => Promise.reject(new Error('denied')) }, configurable: true }));
  await page.locator('.glabel[data-code="IDN"]').dispatchEvent('click');
  await page.locator('#left [data-action="student"]').first().click();
  await page.locator('#right [data-action="email"]').click();
  await page.locator('#modal [data-action="email-copy"]').click();
  await expect(page.locator('.toast').last()).not.toContainText(/copied/i);
});

test('BTN-03 the "Int\'l Office" user pill does something or is removed', async ({ page }) => {
  const pill = page.locator('header').getByText("Int'l Office");
  if (await pill.count()) {
    const wired = await pill.first().evaluate((el) => !!el.closest('[data-action], a[href]'));
    expect(wired).toBe(true);
  }
});

test('KEY-01 Esc closes the email dialog while typing in it', async ({ page }) => {
  await page.locator('.glabel[data-code="IDN"]').dispatchEvent('click');
  await page.locator('#left [data-action="student"]').first().click();
  await page.locator('#right [data-action="email"]').click();
  await page.locator('#modal [data-change="subject"]').focus();
  await page.keyboard.press('Escape');
  await expect(page.locator('#modal')).not.toHaveClass(/show/);
  await expect(page.locator('#right [data-action="email"]')).toBeFocused(); // focus returns to the opener
});

test('A11Y-01 the email dialog takes focus and is modal', async ({ page }) => {
  await page.locator('.glabel[data-code="IDN"]').dispatchEvent('click');
  await page.locator('#left [data-action="student"]').first().click();
  await page.locator('#right [data-action="email"]').click();
  await expect(page.locator('#modal .dialog')).toHaveAttribute('aria-modal', 'true');
  expect(await page.evaluate(() => document.querySelector('#modal').contains(document.activeElement))).toBe(true);
});
