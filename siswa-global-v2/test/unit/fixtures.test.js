// Guards the fake import fixtures so Step 4 (CSV import) can rely on their shape.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, test } from 'vitest';

const dir = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'fixtures');
const read = (f) => fs.readFileSync(path.join(dir, f), 'utf8');

/** Minimal RFC 4180 split, only for checking the fixtures (the real parser comes in Step 4). */
function parse(text) {
  const rows = []; let row = []; let cell = ''; let q = false;
  text = text.replace(/^﻿/, '');
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (q) {
      if (c === '"' && text[i + 1] === '"') { cell += '"'; i++; } else if (c === '"') q = false; else cell += c;
    } else if (c === '"') q = true;
    else if (c === ',') { row.push(cell); cell = ''; }
    else if (c === '\n') { row.push(cell.replace(/\r$/, '')); rows.push(row); row = []; cell = ''; }
    else cell += c;
  }
  if (cell || row.length) { row.push(cell); rows.push(row); }
  return rows;
}

describe.each(['university-clean.csv', 'university-messy.csv'])('%s', (file) => {
  const rows = parse(read(file));
  test('title line, blank line, then the 21-column header', () => {
    expect(rows[0][0]).toMatch(/TEST DATA/);
    expect(rows[1]).toEqual(['']);
    expect(rows[2]).toHaveLength(21);
    expect(rows[2].slice(0, 4)).toEqual(['NO', 'STUDENT ID', 'STUDENT NAME', 'CITIZENSHIP STS']);
    expect(rows[2].at(-1)).toBe('Visa Expiry Date');
  });
  test('every data row has 21 cells', () => {
    for (const r of rows.slice(3)) expect(r).toHaveLength(21);
  });
  test('only fake e-mail domains', () => {
    const text = read(file);
    const domains = new Set([...text.matchAll(/@([\w.-]+)/g)].map((m) => m[1]));
    for (const d of domains) expect(d).toMatch(/example\.(edu|com)$/);
  });
});

test('messy fixture carries the problems the importer must handle', () => {
  const raw = read('university-messy.csv');
  expect(raw.startsWith('﻿')).toBe(true);
  expect(raw).toContain('\r\n');
  const rows = parse(raw).slice(3);
  const ids = rows.map((r) => r[1]).filter(Boolean);
  expect(new Set(ids).size).toBeLessThan(ids.length); // duplicate ID
  expect(rows.some((r) => r[2].startsWith('='))).toBe(true); // formula payload
  expect(rows.some((r) => r[2].includes('<img'))).toBe(true); // HTML payload
  expect(rows.some((r) => r[20] === 'Pending EMGS')).toBe(true); // free-text date
  expect(rows.some((r) => /^\d{2}\/\d{2}\/\d{4}$/.test(r[20]))).toBe(true); // dd/mm/yyyy
});

test('broken fixture has no university header', () => {
  expect(read('broken-no-header.csv')).not.toMatch(/STUDENT ID/i);
});
