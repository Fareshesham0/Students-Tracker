// Turns an uploaded file into tables of text cells: { kind, sheets: [{ name, rows: string[][] }] }.
// CSV / TSV, Excel .xlsx, Word .docx (tables) and old Excel .xls. Runs in the browser: the file never leaves the PC.
import { listZip, readText, ZipError } from './zip.js';
import { readXls } from './xls.js';

export const MAX_BYTES = 10 * 1024 * 1024;
const MAX_ROWS = 100000;

export class ImportError extends Error {}

const ext = (name) => (String(name).toLowerCase().match(/\.([a-z0-9]+)$/) || [])[1] || '';

/** Main entry: name is used for the file type, bytes is a Uint8Array or ArrayBuffer. */
export async function readTable(name, bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  if (!b.length) throw new ImportError('The file is empty.');
  if (b.length > MAX_BYTES) throw new ImportError(`The file is ${(b.length / 1048576).toFixed(1)} MB. The limit is 10 MB.`);
  const e = ext(name);
  const isZip = b[0] === 0x50 && b[1] === 0x4b;
  const isOle = b[0] === 0xd0 && b[1] === 0xcf && b[2] === 0x11 && b[3] === 0xe0;
  try {
    if (isZip) {
      const zip = listZip(b);
      if (zip.entries.has('xl/workbook.xml')) return { kind: 'xlsx', sheets: await readXlsx(zip) };
      if (zip.entries.has('word/document.xml')) return { kind: 'docx', sheets: await readDocx(zip) };
      throw new ImportError('This zip file is not an Excel (.xlsx) or Word (.docx) file.');
    }
    if (isOle) return { kind: 'xls', sheets: readXls(b) };
    if (['xlsx', 'xlsm', 'docx', 'xls', 'doc'].includes(e)) {
      throw new ImportError(e === 'doc' ? 'Old Word .doc files are not supported: save it as .docx and try again.' : `This doesn't look like a real .${e} file. Is it damaged, or renamed?`);
    }
    if (e === 'json' && /"students"\s*:/.test(decodeText(b.subarray(0, 65536)))) throw new ImportError("This is a data file, not a student list. To bring in Fares's app data, use Settings.");
    if (!['csv', 'txt', 'tsv', ''].includes(e)) throw new ImportError('Choose a .csv, .xlsx, .xls or .docx file.');
    const text = decodeText(b);
    if (/[\u0000-\u0008\u000e-\u001f]/.test(text.slice(0, 4096))) throw new ImportError("This file isn't text: choose a .csv, .xlsx, .xls or .docx file.");
    return { kind: 'csv', sheets: [{ name: 'CSV', rows: parseCsv(text) }] };
  } catch (err) {
    if (err instanceof ImportError) throw err;
    if (err instanceof ZipError) throw new ImportError(`The file could not be opened: ${err.message}.`);
    throw new ImportError(`The file could not be read (${err.message || err}).`);
  }
}

// ------------------------------------------------------------ text and CSV
/** UTF-8 (with or without BOM), UTF-16 with BOM, otherwise Windows-1252 (Excel's "CSV" on Windows). */
export function decodeText(b) {
  if (b[0] === 0xef && b[1] === 0xbb && b[2] === 0xbf) return new TextDecoder('utf-8').decode(b.subarray(3));
  if (b[0] === 0xff && b[1] === 0xfe) return new TextDecoder('utf-16le').decode(b.subarray(2));
  if (b[0] === 0xfe && b[1] === 0xff) return new TextDecoder('utf-16be').decode(b.subarray(2));
  try { return new TextDecoder('utf-8', { fatal: true }).decode(b); } catch { return new TextDecoder('windows-1252').decode(b); }
}

/** RFC 4180 CSV. The delimiter (comma, semicolon or tab) is guessed from the first lines. */
export function parseCsv(text) {
  const sample = text.slice(0, 5000).split(/\r?\n/).slice(0, 10).join('\n');
  const count = (ch) => sample.split(ch).length;
  const delim = [',', ';', '\t'].sort((a, b) => count(b) - count(a))[0];
  const rows = []; let row = [], cell = '', q = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (q) {
      if (c === '"') { if (text[i + 1] === '"') { cell += '"'; i++; } else q = false; }
      else cell += c;
    } else if (c === '"' && cell === '') q = true;
    else if (c === delim) { row.push(cell); cell = ''; }
    else if (c === '\n' || c === '\r') {
      if (c === '\r' && text[i + 1] === '\n') i++;
      row.push(cell); rows.push(row); row = []; cell = '';
      if (rows.length > MAX_ROWS) throw new ImportError('The file has more than 100,000 rows.');
    } else cell += c;
  }
  if (cell !== '' || row.length) { row.push(cell); rows.push(row); }
  return rows;
}

// ------------------------------------------------------------ XML helpers (OOXML is regular enough for this)
const ENT = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'" };
export const unxml = (s) => String(s).replace(/&(#x[0-9a-f]+|#\d+|amp|lt|gt|quot|apos);/gi, (_, e) => (e[0] === '#' ? String.fromCodePoint(e[1] === 'x' || e[1] === 'X' ? parseInt(e.slice(2), 16) : +e.slice(1)) : ENT[e.toLowerCase()]));
const attr = (tag, name) => { const m = tag.match(new RegExp(`\\s${name}="([^"]*)"`)); return m ? unxml(m[1]) : null; };
const texts = (xml, tag) => [...xml.matchAll(new RegExp(`<${tag}(?:\\s[^>]*)?>([\\s\\S]*?)</${tag}>`, 'g'))].map((m) => unxml(m[1])).join('');
const colIndex = (ref) => { const m = /^([A-Z]+)/.exec(ref || ''); if (!m) return -1; let n = 0; for (const ch of m[1]) n = n * 26 + (ch.charCodeAt(0) - 64); return n - 1; };

// ------------------------------------------------------------ Excel .xlsx
async function readXlsx(zip) {
  const wb = await readText(zip, 'xl/workbook.xml');
  const relsXml = (await readText(zip, 'xl/_rels/workbook.xml.rels')) || '';
  const rels = new Map([...relsXml.matchAll(/<Relationship\b[^>]*>/g)].map((m) => [attr(m[0], 'Id'), attr(m[0], 'Target')]));
  const ssXml = (await readText(zip, 'xl/sharedStrings.xml')) || '';
  const shared = [...ssXml.matchAll(/<si>([\s\S]*?)<\/si>/g)].map((m) => texts(m[1], 't'));
  const sheets = [];
  for (const m of [...wb.matchAll(/<sheet\b[^>]*>/g)].slice(0, 30)) {
    const target = rels.get(attr(m[0], 'r:id'));
    if (!target) continue;
    const path = target.startsWith('/') ? target.slice(1) : `xl/${target.replace(/^\.\//, '')}`;
    const xml = await readText(zip, path);
    if (xml) sheets.push({ name: attr(m[0], 'name') || path, rows: xlsxRows(xml, shared) });
  }
  if (!sheets.length) throw new ImportError('The Excel file has no readable sheets.');
  return sheets;
}
function xlsxRows(xml, shared) {
  const rows = [];
  let next = 0;
  for (const rm of xml.matchAll(/<row\b([^>]*?)(?:\/>|>([\s\S]*?)<\/row>)/g)) {
    const r = Number(attr(rm[0].slice(0, rm[0].indexOf('>') + 1), 'r')) || next + 1;
    if (r > MAX_ROWS) throw new ImportError('The sheet has more than 100,000 rows.');
    while (rows.length < r - 1) rows.push([]);
    const row = [];
    let col = 0;
    for (const cm of (rm[2] || '').matchAll(/<c\b([^>]*?)(?:\/>|>([\s\S]*?)<\/c>)/g)) {
      const head = `<c${cm[1]}>`;
      const ci = colIndex(attr(head, 'r'));
      col = ci >= 0 ? ci : col;
      const t = attr(head, 't'), body = cm[2] || '';
      const v = (body.match(/<v>([\s\S]*?)<\/v>/) || [])[1];
      let value = '';
      if (t === 's') value = shared[Number(v)] ?? '';
      else if (t === 'inlineStr') value = texts(body, 't');
      else if (t === 'b') value = v === '1' ? 'TRUE' : 'FALSE';
      else if (t === 'e') value = '';
      else value = v == null ? '' : unxml(v); // numbers, and formula results (the cached value; the formula itself is never used)
      while (row.length < col) row.push('');
      row[col] = value;
      col++;
    }
    rows[r - 1] = row;
    next = r;
  }
  return rows;
}

// ------------------------------------------------------------ Word .docx (tables)
async function readDocx(zip) {
  const xml = await readText(zip, 'word/document.xml');
  const tables = [...xml.matchAll(/<w:tbl>([\s\S]*?)<\/w:tbl>/g)].map((m, i) => ({
    name: `Table ${i + 1}`,
    rows: [...m[1].matchAll(/<w:tr\b[\s\S]*?<\/w:tr>/g)].map((tr) => {
      const row = [];
      for (const tc of tr[0].matchAll(/<w:tc>([\s\S]*?)<\/w:tc>/g)) {
        const paras = [...tc[1].matchAll(/<w:p\b[\s\S]*?<\/w:p>/g)].map((p) => p[0].replace(/<w:tab\/>/g, '<w:t> </w:t>')).map((p) => texts(p, 'w:t')).filter((t) => t.trim());
        row.push(paras.join(' '));
        const span = Number((tc[1].match(/<w:gridSpan w:val="(\d+)"/) || [])[1] || 1);
        for (let k = 1; k < Math.min(span, 50); k++) row.push('');
      }
      return row;
    }),
  }));
  if (!tables.length) throw new ImportError('The Word file has no table. Put the student list in a table and try again.');
  return tables;
}
