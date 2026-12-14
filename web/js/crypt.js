// Entschlüsselt Reise-Dateien mit Passwort – Gegenstück zu ShareCrypto.kt.
//
// Aufbau: „BCZENC01“ | Runden (4 Byte) | Salz (16) | Nonce-Anfang (8) | Stücke …
// Jedes Stück: Länge (4 Byte, oberstes Bit = letztes Stück) | Geheimtext + Tag.
// Schlüssel: PBKDF2-HMAC-SHA256, AES-256-GCM. AAD = Kopf | Zähler | letztes?

const MAGIC = 'BCZENC01';
const HEADER = 8 + 4 + 16 + 8;
const TAG = 16;
const CHUNK = 64 * 1024;
const READ_BLOCK = 4 * 1024 * 1024;

export class WrongPassword extends Error {
  constructor() { super('Falsches Passwort.'); }
}

export async function isEncrypted(blob) {
  const start = new Uint8Array(await blob.slice(0, 8).arrayBuffer());
  return String.fromCharCode(...start) === MAGIC;
}

/**
 * Entschlüsselt [blob] Stück für Stück in einen neuen Blob (den der Browser
 * bei Bedarf auf die Platte auslagert). [onProgress] bekommt 0…1.
 */
export async function decrypt(blob, password, onProgress = () => {}) {
  const header = new Uint8Array(await blob.slice(0, HEADER).arrayBuffer());
  const hv = new DataView(header.buffer);
  const iterations = hv.getUint32(8, false);
  if (iterations < 10000 || iterations > 5000000) throw new Error('Ungültige Datei.');
  const salt = header.slice(12, 28);
  const prefix = header.slice(28, 36);

  const base = await crypto.subtle.importKey(
    'raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveKey'],
  );
  const key = await crypto.subtle.deriveKey(
    { name: 'PBKDF2', hash: 'SHA-256', salt, iterations },
    base, { name: 'AES-GCM', length: 256 }, false, ['decrypt'],
  );

  // Gepufferter Leser über die Datei, damit nicht alles auf einmal im Speicher liegt.
  let pos = HEADER;
  let buf = new Uint8Array(0);
  let bufStart = pos;
  async function take(n) {
    while (bufStart + buf.length < pos + n) {
      const from = bufStart + buf.length;
      if (from >= blob.size) throw new Error('Die Datei ist unvollständig.');
      const more = new Uint8Array(await blob.slice(from, Math.min(blob.size, from + READ_BLOCK)).arrayBuffer());
      const keep = buf.subarray(pos - bufStart);
      const joined = new Uint8Array(keep.length + more.length);
      joined.set(keep); joined.set(more, keep.length);
      buf = joined; bufStart = pos;
    }
    const out = buf.subarray(pos - bufStart, pos - bufStart + n);
    pos += n;
    return out;
  }

  const parts = [];
  for (let counter = 0; ; counter++) {
    const lenBytes = await take(4);
    const raw = new DataView(lenBytes.buffer, lenBytes.byteOffset, 4).getUint32(0, false);
    const last = (raw & 0x80000000) !== 0;
    const length = raw & 0x7fffffff;
    if (length < TAG || length > CHUNK + TAG) {
      if (counter === 0) throw new WrongPassword();
      throw new Error('Ungültige Datei.');
    }
    const sealed = (await take(length)).slice();
    const iv = new Uint8Array(12);
    iv.set(prefix); new DataView(iv.buffer).setUint32(8, counter, false);
    const aad = new Uint8Array(HEADER + 5);
    aad.set(header);
    new DataView(aad.buffer).setUint32(HEADER, counter, false);
    aad[HEADER + 4] = last ? 1 : 0;
    let plain;
    try {
      plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv, additionalData: aad, tagLength: 128 }, key, sealed);
    } catch {
      if (counter === 0) throw new WrongPassword();
      throw new Error('Die Datei ist beschädigt.');
    }
    parts.push(plain);
    // Viele kleine Teile zu größeren Blobs bündeln: spart Verwaltungsaufwand.
    if (parts.length >= 64) parts.splice(0, parts.length, new Blob(parts));
    onProgress(Math.min(1, pos / blob.size));
    if (last) break;
  }
  return new Blob(parts);
}
