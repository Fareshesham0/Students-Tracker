import assert from 'node:assert/strict';
import { test } from 'vitest';
import { iso, reminderDate, settings } from '../../src/data.js';

const cases = [
  ['2026-03-31', '2026-02-28'],
  ['2028-03-31', '2028-02-29'],
  ['2026-05-31', '2026-04-30'],
  ['2026-01-31', '2025-12-31'],
  ['2026-03-15', '2026-02-15'],
];

for (const [visaExpiry, expected] of cases) {
  test(`a one-month reminder for ${visaExpiry} falls on ${expected}`, () => {
    const previousMonths = settings.reminderMonths;

    settings.reminderMonths = 1;

    try { assert.equal(iso(reminderDate({ visaExpiry })), expected); } finally { settings.reminderMonths = previousMonths; }
  });
}
