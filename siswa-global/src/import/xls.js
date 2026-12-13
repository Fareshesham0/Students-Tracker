// Old Excel (.xls, Excel 97-2003) reader: a Compound File ("OLE") container with a BIFF8 "Workbook" stream.
// Only cell values are read (text, numbers, true/false, cached formula results); formatting is ignored.
// Dates arrive as Excel serial numbers and are turned into dates later, like Fares's importer does.

export class XlsError extends Error {}

const ENDCHAIN = 0xfffffffe, FREE = 0xffffffff;
const MAX_SECTORS = 1 << 20;

// ------------------------------------------------------------ Compound File container
function readCfb(b) {
  const v = new DataView(b.buffer, b.byteOffset, b.byteLength);
  const u32 = (o) => v.getUint32(o, true), u16 = (o) => v.getUint16(o, true);
  const ss = 1 << u16(30), mss = 1 << u16(32);
  if (ss !== 512 && ss !== 4096) throw new XlsError('Damaged .xls file (sector size)');
  const sector = (id) => { const o = (id + 1) * ss; if (o + ss > b.length) throw new XlsError('Damaged .xls file (sector outside the file)'); return o; };
  // FAT sector list: 109 in the header, the rest in the DIFAT chain
  const fatIds = [];
  for (let i = 0; i < 109; i++) { const id = u32(76 + i * 4); if (id !== FREE && id !== ENDCHAIN) fatIds.push(id); }
  let dif = u32(68), guard = 0;
  while (dif !== ENDCHAIN && dif !== FREE && guard++ < 10000) {
    const o = sector(dif);
    for (let i = 0; i < ss / 4 - 1; i++) { const id = u32(o + i * 4); if (id !== FREE && id !== ENDCHAIN) fatIds.push(id); }
    dif = u32(o + ss - 4);
  }
  const fat = [];
  for (const id of fatIds) { const o = sector(id); for (let i = 0; i < ss / 4; i++) fat.push(u32(o + i * 4)); }
  const chain = (start, table = fat) => {
    const ids = []; let id = start;
    while (id !== ENDCHAIN && id !== FREE) {
      if (id >= table.length || ids.length > MAX_SECTORS) throw new XlsError('Damaged .xls file (broken chain)');
      ids.push(id); id = table[id];
      if (ids.length > table.length) throw new XlsError('Damaged .xls file (looping chain)');
    }
    return ids;
  };
  const readChain = (start, size) => {
    const ids = chain(start), out = new Uint8Array(ids.length * ss);
    ids.forEach((id, i) => out.set(b.subarray(sector(id), sector(id) + ss), i * ss));
    return size == null ? out : out.subarray(0, Math.min(size, out.length));
  };
  // directory
  const dir = readChain(u32(48));
  const dv = new DataView(dir.buffer, dir.byteOffset, dir.byteLength);
  const entries = [];
  for (let o = 0; o + 128 <= dir.length; o += 128) {
    const nameLen = dv.getUint16(o + 64, true);
    let name = '';
    for (let i = 0; i < Math.max(0, nameLen / 2 - 1) && i < 32; i++) name += String.fromCharCode(dv.getUint16(o + i * 2, true));
    entries.push({ name, type: dir[o + 66], start: dv.getUint32(o + 116, true), size: dv.getUint32(o + 120, true) });
  }
  const root = entries.find((e) => e.type === 5);
  const cutoff = u32(56);
  const stream = (name) => {
    const e = entries.find((x) => x.type === 2 && x.name === name);
    if (!e) return null;
    if (e.size >= cutoff) return readChain(e.start, e.size);
    // small streams live in the mini stream
    const mini = readChain(root.start);
    const miniFat = [];
    if (u32(60) !== ENDCHAIN) { const mf = readChain(u32(60)); const mv = new DataView(mf.buffer, mf.byteOffset, mf.byteLength); for (let i = 0; i + 4 <= mf.length; i += 4) miniFat.push(mv.getUint32(i, true)); }
    const ids = chain(e.start, miniFat), out = new Uint8Array(ids.length * mss);
    ids.forEach((id, i) => { if ((id + 1) * mss > mini.length) throw new XlsError('Damaged .xls file (mini stream)'); out.set(mini.subarray(id * mss, (id + 1) * mss), i * mss); });
    return out.subarray(0, e.size);
  };
  return { stream };
}

// ------------------------------------------------------------ BIFF records
const cp1252 = new TextDecoder('windows-1252');
function rkValue(rk) {
  let n;
  if (rk & 2) n = rk >> 2; // 30-bit signed integer
  else { const dv = new DataView(new ArrayBuffer(8)); dv.setUint32(0, rk & 0xfffffffc); dv.setUint32(4, 0); n = dv.getFloat64(0); }
  return rk & 1 ? n / 100 : n;
}
const num = (n) => (Number.isInteger(n) ? String(n) : String(Math.round(n * 1e10) / 1e10));

function records(wb) {
  const out = [];
  const v = new DataView(wb.buffer, wb.byteOffset, wb.byteLength);
  for (let p = 0; p + 4 <= wb.length;) {
    const type = v.getUint16(p, true), len = v.getUint16(p + 2, true);
    if (p + 4 + len > wb.length) break;
    out.push({ type, pos: p, data: wb.subarray(p + 4, p + 4 + len) });
    p += 4 + len;
  }
  return out;
}

/** Reads the shared string table, which may continue over CONTINUE records (each restarts the 8/16-bit flag). */
function readSst(recs, i) {
  const parts = [recs[i].data]; const starts = [0]; let total = recs[i].data.length;
  for (let j = i + 1; j < recs.length && recs[j].type === 0x003c; j++) { starts.push(total); parts.push(recs[j].data); total += recs[j].data.length; }
  const buf = new Uint8Array(total); parts.forEach((p, k) => buf.set(p, starts[k]));
  const bounds = new Set(starts.slice(1));
  const v = new DataView(buf.buffer);
  const count = v.getUint32(4, true);
  const out = []; let p = 8;
  for (let n = 0; n < count && p + 3 <= total; n++) {
    const cch = v.getUint16(p, true); let flags = buf[p + 2]; p += 3;
    let runs = 0, ext = 0;
    if (flags & 8) { runs = v.getUint16(p, true); p += 2; }
    if (flags & 4) { ext = v.getUint32(p, true); p += 4; }
    let s = '';
    for (let c = 0; c < cch && p < total; c++) {
      if (bounds.has(p) && c > 0) { flags = buf[p]; p++; }
      if (flags & 1) { s += String.fromCharCode(v.getUint16(p, true)); p += 2; }
      else { s += cp1252.decode(buf.subarray(p, p + 1)); p += 1; }
    }
    p += runs * 4 + ext;
    out.push(s);
  }
  return out;
}

function unicodeString(d, o, lenBytes = 2) {
  const cch = lenBytes === 2 ? d[o] | (d[o + 1] << 8) : d[o];
  const flags = d[o + lenBytes];
  const start = o + lenBytes + 1;
  if (flags & 1) { let s = ''; for (let i = 0; i < cch; i++) s += String.fromCharCode(d[start + i * 2] | (d[start + i * 2 + 1] << 8)); return s; }
  return cp1252.decode(d.subarray(start, start + cch));
}

export function readXls(bytes) {
  const cfb = readCfb(bytes);
  const wb = cfb.stream('Workbook') || cfb.stream('Book');
  if (!wb) throw new XlsError('This .xls file has no workbook inside (is it really an Excel file?)');
  const recs = records(wb);
  if (!recs.length || recs[0].type !== 0x0809) throw new XlsError('Unsupported .xls file');
  const biff8 = (recs[0].data[0] | (recs[0].data[1] << 8)) === 0x0600;
  if (recs.some((r) => r.type === 0x002f)) throw new XlsError('This .xls file is password-protected. Open it in Excel, remove the password, and try again.');
  let sst = [];
  const sheets = [];
  const posIndex = new Map(recs.map((r, i) => [r.pos, i]));
  for (let i = 0; i < recs.length; i++) {
    const r = recs[i];
    if (r.type === 0x00fc) sst = readSst(recs, i);
    if (r.type === 0x0085) {
      const d = r.data;
      const pos = d[0] | (d[1] << 8) | (d[2] << 16) | (d[3] << 24);
      if (d[5] !== 0) continue; // charts, macros
      const name = biff8 ? unicodeString(d, 6, 1) : cp1252.decode(d.subarray(7, 7 + d[6]));
      sheets.push({ name, pos });
    }
    if (r.type === 0x000a) break; // end of the workbook globals
  }
  const out = [];
  for (const sh of sheets.slice(0, 30)) {
    let i = posIndex.get(sh.pos);
    if (i == null) continue;
    const rows = [];
    const put = (row, col, val) => {
      if (row > 100000 || col > 1000) return;
      while (rows.length <= row) rows.push([]);
      const rr = rows[row]; while (rr.length < col) rr.push('');
      rr[col] = val;
    };
    let pending = null; // FORMULA whose text result follows in a STRING record
    for (i = i + 1; i < recs.length; i++) {
      const { type, data: d } = recs[i];
      const dv = new DataView(d.buffer, d.byteOffset, d.byteLength);
      if (type === 0x000a) break;
      const row = d.length >= 4 ? dv.getUint16(0, true) : 0, col = d.length >= 4 ? dv.getUint16(2, true) : 0;
      if (type === 0x00fd) put(row, col, sst[dv.getUint32(6, true)] ?? '');
      else if (type === 0x0203) put(row, col, num(dv.getFloat64(6, true)));
      else if (type === 0x027e) put(row, col, num(rkValue(dv.getUint32(6, true))));
      else if (type === 0x00bd) { const last = dv.getUint16(d.length - 2, true); for (let c = col, o = 4; c <= last && o + 6 <= d.length - 2; c++, o += 6) put(row, c, num(rkValue(dv.getUint32(o + 2, true)))); }
      else if (type === 0x0204) put(row, col, biff8 ? unicodeString(d, 6) : cp1252.decode(d.subarray(8, 8 + dv.getUint16(6, true))));
      else if (type === 0x0205) put(row, col, d[7] ? '' : d[6] ? 'TRUE' : 'FALSE');
      else if (type === 0x0006) {
        if (dv.getUint16(12, true) === 0xffff) {
          const kind = d[6];
          if (kind === 0) pending = { row, col };
          else if (kind === 1) put(row, col, d[8] ? 'TRUE' : 'FALSE');
          else put(row, col, '');
        } else put(row, col, num(dv.getFloat64(6, true)));
      } else if (type === 0x0207 && pending) { put(pending.row, pending.col, biff8 ? unicodeString(d, 0) : cp1252.decode(d.subarray(2))); pending = null; }
    }
    out.push({ name: sh.name, rows });
  }
  if (!out.length) throw new XlsError('The .xls file has no readable sheets.');
  return out;
}
