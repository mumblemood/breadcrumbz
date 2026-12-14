// Breadcrumbz Web-Ansicht: Reise-Dateien im Browser ansehen.
// Ablauf: Datei wählen → (ggf. entschlüsseln) → ZIP-Inhaltsverzeichnis lesen →
// nur die JSON entpacken → Liste/Karte/Zeitleiste → Fotos erst bei Bedarf.

import { openZip, readText } from './zip.js';
import { isEncrypted, decrypt, WrongPassword } from './crypt.js';
import { parseRoot, routeLines, segmentInfo, MODES, fmtDay, fmtDate, fmtTime, fmtRange, dayCount } from './trip.js';
import { PhotoStore } from './photos.js';

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

const state = { file: null, data: null, store: null, locked: false, trip: null, map: null };

/* ---------- Navigation (mit Zurück-Taste des Browsers) ---------- */

const screens = ['start', 'list', 'trip'];
const stack = []; // offene Ebenen: 'list' | 'trip' | 'viewer' | 'diary'

function show(id) {
  for (const s of screens) $(s).hidden = s !== id;
  if (id === 'trip' && state.map) setTimeout(() => state.map.invalidateSize(), 0);
}
function push(layer) {
  stack.push(layer);
  history.pushState({ depth: stack.length }, '');
}
function back() { history.back(); }
window.addEventListener('popstate', () => {
  const layer = stack.pop();
  if (!layer) return;
  if (layer === 'viewer') return closeViewer();
  if (layer === 'diary') { $('diary').hidden = true; return; }
  if (layer === 'trip') {
    destroyMap();
    state.trip = null;
    if (state.data && state.data.trips.length > 1) { photoIndex = photoById(); show('list'); } else { reset(); show('start'); }
    return;
  }
  if (layer === 'list') { reset(); show('start'); }
});
document.querySelectorAll('[data-back]').forEach((b) => b.addEventListener('click', back));
document.querySelectorAll('[data-close]').forEach((b) => b.addEventListener('click', back));

function reset() {
  state.data = null; state.store = null; state.file = null; state.trip = null;
  $('file').value = '';
}

/* ---------- Datei öffnen ---------- */

const drop = $('drop');
$('file').addEventListener('change', (e) => { if (e.target.files[0]) open(e.target.files[0]); });
['dragenter', 'dragover'].forEach((t) => drop.addEventListener(t, (e) => { e.preventDefault(); drop.classList.add('over'); }));
['dragleave', 'drop'].forEach((t) => drop.addEventListener(t, (e) => { e.preventDefault(); drop.classList.remove('over'); }));
drop.addEventListener('drop', (e) => { const f = e.dataTransfer.files[0]; if (f) open(f); });

function progress(text, frac) {
  $('progress').hidden = text == null;
  if (text == null) return;
  $('progress-text').textContent = text;
  $('progress-fill').style.width = `${Math.round((frac ?? 0) * 100)}%`;
}
function fail(msg) {
  progress(null);
  $('error').hidden = !msg;
  $('error').textContent = msg || '';
}

async function open(file) {
  fail(null);
  state.file = file;
  try {
    if (!window.DecompressionStream) throw new Error('Dieser Browser ist zu alt. Bitte einen aktuellen Chrome, Firefox, Safari oder Edge benutzen.');
    let blob = file;
    if (await isEncrypted(file)) {
      const password = await askPassword();
      if (password == null) { fail(null); return; }
      blob = await decryptWithRetry(file, password);
      if (!blob) { fail(null); return; }
    }
    progress('Lese Inhaltsverzeichnis …', 0.2);
    const zip = await openZip(blob);
    if (!zip.entries.has('reise_daten.json') && !zip.entries.has('reise.json')) {
      throw new Error('In dieser Datei steckt keine Breadcrumbz-Reise.');
    }
    progress('Lese Reisedaten …', 0.6);
    const text = await readText(zip, zip.entries.has('reise.json') ? 'reise.json' : 'reise_daten.json');
    let root;
    try { root = JSON.parse(text); } catch { throw new Error('Die Reisedaten sind beschädigt.'); }
    const data = parseRoot(root);
    if (!data.trips.length) throw new Error('In dieser Datei steckt keine Reise.');
    progress(null);
    state.data = data;
    // Verschickte Reisen: Fotos beim Empfänger nur ansehen, nicht speichern.
    state.locked = data.kind === 'reise';
    state.store = new PhotoStore(zip, { maxFull: state.locked ? 1200 : 0 });
    if (data.trips.length === 1) openTrip(data.trips[0]);
    else openList();
  } catch (err) {
    console.error(err);
    fail(err.message || 'Die Datei konnte nicht geöffnet werden.');
  }
}

function askPassword(error) {
  return new Promise((resolve) => {
    const dlg = $('pw');
    const input = $('pw-input');
    $('pw-error').hidden = !error;
    $('pw-error').textContent = error || '';
    dlg.hidden = false;
    input.value = '';
    setTimeout(() => input.focus(), 30);
    const done = (value) => {
      dlg.hidden = true;
      $('pw-form').onsubmit = null;
      $('pw-cancel').onclick = null;
      resolve(value);
    };
    $('pw-form').onsubmit = (e) => { e.preventDefault(); if (input.value) done(input.value); };
    $('pw-cancel').onclick = () => done(null);
  });
}

async function decryptWithRetry(file, password) {
  for (;;) {
    try {
      progress('Entschlüssele …', 0);
      return await decrypt(file, password, (f) => progress(`Entschlüssele … ${Math.round(f * 100)} %`, f));
    } catch (err) {
      if (!(err instanceof WrongPassword)) throw err;
      progress(null);
      password = await askPassword('Das Passwort stimmt nicht. Bitte noch einmal.');
      if (password == null) return null;
    }
  }
}

/* ---------- Bilder erst laden, wenn sie sichtbar werden ---------- */

const photoById = () => new Map((state.trip?.photos || []).concat(...(state.data?.trips || []).map((t) => t.photos)).map((p) => [p.id, p]));
let photoIndex = new Map();

const lazy = new IntersectionObserver((items) => {
  for (const it of items) {
    if (!it.isIntersecting) continue;
    const img = it.target;
    lazy.unobserve(img);
    loadThumb(img);
  }
}, { rootMargin: '200px' });

function loadThumb(img) {
  const photo = photoIndex.get(img.dataset.thumb);
  if (!photo || !state.store) return;
  state.store.thumb(photo).then((url) => {
    if (url) img.src = url;
    else img.closest('.ph')?.classList.add('missing');
  });
}
function watchThumbs(root) {
  if (!root) return;
  root.querySelectorAll('img[data-thumb]').forEach((img) => {
    if (img.dataset.watched) return;
    img.dataset.watched = '1';
    img.draggable = false;
    img.addEventListener('thumb-evicted', () => lazy.observe(img));
    lazy.observe(img);
  });
}
// Foto-Sperre (verschickte Reisen): kein Kontextmenü „Bild speichern“ auf Fotos.
document.addEventListener('contextmenu', (e) => {
  if (state.locked && e.target.closest('img, .ph')) e.preventDefault();
});
document.addEventListener('dragstart', (e) => { if (e.target.tagName === 'IMG') e.preventDefault(); });

const thumbHtml = (p, extra = '') => `<span class="ph${extra}"><img data-thumb="${esc(p.id)}" alt=""></span>`;

/* ---------- Reiseliste ---------- */

function openList() {
  photoIndex = photoById();
  const d = state.data;
  $('list-sub').textContent = `${d.trips.length} Reisen · ${state.file.name}`;
  $('trips').innerHTML = d.trips.map((t, i) => {
    const cover = t.photos.find((p) => p.id === t.coverPhotoId && state.store.has(p)) || t.photos.find((p) => state.store.has(p));
    const days = dayCount(t.start, t.end);
    const pins = t.stops.filter((s) => !s.outer).length;
    return `<button class="trip-card" data-i="${i}">
      <span class="cover">${cover ? `<img data-thumb="${esc(cover.id)}" alt="">` : ''}</span>
      <span class="label"><h3>${esc(t.title)}</h3>
      <span class="meta">${esc(fmtRange(t.start, t.end))}${days ? ` · ${days} ${days === 1 ? 'Tag' : 'Tage'}` : ''}<br>${pins} Pins · ${t.photos.length} Fotos · ${t.entries.length} Einträge</span></span>
    </button>`;
  }).join('');
  $('trips').querySelectorAll('.trip-card').forEach((b) => b.addEventListener('click', () => openTrip(d.trips[+b.dataset.i])));
  watchThumbs($('trips'));
  show('list');
  push('list');
}

/* ---------- Eine Reise ---------- */

function openTrip(trip) {
  state.trip = trip;
  photoIndex = photoById();
  const days = dayCount(trip.start, trip.end);
  $('trip-title').textContent = trip.title;
  $('trip-sub').textContent = [fmtRange(trip.start, trip.end), days ? `${days} ${days === 1 ? 'Tag' : 'Tage'}` : ''].filter(Boolean).join(' · ');
  show('trip');
  push('trip');
  renderPanel(trip);
  buildMap(trip);
}

function photosOfStop(trip, stop) { return trip.photos.filter((p) => p.stopId === stop.id && state.store.has(p)); }
function entriesOfStop(trip, stop) { return trip.entries.filter((e) => e.stopId === stop.id); }

function strip(photos, group) {
  if (!photos.length) return '';
  const max = 8;
  const shown = photos.slice(0, photos.length > max ? max - 1 : max);
  return `<div class="strip">${shown.map((p, i) => `<button class="thumb" data-group="${esc(group)}" data-i="${i}" aria-label="Foto ansehen">${thumbHtml(p)}</button>`).join('')}${
    photos.length > shown.length ? `<button class="thumb more" data-group="${esc(group)}" data-i="${shown.length}">+${photos.length - shown.length}</button>` : ''}</div>`;
}

const groups = new Map(); // Fotogruppen für die Vollbild-Ansicht

function renderPanel(trip) {
  groups.clear();
  const d = state.data;
  const pins = trip.stops.filter((s) => !s.outer).length;
  let html = `<div class="p-head"><h2>${esc(trip.title)}</h2>
    <div class="meta">${pins} Pins · ${trip.photos.length} Fotos · ${trip.entries.length} Einträge</div>
    ${trip.description ? `<p class="desc">${esc(trip.description)}</p>` : ''}
    ${d.kind === 'reise' ? `<div class="received">Empfangen${d.sender ? ` von <b>${esc(d.sender)}</b>` : ''}. Fotos lassen sich hier nur ansehen, nicht speichern.</div>` : ''}
  </div>`;

  const visible = trip.stops.filter((s) => s.inTimeline);
  if (!visible.length && !trip.entries.length && !trip.photos.length) html += '<p class="empty">Diese Reise ist noch leer.</p>';
  html += '<ol class="tl">';
  let firstReal = true;
  visible.forEach((s, i) => {
    if (i > 0) {
      const prev = visible[i - 1];
      const { mode } = segmentInfo(trip, prev, s);
      const m = MODES[mode];
      html += `<li class="mode" aria-label="${esc(m.label)}"><svg viewBox="0 0 26 26">${m.icon}</svg>${esc(m.label)}</li>`;
    }
    const ph = photosOfStop(trip, s);
    const en = entriesOfStop(trip, s);
    groups.set('s:' + s.id, ph);
    const label = s.outer ? (i === 0 ? 'Anreise' : 'Abreise') : '';
    html += `<li class="${s.outer ? 'outer' : ''}${!s.outer && firstReal ? ' first' : ''}" data-stop="${esc(s.id)}"><span class="bm"></span>
      <button class="stop-row" data-fly="${esc(s.id)}"><b>${esc(label ? `${label}: ${s.title}` : s.title)}</b><small>${esc(fmtDay(s.time))}${s.visitedAt ? `, ${esc(fmtTime(s.visitedAt))}` : ''}</small></button>
      ${en.map((e) => `<button class="entry" data-entry="${esc(e.id)}"><b>${esc(e.title || 'Tagebuch')}</b><span>${esc(e.body.slice(0, 220))}</span></button>`).join('')}
      ${strip(ph, 's:' + s.id)}
    </li>`;
    if (!s.outer) firstReal = false;
  });
  html += '</ol>';

  // Was keinem Pin gehört
  const loose = trip.entries.filter((e) => !e.stopId || !visible.some((s) => s.id === e.stopId));
  const hiddenStops = new Set(trip.stops.filter((s) => !s.inTimeline).map((s) => s.id));
  const loosePhotos = trip.photos.filter((p) => (!p.stopId || hiddenStops.has(p.stopId)) && state.store.has(p));
  if (loose.length || loosePhotos.length) {
    html += '<h3 class="sec">Ohne Pin</h3>';
    html += loose.map((e) => `<button class="entry" data-entry="${esc(e.id)}"><b>${esc(e.title || 'Tagebuch')}</b><span>${esc(fmtDay(e.time))} · ${esc(e.body.slice(0, 200))}</span></button>`).join('');
    groups.set('loose', loosePhotos);
    html += strip(loosePhotos, 'loose');
  }

  const panel = $('panel');
  panel.innerHTML = html;
  panel.scrollTop = 0;
  panel.querySelectorAll('[data-fly]').forEach((b) => b.addEventListener('click', () => focusStop(b.dataset.fly, true)));
  panel.querySelectorAll('[data-entry]').forEach((b) => b.addEventListener('click', () => openDiary(b.dataset.entry)));
  panel.querySelectorAll('[data-group]').forEach((b) => b.addEventListener('click', () => openViewer(groups.get(b.dataset.group), +b.dataset.i)));
  watchThumbs(panel);
}

/* ---------- Karte ---------- */

const pinSvg = (outer) => {
  const s = outer ? 0.7 : 1;
  return `<svg width="${26 * s}" height="${40 * s}" viewBox="0 0 26 40"><ellipse cx="13" cy="38" rx="5" ry="1.6" fill="rgba(59,43,32,.35)"/><path d="M13 14 L13 38" stroke="#3B2B20" stroke-width="2.4" stroke-linecap="round"/><circle cx="13" cy="11" r="9" fill="#9E3B2E" stroke="#3B2B20" stroke-width="1.8"/><circle cx="10" cy="8" r="2.6" fill="rgba(255,255,255,.55)"/></svg>`;
};

function destroyMap() {
  if (state.map) { state.map.remove(); state.map = null; }
}

function buildMap(trip) {
  destroyMap();
  const L = window.L;
  const map = L.map('map', { zoomControl: true, attributionControl: true, preferCanvas: false, zoomSnap: 0.5 });
  state.map = map;
  state.trip = trip;
  fitAll();
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19, className: 'sepia', crossOrigin: false,
    attribution: '© <a href="https://www.openstreetmap.org/copyright" rel="noopener">OpenStreetMap</a>-Mitwirkende',
  }).addTo(map);

  // Linie: weißer Unterzug, schwarze gestrichelte Linie darüber (wie in der App).
  for (const line of routeLines(trip)) {
    const pts = line.points;
    L.polyline(pts, { color: '#fff', weight: line.subtle ? 5 : 8, opacity: line.subtle ? 0.6 : 1, interactive: false, lineCap: 'round' }).addTo(map);
    L.polyline(pts, { color: '#3B2B20', weight: line.subtle ? 2.2 : 3.6, opacity: line.subtle ? 0.5 : 1, dashArray: line.subtle ? '6 6' : '11 7', interactive: false, lineCap: 'round' }).addTo(map);
  }

  state.markers = new Map();
  for (const s of trip.stops) {
    const outer = s.outer;
    const icon = L.divIcon({ className: `pin${outer ? ' outer' : ''}`, html: pinSvg(outer), iconSize: outer ? [18, 28] : [26, 40], iconAnchor: outer ? [9, 27] : [13, 38] });
    const m = L.marker([s.lat, s.lon], { icon, title: s.title, riseOnHover: true, keyboard: true }).addTo(map);
    m.on('click', () => focusStop(s.id, false));
    state.markers.set(s.id, m);
  }

  // Polaroid-Stapel: pro Pin bzw. pro Aufnahmeort.
  const stacks = new Map();
  for (const p of trip.photos) {
    if (!state.store.has(p)) continue;
    let key, at;
    const stop = p.stopId && trip.stops.find((s) => s.id === p.stopId);
    if (stop) { key = 's:' + stop.id; at = [stop.lat, stop.lon]; } else if (p.lat != null && p.lon != null) {
      key = `g:${p.lat.toFixed(3)},${p.lon.toFixed(3)}`; at = [p.lat, p.lon];
    } else continue;
    if (!stacks.has(key)) stacks.set(key, { at, photos: [] });
    stacks.get(key).photos.push(p);
  }
  let n = 0;
  for (const [key, st] of stacks) {
    const first = st.photos[0];
    const r = ((n++ * 37) % 13) - 6;
    const html = `<div class="pol${st.photos.length > 1 ? ' stack' : ''}" style="--r:${r}deg">${thumbHtml(first)}${st.photos.length > 1 ? `<span class="n">${st.photos.length}</span>` : ''}</div>`;
    const icon = L.divIcon({ className: 'pol-icon', html, iconSize: [64, 72], iconAnchor: [-6, 86] });
    groups.set(key, st.photos);
    const m = L.marker(st.at, { icon, keyboard: true, title: `${st.photos.length} Foto(s)`, zIndexOffset: -100 }).addTo(map);
    m.on('click', () => openViewer(st.photos, 0));
    m.on('add', () => watchThumbs(m.getElement()));
    watchThumbs(m.getElement());
  }

  $('fit').onclick = fitAll;
}

function fitAll() {
  const trip = state.trip;
  const map = state.map;
  if (!map) return;
  const inner = trip.stops.filter((s) => !s.outer);
  const use = inner.length ? inner : trip.stops;
  const pts = use.map((s) => [s.lat, s.lon]);
  for (const p of trip.photos) if (!p.stopId && p.lat != null) pts.push([p.lat, p.lon]);
  if (!pts.length) { map.setView([47.5, 10.5], 5); return; }
  if (pts.length === 1) { map.setView(pts[0], 13); return; }
  map.fitBounds(window.L.latLngBounds(pts), { padding: [40, 40], maxZoom: 15 });
}

function focusStop(id, fromPanel) {
  const s = state.trip.stops.find((x) => x.id === id);
  if (!s) return;
  document.querySelectorAll('.tl > li.on').forEach((li) => li.classList.remove('on'));
  const li = document.querySelector(`.tl > li[data-stop="${CSS.escape(id)}"]`);
  if (li) {
    li.classList.add('on');
    if (!fromPanel) li.scrollIntoView({ block: 'start', behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' });
  }
  state.markers.forEach((m, k) => m.getElement()?.classList.toggle('on', k === id));
  if (fromPanel && state.map) state.map.flyTo([s.lat, s.lon], Math.max(state.map.getZoom(), 13), { duration: 0.8 });
}

/* ---------- Foto groß ---------- */

const viewer = { list: [], i: 0, release: null, token: 0 };

function openViewer(list, i) {
  if (!list || !list.length) return;
  viewer.list = list;
  $('viewer').hidden = false;
  push('viewer');
  showPhoto(Math.min(i, list.length - 1));
}
async function showPhoto(i) {
  viewer.i = i;
  const p = viewer.list[i];
  const token = ++viewer.token;
  const img = $('v-img');
  if (viewer.release) { viewer.release(); viewer.release = null; }
  img.removeAttribute('src');
  // Sofort die Vorschau zeigen, dann das große Bild nachladen.
  state.store.thumb(p).then((u) => { if (token === viewer.token && u && !img.src) img.src = u; });
  const stop = p.stopId && state.trip.stops.find((s) => s.id === p.stopId);
  $('v-cap').innerHTML = `${esc(p.caption || stop?.title || '')}<small>${esc([fmtDay(p.time), p.at ? fmtTime(p.at) : '', `${i + 1} von ${viewer.list.length}`].filter(Boolean).join(' · '))}</small>`;
  $('v-prev').disabled = i === 0;
  $('v-next').disabled = i === viewer.list.length - 1;
  $('v-prev').style.visibility = viewer.list.length > 1 ? '' : 'hidden';
  $('v-next').style.visibility = viewer.list.length > 1 ? '' : 'hidden';
  try {
    const full = await state.store.full(p);
    if (token !== viewer.token || $('viewer').hidden) { full?.release(); return; }
    if (full) { img.src = full.url; viewer.release = full.release; } else if (!img.src) $('v-cap').innerHTML += '<small>Dieses Foto kann der Browser nicht anzeigen (z. B. HEIC).</small>';
  } catch {
    if (token === viewer.token) $('v-cap').innerHTML += '<small>Dieses Foto kann der Browser nicht anzeigen (z. B. HEIC).</small>';
  }
}
function closeViewer() {
  $('viewer').hidden = true;
  viewer.token++;
  if (viewer.release) { viewer.release(); viewer.release = null; }
  $('v-img').removeAttribute('src');
}
$('v-prev').addEventListener('click', () => viewer.i > 0 && showPhoto(viewer.i - 1));
$('v-next').addEventListener('click', () => viewer.i < viewer.list.length - 1 && showPhoto(viewer.i + 1));
$('viewer').addEventListener('click', (e) => { if (e.target === $('viewer')) back(); });
swipe($('viewer'), () => $('v-next').click(), () => $('v-prev').click());

/* ---------- Tagebuch ---------- */

const diary = { list: [], i: 0 };

function openDiary(id) {
  const trip = state.trip;
  diary.list = trip.entries;
  diary.i = Math.max(0, diary.list.findIndex((e) => e.id === id));
  $('diary').hidden = false;
  push('diary');
  renderPage();
}
function renderPage() {
  const e = diary.list[diary.i];
  const trip = state.trip;
  const stop = e.stopId && trip.stops.find((s) => s.id === e.stopId);
  const ph = trip.photos.filter((p) => (p.entryId === e.id || (stop && p.stopId === stop.id)) && state.store.has(p));
  groups.set('e:' + e.id, ph);
  const page = $('d-page');
  page.innerHTML = `<h3>${esc(e.title || 'Tagebuch')}</h3>
    <div class="when">${esc([fmtDate(e.time), e.at ? fmtTime(e.at) : '', stop?.title].filter(Boolean).join(' · '))}</div>
    <div class="body">${esc(e.body)}</div>${strip(ph, 'e:' + e.id)}`;
  page.scrollTop = 0;
  page.querySelectorAll('[data-group]').forEach((b) => b.addEventListener('click', () => openViewer(groups.get(b.dataset.group), +b.dataset.i)));
  watchThumbs(page);
  $('d-count').textContent = `Seite ${diary.i + 1} von ${diary.list.length}`;
  $('d-prev').disabled = diary.i === 0;
  $('d-next').disabled = diary.i === diary.list.length - 1;
}
$('d-prev').addEventListener('click', () => { if (diary.i > 0) { diary.i--; renderPage(); } });
$('d-next').addEventListener('click', () => { if (diary.i < diary.list.length - 1) { diary.i++; renderPage(); } });
$('diary').addEventListener('click', (e) => { if (e.target === $('diary')) back(); });
swipe($('d-page'), () => $('d-next').click(), () => $('d-prev').click());

/* ---------- Tastatur und Wischen ---------- */

document.addEventListener('keydown', (e) => {
  const top = stack[stack.length - 1];
  if (e.key === 'Escape' && (top === 'viewer' || top === 'diary')) back();
  if (top === 'viewer') { if (e.key === 'ArrowLeft') $('v-prev').click(); if (e.key === 'ArrowRight') $('v-next').click(); }
  if (top === 'diary') { if (e.key === 'ArrowLeft') $('d-prev').click(); if (e.key === 'ArrowRight') $('d-next').click(); }
});

function swipe(el, next, prev) {
  let x0 = null, y0 = 0;
  el.addEventListener('touchstart', (e) => { x0 = e.touches[0].clientX; y0 = e.touches[0].clientY; }, { passive: true });
  el.addEventListener('touchend', (e) => {
    if (x0 == null) return;
    const dx = e.changedTouches[0].clientX - x0;
    const dy = e.changedTouches[0].clientY - y0;
    x0 = null;
    if (Math.abs(dx) > 60 && Math.abs(dx) > Math.abs(dy) * 1.5) (dx < 0 ? next : prev)();
  });
}

show('start');
