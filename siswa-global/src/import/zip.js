// Minimal zip reader and writer for .xlsx and .docx files (both are zip packages of XML).
// Reading uses the built-in DecompressionStream (browser, Electron and Node 18+); no library.
// Guards against hostile files: entry count, total unpacked size and per-entry size are capped.

const MAX_ENTRIES = 2000;
const MAX_TOTAL = 200 * 1024 * 1024; // 200 MB unpacked
const MAX_ENTRY = 100 * 1024 * 1024;

export class ZipError extends Error {}

const u16 = (b, o) => b[o] | (b[o + 1] << 8);
const u32 = (b, o) => (b[o] | (b[o + 1] << 8) | (b[o + 2] << 16) | (b[o + 3] << 24)) >>> 0;

/** Lists the entries of a zip: name → { method, size, packed, offset }. */
export function listZip(bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  if (b.length < 22 || u32(b, 0) !== 0x04034b50) throw new ZipError('Not a zip file');
  let eocd = -1;
  for (let i = b.length - 22; i >= Math.max(0, b.length - 22 - 65535); i--) if (u32(b, i) === 0x06054b50) { eocd = i; break; }
  if (eocd < 0) throw new ZipError('Damaged zip file (no end record)');
  const count = u16(b, eocd + 10), cdOffset = u32(b, eocd + 16);
  if (count > MAX_ENTRIES) throw new ZipError('Too many files inside the zip');
  const entries = new Map();
  let p = cdOffset, total = 0;
  const dec = new TextDecoder();
  for (let i = 0; i < count; i++) {
    if (p + 46 > b.length || u32(b, p) !== 0x02014b50) throw new ZipError('Damaged zip file (directory)');
    const method = u16(b, p + 10), packed = u32(b, p + 20), size = u32(b, p + 24);
    const nameLen = u16(b, p + 28), extraLen = u16(b, p + 30), commentLen = u16(b, p + 32), local = u32(b, p + 42);
    const name = dec.decode(b.subarray(p + 46, p + 46 + nameLen));
    if (size > MAX_ENTRY) throw new ZipError(`A part of the file is too large (${name})`);
    total += size;
    if (total > MAX_TOTAL) throw new ZipError('The file unpacks to more than 200 MB');
    if (local + 30 > b.length || u32(b, local) !== 0x04034b50) throw new ZipError('Damaged zip file (entry)');
    const offset = local + 30 + u16(b, local + 26) + u16(b, local + 28);
    if (offset + packed > b.length) throw new ZipError('Damaged zip file (truncated)');
    entries.set(name, { method, size, packed, offset });
    p += 46 + nameLen + extraLen + commentLen;
  }
  return { bytes: b, entries };
}

async function inflateRaw(data, limit) {
  const stream = new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
  const reader = stream.getReader();
  const parts = []; let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.length;
    if (size > limit) { await reader.cancel(); throw new ZipError('A part of the file unpacks larger than it says'); }
    parts.push(value);
  }
  const out = new Uint8Array(size); let o = 0;
  for (const p of parts) { out.set(p, o); o += p.length; }
  return out;
}

/** Reads one entry as bytes, or null when it is not there. */
export async function readEntry(zip, name) {
  const e = zip.entries.get(name);
  if (!e) return null;
  const data = zip.bytes.subarray(e.offset, e.offset + e.packed);
  if (e.method === 0) return data;
  if (e.method === 8) return inflateRaw(data, Math.min(MAX_ENTRY, e.size + 1024));
  throw new ZipError(`Unsupported compression in ${name}`);
}
export async function readText(zip, name) {
  const b = await readEntry(zip, name);
  return b == null ? null : new TextDecoder('utf-8').decode(b);
}

// ------------------------------------------------------------ writing (stored, no compression: small and simple)
const CRC = (() => { const t = new Uint32Array(256); for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; } return t; })();
export function crc32(b) { let c = 0xffffffff; for (let i = 0; i < b.length; i++) c = CRC[(c ^ b[i]) & 0xff] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; }

/** files: [[name, string | Uint8Array]] → zip bytes. */
export function writeZip(files) {
  const enc = new TextEncoder();
  const parts = [], central = [];
  let offset = 0;
  const w16 = (v) => [v & 0xff, (v >>> 8) & 0xff];
  const w32 = (v) => [v & 0xff, (v >>> 8) & 0xff, (v >>> 16) & 0xff, (v >>> 24) & 0xff];
  for (const [name, content] of files) {
    const data = typeof content === 'string' ? enc.encode(content) : content;
    const nm = enc.encode(name), crc = crc32(data);
    const head = new Uint8Array([...w32(0x04034b50), ...w16(20), ...w16(0x0800), ...w16(0), ...w16(0), ...w16(0x21), ...w32(crc), ...w32(data.length), ...w32(data.length), ...w16(nm.length), ...w16(0)]);
    parts.push(head, nm, data);
    central.push(new Uint8Array([...w32(0x02014b50), ...w16(20), ...w16(20), ...w16(0x0800), ...w16(0), ...w16(0), ...w16(0x21), ...w32(crc), ...w32(data.length), ...w32(data.length), ...w16(nm.length), ...w16(0), ...w16(0), ...w16(0), ...w16(0), ...w32(0), ...w32(offset)]), nm);
    offset += head.length + nm.length + data.length;
  }
  const cdSize = central.reduce((n, p) => n + p.length, 0);
  const end = new Uint8Array([...w32(0x06054b50), ...w16(0), ...w16(0), ...w16(files.length), ...w16(files.length), ...w32(cdSize), ...w32(offset), ...w16(0)]);
  const all = [...parts, ...central, end];
  const out = new Uint8Array(all.reduce((n, p) => n + p.length, 0));
  let o = 0; for (const p of all) { out.set(p, o); o += p.length; }
  return out;
}
