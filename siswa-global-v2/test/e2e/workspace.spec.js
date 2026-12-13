import { test, expect } from '@playwright/test';

test.use({ reducedMotion: 'reduce' });

test('expanded navigation, theme contrast and separated globe labels', async ({ page }) => {
  await page.goto('/');
  await page.waitForSelector('.glabel:not([hidden])');
  const toggle = page.locator('[data-action="expand-nav"]');
  await toggle.click();
  await expect(toggle).toHaveAttribute('aria-expanded', 'true');
  await expect(page.locator('#rail [data-action="import-file"] span')).toBeVisible();
  const status = page.locator('.kpi.u-crit .val');
  const dark = await status.evaluate(el => getComputedStyle(el).color);
  await page.click('#themeBtn');
  await expect(status).not.toHaveCSS('color', dark);
  for (const width of [1280, 1366, 1920]) {
    await page.setViewportSize({ width, height: Math.round(width * 9 / 16) });
    await page.waitForFunction(() => document.querySelectorAll('.glabel:not([hidden])').length >= 2);
    const overlap = await page.locator('.glabel:not([hidden]) .pill').evaluateAll(nodes => {
      const boxes = nodes.map(n => n.getBoundingClientRect());
      return boxes.some((a, i) => boxes.slice(i + 1).some(b =>
        a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top));
    });
    expect(overlap).toBe(false);
  }
  await toggle.click();
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
});
