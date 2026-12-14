// Fotos erst bei Bedarf entpacken und verkleinern.
//
// - Vorschauen: höchstens THUMB Pixel, als kleines JPEG. Es liegen nie mehr als
//   MAX_THUMBS gleichzeitig im Speicher; ältere werden freigegeben und bei
//   Bedarf neu erzeugt.
// - Höchstens zwei Fotos werden gleichzeitig entpackt.
// - Das große Bild entsteht nur für die Vollbild-Ansicht und wird beim
//   Schließen wieder verworfen.

import { readEntry } from './zip.js';

const THUMB = 480;
const MAX_THUMBS = 90;
const PARALLEL = 2;

export class PhotoStore {
  constructor(zip, { maxFull = 0 } = {}) {
    this.zip = zip;
    /** 0 = Original zeigen; sonst Vollbild auf diese Kantenlänge begrenzen. */
    this.maxFull = maxFull;
    this.thumbs = new Map(); // id → Promise<string|null>, in Nutzungsreihenfolge
    this.queue = [];
    this.running = 0;
  }

  entryFor(photo) {
    return this.zip.entries.get('bilder/' + photo.file) || null;
  }

  has(photo) { return !!this.entryFor(photo); }

  /** Vorschau-URL (blob:) oder null, wenn das Foto fehlt / nicht lesbar ist. */
  thumb(photo) {
    const hit = this.thumbs.get(photo.id);
    if (hit) {
      this.thumbs.delete(photo.id);
      this.thumbs.set(photo.id, hit);
      return hit;
    }
    const job = this.schedule(() => this.render(photo, THUMB, 0.78));
    this.thumbs.set(photo.id, job);
    this.trim();
    return job;
  }

  /** Großes Bild. Gibt { url, release } zurück. */
  async full(photo) {
    const entry = this.entryFor(photo);
    if (!entry) return null;
    const blob = await readEntry(this.zip, entry, mimeOf(photo));
    if (!this.maxFull) {
      const url = URL.createObjectURL(blob);
      return { url, release: () => URL.revokeObjectURL(url) };
    }
    const url = await shrink(blob, this.maxFull, 0.85);
    return url ? { url, release: () => URL.revokeObjectURL(url) } : null;
  }

  trim() {
    while (this.thumbs.size > MAX_THUMBS) {
      const [id, job] = this.thumbs.entries().next().value;
      this.thumbs.delete(id);
      job.then((url) => {
        if (!url) return;
        URL.revokeObjectURL(url);
        // Bilder, die noch auf die alte Vorschau zeigen, holen sie sich neu.
        document.querySelectorAll(`img[data-thumb="${CSS.escape(id)}"]`).forEach((img) => {
          img.removeAttribute('src');
          img.dispatchEvent(new CustomEvent('thumb-evicted'));
        });
      });
    }
  }

  schedule(task) {
    return new Promise((resolve) => {
      this.queue.push({ task, resolve });
      this.pump();
    });
  }

  pump() {
    while (this.running < PARALLEL && this.queue.length) {
      // Neueste Anfrage zuerst: das ist, was gerade auf dem Bildschirm ist.
      const { task, resolve } = this.queue.pop();
      this.running++;
      task().catch(() => null).then((r) => {
        this.running--;
        resolve(r);
        this.pump();
      });
    }
  }

  async render(photo, max, quality) {
    const entry = this.entryFor(photo);
    if (!entry) return null;
    const blob = await readEntry(this.zip, entry, mimeOf(photo));
    return shrink(blob, max, quality);
  }
}

function mimeOf(photo) {
  if (photo.mime && photo.mime.startsWith('image/')) return photo.mime;
  const ext = photo.file.split('.').pop().toLowerCase();
  return { png: 'image/png', webp: 'image/webp', heic: 'image/heic', heif: 'image/heif', gif: 'image/gif' }[ext] || 'image/jpeg';
}

async function decode(blob) {
  if ('createImageBitmap' in window) {
    try {
      return await createImageBitmap(blob, { imageOrientation: 'from-image' });
    } catch { /* weiter mit <img> */ }
  }
  const url = URL.createObjectURL(blob);
  try {
    const img = new Image();
    img.decoding = 'async';
    img.src = url;
    await img.decode();
    return img;
  } finally {
    URL.revokeObjectURL(url);
  }
}

/** Verkleinert auf höchstens [max] Pixel und gibt eine blob:-URL zurück. */
async function shrink(blob, max, quality) {
  const bmp = await decode(blob);
  const w = bmp.width || bmp.naturalWidth;
  const h = bmp.height || bmp.naturalHeight;
  const f = Math.min(1, max / Math.max(w, h));
  const cw = Math.max(1, Math.round(w * f));
  const ch = Math.max(1, Math.round(h * f));
  const canvas = document.createElement('canvas');
  canvas.width = cw; canvas.height = ch;
  const ctx = canvas.getContext('2d');
  ctx.imageSmoothingQuality = 'high';
  ctx.drawImage(bmp, 0, 0, cw, ch);
  if (bmp.close) bmp.close();
  const out = await new Promise((r) => canvas.toBlob(r, 'image/jpeg', quality));
  canvas.width = canvas.height = 0;
  return out ? URL.createObjectURL(out) : null;
}
