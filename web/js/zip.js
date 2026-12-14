// Liest ZIP-Dateien direkt aus einer Datei im Browser, ohne sie ganz zu laden.
//
// Eine ZIP hat am Ende ein Inhaltsverzeichnis („Central Directory“). Daraus
// steht fest, wo jede Datei liegt. Mit Blob.slice() liest der Browser dann
// nur genau diese Stücke. Entpackt wird mit DecompressionStream, das jeder
// aktuelle Browser mitbringt – keine Zusatzbibliothek.
//
// Die App schreibt mit java.util.zip: Methode 0 (gespeichert) oder 8 (Deflate),
// mit Datenbeschreibung hinter den Daten; ab 4 GB oder 65 535 Einträgen ZIP64.

const SIG_EOCD = 0x06054b50;
const SIG_EOCD64 = 0x06064b50;
const SIG_EOCD64_LOC = 0x07064b50;
const SIG_CEN = 0x02014b50;
const SIG_LOC = 0x04034b50;

async function bytes(blob, start, end) {
  return new Uint8Array(await blob.slice(start, end).arrayBuffer());
}

function u64(view, at) {
  const lo = view.getUint32(at, true);
  const hi = view.getUint32(at + 4, true);
  return hi * 0x100000000 + lo;
}

/** Öffnet die ZIP und gibt das Inhaltsverzeichnis als Map name → Eintrag zurück. */
export async function openZip(blob) {
  const size = blob.size;
  if (size < 22) throw new Error('Die Datei ist zu klein für eine ZIP.');
  // Der Abschluss-Datensatz steht in den letzten 22 Byte + höchstens 64 KB Kommentar.
  const tailStart = Math.max(0, size - 22 - 0xffff - 20);
  const tail = await bytes(blob, tailStart, size);
  const tv = new DataView(tail.buffer);
  let eocd = -1;
  for (let i = tail.length - 22; i >= 0; i--) {
    if (tv.getUint32(i, true) === SIG_EOCD) { eocd = i; break; }
  }
  if (eocd < 0) throw new Error('Kein ZIP-Inhaltsverzeichnis gefunden.');
  let count = tv.getUint16(eocd + 10, true);
  let cdSize = tv.getUint32(eocd + 12, true);
  let cdOffset = tv.getUint32(eocd + 16, true);

  // ZIP64: Werte stehen dann in einem eigenen Datensatz davor.
  const loc = eocd - 20;
  if (loc >= 0 && tv.getUint32(loc, true) === SIG_EOCD64_LOC) {
    const at = u64(tv, loc + 8);
    const rec = await bytes(blob, at, at + 56);
    const rv = new DataView(rec.buffer);
    if (rv.getUint32(0, true) === SIG_EOCD64) {
      count = u64(rv, 32);
      cdSize = u64(rv, 40);
      cdOffset = u64(rv, 48);
    }
  }

  const cd = await bytes(blob, cdOffset, cdOffset + cdSize);
  const v = new DataView(cd.buffer);
  const utf8 = new TextDecoder('utf-8');
  const entries = new Map();
  let p = 0;
  for (let n = 0; n < count && p + 46 <= cd.length; n++) {
    if (v.getUint32(p, true) !== SIG_CEN) throw new Error('ZIP-Inhaltsverzeichnis ist beschädigt.');
    const method = v.getUint16(p + 10, true);
    let compressed = v.getUint32(p + 20, true);
    let uncompressed = v.getUint32(p + 24, true);
    const nameLen = v.getUint16(p + 28, true);
    const extraLen = v.getUint16(p + 30, true);
    const commentLen = v.getUint16(p + 32, true);
    let offset = v.getUint32(p + 42, true);
    const name = utf8.decode(cd.subarray(p + 46, p + 46 + nameLen));
    // ZIP64-Zusatzfeld: nur die Werte, die im Kopf auf 0xFFFFFFFF stehen.
    let e = p + 46 + nameLen;
    const extraEnd = e + extraLen;
    while (e + 4 <= extraEnd) {
      const id = v.getUint16(e, true);
      const len = v.getUint16(e + 2, true);
      if (id === 0x0001) {
        let q = e + 4;
        if (uncompressed === 0xffffffff) { uncompressed = u64(v, q); q += 8; }
        if (compressed === 0xffffffff) { compressed = u64(v, q); q += 8; }
        if (offset === 0xffffffff) { offset = u64(v, q); q += 8; }
      }
      e += 4 + len;
    }
    entries.set(name, { name, method, compressed, uncompressed, offset });
    p = extraEnd + commentLen;
  }
  return { blob, entries };
}

/** Gibt die Datei als Blob zurück (entpackt). */
export async function readEntry(zip, entry, type = '') {
  const head = await bytes(zip.blob, entry.offset, entry.offset + 30);
  const hv = new DataView(head.buffer);
  if (hv.getUint32(0, true) !== SIG_LOC) throw new Error('ZIP-Eintrag ist beschädigt.');
  const start = entry.offset + 30 + hv.getUint16(26, true) + hv.getUint16(28, true);
  const raw = zip.blob.slice(start, start + entry.compressed);
  if (entry.method === 0) return type ? new Blob([raw], { type }) : raw;
  if (entry.method !== 8) throw new Error('Unbekannte ZIP-Packart ' + entry.method);
  const stream = raw.stream().pipeThrough(new DecompressionStream('deflate-raw'));
  return new Response(stream, type ? { headers: { 'Content-Type': type } } : undefined).blob()
    .then((b) => (type && b.type !== type ? new Blob([b], { type }) : b));
}

export async function readText(zip, name) {
  const entry = zip.entries.get(name);
  if (!entry) return null;
  return (await readEntry(zip, entry)).text();
}
