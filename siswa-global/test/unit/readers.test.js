// File readers for the import: CSV, Excel .xlsx, Word .docx and old Excel .xls. Fake data only.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, test } from 'vitest';
import { readTable, parseCsv, decodeText, ImportError, MAX_BYTES } from '../../src/import/readers.js';
import { listZip, readText, writeZip } from '../../src/import/zip.js';
import { makeXlsx, makeDocx, makeXls, zipDeflate } from './helpers/make-files.mjs';

const fixtures = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'fixtures');
const fixture = (f) => fs.readFileSync(path.join(fixtures, f));

describe('CSV', () => {
  test('the university export: title line, blank line, header, students', async () => {
    const t = await readTable('university-clean.csv', fixture('university-clean.csv'));
    expect(t.kind).toBe('csv');
    const rows = t.sheets[0].rows;
    expect(rows[0][0]).toMatch(/TEST DATA/);
    expect(rows[2]).toContain('STUDENT NAME');
    expect(rows[2]).toHaveLength(21);
  });
  test('quoted commas, quotes and line breaks inside a cell', () => {
    expect(parseCsv('a,b\n"x, y","say ""hi""\nthere"\n')).toEqual([['a', 'b'], ['x, y', 'say "hi"\nthere']]);
  });
  test('semicolon and tab files are recognised', () => {
    expect(parseCsv('Name;Visa Expiry\nAli;01/02/2027')).toEqual([['Name', 'Visa Expiry'], ['Ali', '01/02/2027']]);
    expect(parseCsv('Name\tVisa\nAli\tx')).toEqual([['Name', 'Visa'], ['Ali', 'x']]);
  });
  test('UTF-8 with BOM, UTF-16 and Windows-1252 text all decode', () => {
    expect(decodeText(Buffer.from('﻿José', 'utf8'))).toBe('José');
    expect(decodeText(Buffer.concat([Buffer.from([0xff, 0xfe]), Buffer.from('Zoë', 'utf16le')]))).toBe('Zoë');
    expect(decodeText(Buffer.from([0x4a, 0x6f, 0x73, 0xe9]))).toBe('José'); // é in Windows-1252
  });
});

describe('Excel .xlsx', () => {
  const file = makeXlsx([
    { name: 'Students', rows: [
      ['LIST (TEST DATA)'],
      [],
      ['STUDENT NAME', 'STUDENT ID', 'Visa Expiry Date', null, 'Notes'],
      ['Test Alpha', 'inline:TA001', 46387, null, 'A & B <ok>'],
      ['Test Beta', 'TB002', 46400.5, 'skipped column has a value', ''],
    ] },
    { name: 'Other', rows: [['x']] },
  ]);
  test('reads every sheet, shared and inline strings, numbers and gaps', async () => {
    const t = await readTable('list.xlsx', file);
    expect(t.kind).toBe('xlsx');
    expect(t.sheets.map((s) => s.name)).toEqual(['Students', 'Other']);
    const rows = t.sheets[0].rows;
    expect(rows[1]).toEqual([]);
    expect(rows[3]).toEqual(['Test Alpha', 'TA001', '46387', '', 'A & B <ok>']);
    expect(rows[4][2]).toBe('46400.5');
    expect(rows[4][3]).toBe('skipped column has a value');
  });
  test('a file that lies about its unpacked size is refused (zip bomb guard)', async () => {
    const bomb = zipDeflate([
      ['xl/workbook.xml', '<workbook><sheets><sheet name="S" sheetId="1" r:id="rId1"/></sheets></workbook>'],
      ['xl/_rels/workbook.xml.rels', '<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>'],
      ['xl/worksheets/sheet1.xml', 'A'.repeat(200000)],
    ], { sizeOverride: 10 });
    await expect(readTable('bomb.xlsx', bomb)).rejects.toThrow(/could not be read|could not be opened/);
  });
  test('our own stored zip writer round-trips through the reader', async () => {
    const z = listZip(writeZip([['a.txt', 'hello'], ['b/c.xml', '<x/>']]));
    expect(await readText(z, 'a.txt')).toBe('hello');
    expect(await readText(z, 'b/c.xml')).toBe('<x/>');
  });
});

describe('Word .docx', () => {
  test('reads tables: several paragraphs join, merged cells keep columns lined up', async () => {
    const file = makeDocx([[
      ['Student Name', 'Student ID', 'Address'],
      ['Test Alpha', 'TA001', { paras: ['No. 1, Jalan Ujian', 'Kuala Lumpur'] }],
      [{ span: 2, text: 'merged' }, 'end'],
    ]]);
    const t = await readTable('list.docx', file);
    expect(t.kind).toBe('docx');
    expect(t.sheets[0].rows).toEqual([
      ['Student Name', 'Student ID', 'Address'],
      ['Test Alpha', 'TA001', 'No. 1, Jalan Ujian Kuala Lumpur'],
      ['merged', '', 'end'],
    ]);
  });
  test('a Word file with no table says so', async () => {
    await expect(readTable('letter.docx', makeDocx([]))).rejects.toThrow(/has no table/);
  });
});

describe('old Excel .xls', () => {
  test('reads shared strings, inline labels, whole numbers, decimals and non-Latin names', async () => {
    const file = makeXls([
      ['STUDENT NAME', 'STUDENT ID', 'Visa Expiry Date', 'Fee'],
      ['Test Alpha', 'label:TA001', 46387, 12.75],
      ['علي تجربة', 'TB002', 46400, null],
    ]);
    const t = await readTable('list.xls', file);
    expect(t.kind).toBe('xls');
    expect(t.sheets[0].name).toBe('Sheet1');
    expect(t.sheets[0].rows).toEqual([
      ['STUDENT NAME', 'STUDENT ID', 'Visa Expiry Date', 'Fee'],
      ['Test Alpha', 'TA001', '46387', '12.75'],
      ['علي تجربة', 'TB002', '46400'],
    ]);
  });
  test('a password-protected .xls is explained, not crashed on', async () => {
    await expect(readTable('locked.xls', makeXls([['a']], { password: true }))).rejects.toThrow(/password/);
  });
});

describe('wrong or unsafe files are refused with a clear message', () => {
  const cases = [
    ['empty', 'a.csv', Buffer.alloc(0), /empty/],
    ['too big', 'a.csv', Buffer.alloc(MAX_BYTES + 1, 0x41), /limit is 10 MB/],
    ['renamed text', 'list.xlsx', Buffer.from('Name,Visa\nA,B'), /doesn't look like a real \.xlsx/],
    ['old Word', 'list.doc', Buffer.from('xx'), /\.doc files are not supported/],
    ['a Siswa Global data file', 'renewal_data.json', Buffer.from('{"format":"x","students":[]}'), /data file, not a student list/],
    ['a picture', 'photo.png', Buffer.from([0x89, 0x50, 0x4e, 0x47]), /Choose a \.csv/],
    ['binary named .csv', 'a.csv', Buffer.from([0x41, 0x00, 0x01, 0x02, 0x41]), /isn't text/],
    ['a damaged zip', 'a.xlsx', Buffer.from([0x50, 0x4b, 0x03, 0x04, 0, 0, 0, 0]), /could not be opened/],
  ];
  test.each(cases)('%s', async (_, name, bytes, msg) => {
    const p = readTable(name, bytes);
    await expect(p).rejects.toBeInstanceOf(ImportError);
    await expect(p).rejects.toThrow(msg);
  });
});
