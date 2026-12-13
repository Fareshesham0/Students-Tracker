// Builds small fake .xlsx, .docx and .xls files in memory for the import tests (no Office or Python needed).
// Only fake data goes in here.
import zlib from 'node:zlib';
import { crc32 } from '../../../src/import/zip.js';

const enc = new TextEncoder();
const x = (v) => String(v).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

/** Zip with deflate (method 8), like Excel and Word write. sizeOverride fakes a lying size field. */
export function zipDeflate(files, { sizeOverride } = {}) {
  const parts = [], central = [];
  let offset = 0;
  const w16 = (v) => [v & 0xff, (v >>> 8) & 0xff];
  const w32 = (v) => [v & 0xff, (v >>> 8) & 0xff, (v >>> 16) & 0xff, (v >>> 24) & 0xff];
  for (const [name, content] of files) {
    const data = typeof content === 'string' ? enc.encode(content) : content;
    const packed = zlib.deflateRawSync(data);
    const nm = enc.encode(name), crc = crc32(data), size = sizeOverride ?? data.length;
    const head = Uint8Array.from([...w32(0x04034b50), ...w16(20), ...w16(0x0800), ...w16(8), ...w16(0), ...w16(0x21), ...w32(crc), ...w32(packed.length), ...w32(size), ...w16(nm.length), ...w16(0)]);
    parts.push(head, nm, packed);
    central.push(Uint8Array.from([...w32(0x02014b50), ...w16(20), ...w16(20), ...w16(0x0800), ...w16(8), ...w16(0), ...w16(0x21), ...w32(crc), ...w32(packed.length), ...w32(size), ...w16(nm.length), ...w16(0), ...w16(0), ...w16(0), ...w16(0), ...w32(0), ...w32(offset)]), nm);
    offset += head.length + nm.length + packed.length;
  }
  const cdSize = central.reduce((n, p) => n + p.length, 0);
  const end = Uint8Array.from([...w32(0x06054b50), ...w16(0), ...w16(0), ...w16(files.length), ...w16(files.length), ...w32(cdSize), ...w32(offset), ...w16(0)]);
  return Buffer.concat([...parts, ...central, end]);
}

const colName = (i) => { let s = ''; for (i++; i > 0; i = Math.floor((i - 1) / 26)) s = String.fromCharCode(65 + ((i - 1) % 26)) + s; return s; };

/** rows: arrays of strings / numbers / null (empty cell, left out like Excel does). Strings go to the shared table,
 *  except ones starting with "inline:" which become inline strings. */
export function makeXlsx(sheets) {
  const shared = [];
  const si = (t) => { let i = shared.indexOf(t); if (i < 0) { i = shared.length; shared.push(t); } return i; };
  const sheetXml = (rows) => `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>${
    rows.map((r, ri) => `<row r="${ri + 1}">${r.map((v, ci) => {
      if (v == null || v === '') return '';
      const ref = `${colName(ci)}${ri + 1}`;
      if (typeof v === 'number') return `<c r="${ref}"><v>${v}</v></c>`;
      if (v.startsWith('inline:')) return `<c r="${ref}" t="inlineStr"><is><t>${x(v.slice(7))}</t></is></c>`;
      return `<c r="${ref}" t="s"><v>${si(v)}</v></c>`;
    }).join('')}</row>`).join('')}</sheetData></worksheet>`;
  const files = [
    ['[Content_Types].xml', '<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>'],
    ['xl/workbook.xml', `<?xml version="1.0"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${
      sheets.map((s, i) => `<sheet name="${x(s.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>`).join('')}</sheets></workbook>`],
    ['xl/_rels/workbook.xml.rels', `<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${
      sheets.map((s, i) => `<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>`).join('')}</Relationships>`],
    ...sheets.map((s, i) => [`xl/worksheets/sheet${i + 1}.xml`, sheetXml(s.rows)]),
  ];
  files.push(['xl/sharedStrings.xml', `<?xml version="1.0"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">${shared.map((t) => `<si><t xml:space="preserve">${x(t)}</t></si>`).join('')}</sst>`]);
  return zipDeflate(files);
}

/** tables: arrays of rows of cells; a cell may be a string, or { paras: [..] } for several paragraphs, or { span: n, text }. */
export function makeDocx(tables, { before = 'Student list (TEST DATA)' } = {}) {
  const cell = (c) => {
    const o = typeof c === 'string' ? { paras: [c] } : c.paras ? c : { paras: [c.text], span: c.span };
    return `<w:tc><w:tcPr>${o.span ? `<w:gridSpan w:val="${o.span}"/>` : ''}</w:tcPr>${o.paras.map((p) => `<w:p><w:r><w:t xml:space="preserve">${x(p)}</w:t></w:r></w:p>`).join('')}</w:tc>`;
  };
  const body = `<w:p><w:r><w:t>${x(before)}</w:t></w:r></w:p>${tables.map((t) => `<w:tbl><w:tblPr/>${t.map((r) => `<w:tr>${r.map(cell).join('')}</w:tr>`).join('')}</w:tbl>`).join('<w:p/>')}`;
  return zipDeflate([
    ['[Content_Types].xml', '<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>'],
    ['word/document.xml', `<?xml version="1.0"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>${body}</w:body></w:document>`],
  ]);
}

// ------------------------------------------------------------ old Excel .xls (BIFF8 inside a Compound File)
function rec(type, bytes) { const b = Buffer.alloc(4 + bytes.length); b.writeUInt16LE(type, 0); b.writeUInt16LE(bytes.length, 2); Buffer.from(bytes).copy(b, 4); return b; }
const u16 = (v) => { const b = Buffer.alloc(2); b.writeUInt16LE(v); return b; };
const u32 = (v) => { const b = Buffer.alloc(4); b.writeUInt32LE(v >>> 0); return b; };
const xlsString = (s, lenBytes) => {
  const wide = /[^\x00-\xff]/.test(s);
  const len = lenBytes === 1 ? Buffer.from([s.length]) : u16(s.length);
  return Buffer.concat([len, Buffer.from([wide ? 1 : 0]), wide ? Buffer.from(s, 'utf16le') : Buffer.from(s, 'latin1')]);
};

/** rows of strings / numbers / null. Numbers that are whole and small are written as RK records, others as NUMBER.
 *  Strings starting with "label:" are written as inline LABEL records, the rest through the shared string table. */
export function makeXls(rows, { sheetName = 'Sheet1', password = false } = {}) {
  const strings = [];
  const si = (t) => { let i = strings.indexOf(t); if (i < 0) { i = strings.length; strings.push(t); } return i; };
  const cells = [];
  rows.forEach((r, ri) => r.forEach((v, ci) => {
    if (v == null || v === '') return;
    const head = Buffer.concat([u16(ri), u16(ci), u16(15)]);
    if (typeof v === 'number') {
      if (Number.isInteger(v) && Math.abs(v) < 2 ** 29) cells.push(rec(0x027e, Buffer.concat([head, u32((v << 2) | 2)])));
      else { const d = Buffer.alloc(8); d.writeDoubleLE(v); cells.push(rec(0x0203, Buffer.concat([head, d]))); }
    } else if (v.startsWith('label:')) cells.push(rec(0x0204, Buffer.concat([head, xlsString(v.slice(6), 2)])));
    else cells.push(rec(0x00fd, Buffer.concat([head, u32(si(v))])));
  }));
  const bof = (kind) => rec(0x0809, Buffer.concat([u16(0x0600), u16(kind), u16(0x0dbb), u16(0x07cc), u32(0), u32(6)]));
  const eof = rec(0x000a, Buffer.alloc(0));
  const sst = rec(0x00fc, Buffer.concat([u32(strings.length), u32(strings.length), ...strings.map((t) => xlsString(t, 2))]));
  const sheetName8 = xlsString(sheetName, 1);
  const pass = password ? [rec(0x002f, Buffer.alloc(6))] : [];
  const boundLen = 4 + 6 + sheetName8.length;
  const sheetPos = bof(0x0005).length + pass.reduce((n, b) => n + b.length, 0) + boundLen + sst.length + eof.length;
  const bound = rec(0x0085, Buffer.concat([u32(sheetPos), Buffer.from([0, 0]), sheetName8]));
  let wb = Buffer.concat([bof(0x0005), ...pass, bound, sst, eof, bof(0x0010), ...cells, eof]);
  if (wb.length < 4096) wb = Buffer.concat([wb, Buffer.alloc(4096 - wb.length)]); // stay out of the mini stream
  return cfb('Workbook', wb);
}

/** A Compound File with one stream: sector 0 = FAT, 1 = directory, 2.. = the stream. */
function cfb(name, data) {
  const SS = 512, n = Math.ceil(data.length / SS);
  if (n + 2 > 128) throw new Error('test file too big for one FAT sector');
  const header = Buffer.alloc(SS, 0);
  Buffer.from('d0cf11e0a1b11ae1', 'hex').copy(header, 0);
  header.writeUInt16LE(0x3e, 24); header.writeUInt16LE(3, 26); header.writeUInt16LE(0xfffe, 28);
  header.writeUInt16LE(9, 30); header.writeUInt16LE(6, 32);
  header.writeUInt32LE(1, 44); header.writeUInt32LE(1, 48); header.writeUInt32LE(4096, 56);
  header.writeUInt32LE(0xfffffffe, 60); header.writeUInt32LE(0, 64); header.writeUInt32LE(0xfffffffe, 68); header.writeUInt32LE(0, 72);
  for (let i = 0; i < 109; i++) header.writeUInt32LE(i === 0 ? 0 : 0xffffffff, 76 + i * 4);
  const fat = Buffer.alloc(SS, 0xff);
  fat.writeUInt32LE(0xfffffffd, 0); fat.writeUInt32LE(0xfffffffe, 4);
  for (let i = 0; i < n; i++) fat.writeUInt32LE(i === n - 1 ? 0xfffffffe : 3 + i, (2 + i) * 4);
  const dir = Buffer.alloc(SS, 0);
  const entry = (o, nm, type, child, start, size) => {
    Buffer.from(nm + '\0', 'utf16le').copy(dir, o); dir.writeUInt16LE((nm.length + 1) * 2, o + 64);
    dir[o + 66] = type; dir[o + 67] = 1;
    dir.writeUInt32LE(0xffffffff, o + 68); dir.writeUInt32LE(0xffffffff, o + 72); dir.writeUInt32LE(child, o + 76);
    dir.writeUInt32LE(start, o + 116); dir.writeUInt32LE(size, o + 120);
  };
  entry(0, 'Root Entry', 5, 1, 0xfffffffe, 0);
  entry(128, name, 2, 0xffffffff, 2, data.length);
  for (const o of [256, 384]) { dir.writeUInt32LE(0xffffffff, o + 68); dir.writeUInt32LE(0xffffffff, o + 72); dir.writeUInt32LE(0xffffffff, o + 76); }
  const body = Buffer.alloc(n * SS, 0); data.copy(body);
  return Buffer.concat([header, fat, dir, body]);
}
