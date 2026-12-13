// Laptop layout: panels, globe position, buttons, card tabs, labels and keyboard.
// Runs at the three laptop sizes the app is built for. Demo data only.
import { expect, test } from '@playwright/test';

const SIZES = [
  { width: 1280, height: 720 },
  { width: 1366, height: 768 },
  { width: 1920, height: 1080 },
];

async function open(page) {
  await page.goto('/');
  await page.evaluate(() => localStorage.clear());
  await page.reload();
  await page.waitForFunction(() => window.__app?.state && document.querySelector('.glabel[data-code]'));
  await page.waitForTimeout(900); // let the camera settle into the free area
}

const rect = (page, sel) => page.locator(sel).first().evaluate((el) => el.getBoundingClientRect().toJSON());

for (const size of SIZES) {
  test.describe(`${size.width}x${size.height}`, () => {
    test.use({ viewport: size });

    test('side panels fit without scrolling, nothing overlaps', async ({ page }) => {
      await open(page);
      const fits = await page.evaluate(() => {
        const s = document.querySelector('#right .stats'), l = document.querySelector('#left');
        return { stats: s.scrollHeight <= s.clientHeight + 1, left: l.scrollHeight <= l.clientHeight + 1 };
      });
      expect(fits).toEqual({ stats: true, left: true });
      const right = await rect(page, '#right'), ctl = await rect(page, '#mapctl'), peek = await rect(page, '#peek');
      expect(right.bottom).toBeLessThanOrEqual(ctl.top);
      const left = await rect(page, '#left .hero');
      expect(peek.left).toBeGreaterThanOrEqual(left.right - 1);
      expect(peek.right).toBeLessThanOrEqual(right.left + 1);
    });

    test('globe is centred in the free area between the panels', async ({ page }) => {
      await open(page);
      const r = await page.evaluate(() => {
        const g = window.__app.globe, v = g.view;
        const c = g.camera.position.clone().set(0, 0, 0).project(g.camera);
        return { v, cx: ((c.x + 1) / 2) * g.w, cy: ((1 - c.y) / 2) * g.h };
      });
      expect(r.v.w).toBeGreaterThan(300);
      expect(Math.abs(r.cx - (r.v.x + r.v.w / 2))).toBeLessThan(4);
      expect(Math.abs(r.cy - (r.v.y + r.v.h / 2))).toBeLessThan(4);
      // no visible label sits under a side panel
      const under = await page.evaluate(() => {
        const L = document.querySelector('#left').getBoundingClientRect(), R = document.querySelector('#right').getBoundingClientRect();
        return [...document.querySelectorAll('.glabel')].filter((el) => +el.style.opacity > 0.05).some((el) => {
          const b = el.getBoundingClientRect(), x = b.left + b.width / 2;
          return x < L.right - 4 || x > R.left + 4;
        });
      });
      expect(under).toBe(false);
    });

    test('Due today peek shows the top 3 and stays closed for the day', async ({ page }) => {
      await open(page);
      const due = await page.evaluate(() => window.__app.state.students.filter((s) => !s.archived && window.__app.D.dueToday(s)).length);
      await expect(page.locator('body')).not.toHaveClass(/drawer-open/);
      await expect(page.locator('#peek .prow')).toHaveCount(Math.min(3, due));
      await expect(page.locator('#peek .peek-all')).toContainText(`See all ${due}`);
      await page.locator('#peek [data-action="peek-close"]').click();
      await expect(page.locator('#peek')).not.toHaveClass(/show/);
      await page.reload();
      await page.waitForFunction(() => window.__app?.state && document.querySelector('.glabel[data-code]'));
      await expect(page.locator('#peek')).not.toHaveClass(/show/);
    });
  });
}

test.describe('1366x768 behaviour', () => {
  test.use({ viewport: { width: 1366, height: 768 } });

  test('no dead or duplicate buttons; each has a name', async ({ page }) => {
    await open(page);
    await expect(page.locator('.user, .bell, .theme-toggle, #coords')).toHaveCount(0);
    const actions = await page.locator('#rail [data-action]').evaluateAll((els) => els.map((e) => `${e.dataset.action}:${e.dataset.v || ''}`));
    expect(new Set(actions).size).toBe(actions.length);
    for (const b of await page.locator('#rail button, #top button, #mapctl button').all()) {
      expect(await b.evaluate((el) => !!el.closest('[data-action]'))).toBe(true);
      expect(await b.evaluate((el) => !!(el.getAttribute('aria-label') || el.title || el.textContent.trim()))).toBe(true);
    }
  });

  test('student card has tabs and the main button stays on screen', async ({ page }) => {
    await open(page);
    await page.locator('#peek [data-action="student"]').first().click();
    const tabs = page.locator('#right .ctabs [role="tab"]');
    await expect(tabs).toHaveCount(4);
    for (const name of ['Documents', 'Profile', 'History', 'Overview']) {
      await tabs.filter({ hasText: name }).click();
      await expect(tabs.filter({ hasText: name })).toHaveAttribute('aria-selected', 'true');
      const btn = await rect(page, '#right [data-action="email"]');
      expect(btn.bottom).toBeLessThanOrEqual(768);
      expect(btn.height).toBeGreaterThan(30);
    }
    await tabs.filter({ hasText: 'Profile' }).click();
    await expect(page.locator('#right [data-field="programme"]')).toBeVisible();
  });

  test('arcs only for countries with students due today', async ({ page }) => {
    await open(page);
    const r = await page.evaluate(() => {
      const { globe, D, state } = window.__app;
      return { arcs: [...globe.arcs.keys()].sort(), due: D.byCountry(state.students).filter((g) => g.due > 0).map((g) => g.code).sort() };
    });
    expect(r.arcs.length).toBeGreaterThan(0);
    expect(r.arcs).toEqual(r.due);
    await page.locator('#rail [data-action="settings"]').click();
    await expect(page.locator('#settingsPop')).not.toContainText('Only show urgent arcs');
  });

  test('compact labels keep the country code', async ({ page }) => {
    await open(page);
    const ok = await page.locator('.glabel.compact').evaluateAll((els) => els.every((el) => {
      const b = el.querySelector('b');
      return b && getComputedStyle(b).display !== 'none' && b.textContent.length === 3;
    }));
    expect(ok).toBe(true);
  });

  test('Esc goes back one level at a time', async ({ page }) => {
    await open(page);
    await page.locator('.glabel[data-code="IDN"]').dispatchEvent('click');
    await page.locator('#left [data-action="student"]').first().click();
    await page.locator('#right .ctabs [role="tab"]').first().focus();
    await page.keyboard.press('Escape');
    await expect(page.locator('#right')).not.toHaveClass(/card-mode/);
    await expect(page.locator('#left .country')).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(page.locator('#left .hero')).toBeVisible();
    await expect(page.locator('.glabel.sel')).toHaveCount(0);
  });

  test('list rows have Draft email and Open buttons', async ({ page }) => {
    await open(page);
    await page.locator('#peek .peek-all').click();
    await expect(page.locator('body')).toHaveClass(/drawer-open/);
    const row = page.locator('#drawer tbody tr').first();
    await row.locator('[data-action="row-email"]').click();
    await expect(page.locator('#modal')).toHaveClass(/show/);
    await page.keyboard.press('Escape');
    await expect(page.locator('#modal')).not.toHaveClass(/show/);
    await row.locator('.ract [data-action="student"]').click();
    await expect(page.locator('#right')).toHaveClass(/card-mode/);
  });

  test('there is no 2D view: the map controls are zoom and home only', async ({ page }) => {
    await open(page);
    await expect(page.locator('[data-action="view"]')).toHaveCount(0);
    await expect(page.locator('#mapctl [data-action="zoom-in"]')).toBeVisible();
  });

  test('Settings shows a summary and the file path only on request; theme is remembered', async ({ page }) => {
    await open(page);
    await page.locator('#rail [data-action="settings"]').click();
    const pop = page.locator('#settingsPop');
    await expect(pop).toBeVisible();
    await expect(pop.locator('.src-path')).toBeHidden();
    await page.keyboard.press('Escape');
    await page.locator('#themeBtn').click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
    await page.reload();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  });

  test('study status can be changed, and a new one added (editing)', async ({ page }) => {
    await open(page);
    await page.locator('#peek [data-action="student"]').first().click();
    await page.locator('#right .ctabs [role="tab"]', { hasText: 'Profile' }).click();
    const sel = page.locator('#right [data-change="study"]');
    await sel.selectOption('Defer (NonMC)');
    await expect(sel).toHaveValue('Defer (NonMC)');
    await sel.selectOption('__new');
    await page.locator('#right [data-change="study-new"]').fill('Deferred (Medical)');
    await page.keyboard.press('Enter');
    await expect(page.locator('#right [data-change="study"]')).toHaveValue('Deferred (Medical)');
    await page.reload();
    await page.waitForFunction(() => window.__app?.state && document.querySelector('.glabel[data-code]'));
    await page.locator('#rail [data-action="open-drawer"][data-v="all"]').click();
    await expect(page.locator('#drawer [data-change="filter"] option', { hasText: 'Deferred (Medical)' })).toHaveCount(1);
  });

  test('dark / light toggle in the header', async ({ page }) => {
    await open(page);
    const btn = page.locator('#themeBtn');
    await expect(btn).toHaveAttribute('aria-label', 'Switch to light mode');
    await btn.click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
    await expect(btn).toHaveAttribute('aria-label', 'Switch to dark mode');
    await btn.click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  });
});
