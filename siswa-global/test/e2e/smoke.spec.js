// Smoke test of the main flows on demo data (see playwright.config.js: RR_DATA points at an empty folder).
import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
  page.errors = [];
  page.on('pageerror', (e) => page.errors.push(`pageerror: ${e.message}`));
  page.on('console', (m) => {
    // Missing remote textures (offline PC) are not checked here.
    if (m.type() === 'error' && !/Failed to load resource|net::ERR_/.test(m.text())) page.errors.push(m.text());
  });
  await page.goto('/');
  await page.waitForFunction(() => window.__app?.state && document.querySelector('[data-code]'));
});

test.afterEach(async ({ page }) => {
  expect(page.errors, 'no script errors').toEqual([]);
});

test('loads demo data with title, stats and globe labels', async ({ page }) => {
  await expect(page).toHaveTitle(/Siswa Global/);
  await expect(page.getByText('Demo data', { exact: false }).first()).toBeVisible();
  await expect(page.locator('[data-code]')).not.toHaveCount(0);
  await expect(page.locator('canvas').first()).toBeVisible();
});

test('country → student card → back', async ({ page }) => {
  await page.locator('.glabel[data-code="IDN"]').dispatchEvent('click');
  const firstStudent = page.locator('#left [data-action="student"]').first();
  await expect(firstStudent).toBeVisible();
  await firstStudent.click();
  const back = page.locator('#right [data-action="close-card"]');
  await expect(back).toBeVisible();
  await expect(page.locator('#right')).toContainText('Indonesia');
  await back.click();
  await expect(back).toHaveCount(0);
});

test('Due today list opens from the hero link and lists students', async ({ page }) => {
  await page.locator('#left [data-action="open-drawer"][data-v="due"]').click();
  await expect(page.locator('body')).toHaveClass(/drawer-open/);
  const rows = page.locator('#drawer tbody tr');
  await expect(rows.first()).toBeVisible();
  const due = await page.evaluate(() => window.__app.D.stats(window.__app.state.students ?? []).dueToday.length);
  if (due) await expect(rows).toHaveCount(due);
});
