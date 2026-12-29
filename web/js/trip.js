// Reisedaten aus reise_daten.json (Backup) bzw. reise.json (verschickte Reise)
// lesen und für die Anzeige aufbereiten. Die Regeln folgen der App:
// RouteOrder.kt (Reihenfolge der Pins) und RouteStyling.kt (Linienführung).

export const MODES = {
  WALK: { label: 'Zu Fuß', icon: '<path d="M12,4.5a2,2 0,1 0,4 0a2,2 0,1 0,-4 0"/><path d="M13,8L10,14L13,16L12,23M10,14L7,19M13,9L17,12"/>' },
  BIKE: { label: 'Fahrrad', icon: '<path d="M2,17a4,4 0,1 0,8 0a4,4 0,1 0,-8 0"/><path d="M16,17a4,4 0,1 0,8 0a4,4 0,1 0,-8 0"/><path d="M6,17L10,9H17L20,17M10,9L13,17L17,9M9,6H12"/>' },
  KAYAK: { label: 'Boot', icon: '<path d="M3,17L23,17L20,21.5L6,21.5Z"/><path d="M13,17L13,3.5M13,4.5L20.5,14.5L13,14.5M11,6.5L6,14.5L11,14.5Z"/>' },
  CAR: { label: 'Auto', icon: '<path d="M4,16L6,10C7,8 8,8 10,8H16C18,8 19,8 20,10L22,16V19H4Z"/><path d="M6,19a2,2 0,1 0,4 0a2,2 0,1 0,-4 0"/><path d="M16,19a2,2 0,1 0,4 0a2,2 0,1 0,-4 0"/>' },
  TRAIN: { label: 'Bahn', icon: '<path d="M9,3H17A3,3 0,0 1,20 6V16A3,3 0,0 1,17 19H9A3,3 0,0 1,6 16V6A3,3 0,0 1,9 3Z"/><path d="M6,11H20"/><path d="M9,19L7,23M17,19L19,23"/><path d="M9.5,15a0.5,0.5 0,1 0,1 0a0.5,0.5 0,1 0,-1 0"/><path d="M15.5,15a0.5,0.5 0,1 0,1 0a0.5,0.5 0,1 0,-1 0"/>' },
  PLANE: { label: 'Flugzeug', icon: '<path d="M13,3C14,3 14.5,4 14.5,6V11L23,15V17L14.5,15V20L17,22V23L13,22L9,23V22L11.5,20V15L3,17V15L11.5,11V6C11.5,4 12,3 13,3Z"/>' },
  CAMPER: { label: 'Campingbus', icon: '<path d="M5,7H19A2,2 0,0 1,21 9V16A2,2 0,0 1,19 18H5A2,2 0,0 1,3 16V9A2,2 0,0 1,5 7Z"/><path d="M21,11H23V16H21"/><path d="M3,12H21"/><path d="M6,19a2,2 0,1 0,4 0a2,2 0,1 0,-4 0"/><path d="M15,19a2,2 0,1 0,4 0a2,2 0,1 0,-4 0"/>' },
};

const arr = (x) => (Array.isArray(x) ? x : []);
const num = (x) => (typeof x === 'number' && isFinite(x) ? x : null);
const str = (x, d = '') => (typeof x === 'string' ? x : d);

/**
 * Liest die JSON-Wurzel. Gibt { kind: 'backup'|'reise', sender, reduced, trips: [...] }
 * zurück; jede Reise trägt ihre Pins, Einträge, Fotos usw. schon zugeordnet.
 */
export function parseRoot(root) {
  const format = str(root.format);
  if (format !== 'breadcrumbz-backup' && format !== 'breadcrumbz-reise') {
    throw new Error('Das ist keine Breadcrumbz-Datei.');
  }
  if ((num(root.version) ?? 1) > 1) {
    throw new Error('Diese Datei stammt aus einer neueren Breadcrumbz-Version. Die Web-Ansicht kennt sie noch nicht.');
  }
  const isBackup = format === 'breadcrumbz-backup';
  const tripRows = isBackup ? arr(root.trips) : (root.trip ? [root.trip] : []);
  const by = (rows, key) => {
    const m = new Map();
    for (const r of rows) {
      const k = r[key];
      if (!m.has(k)) m.set(k, []);
      m.get(k).push(r);
    }
    return m;
  };
  const stops = by(arr(root.stops), 'tripId');
  const entries = by(arr(root.entries), 'tripId');
  const photos = by(arr(root.photos), 'tripId');
  const waypoints = by(arr(root.waypoints), 'tripId');
  const modes = by(arr(root.segmentModes), 'tripId');

  const trips = tripRows.map((t) => buildTrip(
    t,
    // Verschickte Reisen: tripId in den Zeilen ist die des Absenders – passt.
    stops.get(t.id) || [], entries.get(t.id) || [], photos.get(t.id) || [],
    waypoints.get(t.id) || [], modes.get(t.id) || [],
  ));
  trips.sort((a, b) => (b.start ?? b.createdAt) - (a.start ?? a.createdAt));
  return {
    kind: isBackup ? 'backup' : 'reise',
    sender: str(root.sender).trim() || null,
    reduced: !!root.reducedPhotos,
    trips,
  };
}

function buildTrip(t, stopRows, entryRows, photoRows, waypointRows, modeRows) {
  const stops = stopRows.map((s) => ({
    id: str(s.id), title: str(s.title, 'Wegpunkt'),
    lat: num(s.latitude) ?? 0, lon: num(s.longitude) ?? 0,
    sortIndex: num(s.sortIndex) ?? 0, visitedAt: num(s.visitedAt),
    createdAt: num(s.createdAt) ?? 0, entryId: s.entryId ?? null,
    outer: !!s.isArrivalDeparture, inTimeline: s.showInTimeline !== false,
    parking: !!s.isParking,
  }));
  const entries = entryRows.map((e) => ({
    id: str(e.id), stopId: e.stopId ?? null, at: num(e.entryAt),
    title: str(e.title), body: str(e.body), sortIndex: num(e.sortIndex) ?? 0,
    createdAt: num(e.createdAt) ?? 0, timeFromPhoto: !!e.timeFromPhoto,
  })).filter((e) => e.title.trim() || e.body.trim());
  const photos = photoRows.map((p) => ({
    id: str(p.id), file: str(p.fileName), mime: str(p.mimeType, 'image/jpeg'),
    stopId: p.stopId ?? null, entryId: p.entryId ?? null,
    at: num(p.capturedAt), lat: num(p.latitude), lon: num(p.longitude),
    caption: str(p.caption), sortIndex: num(p.sortIndex) ?? 0, createdAt: num(p.createdAt) ?? 0,
  }));

  // Reihenfolge der Pins wie in der App (chronologicalStops).
  const entryById = new Map(entries.map((e) => [e.id, e]));
  const entryByStop = new Map();
  for (const e of entries) if (e.stopId && !entryByStop.has(e.stopId)) entryByStop.set(e.stopId, e);
  for (const s of stops) if (s.entryId && entryById.has(s.entryId)) entryByStop.set(s.id, entryById.get(s.entryId));
  for (const s of stops) {
    const entry = entryByStop.get(s.id);
    const pts = photos.filter((p) => p.stopId === s.id || (entry && p.entryId === entry.id))
      .map((p) => p.at ?? p.createdAt);
    const manual = entry && !entry.timeFromPhoto ? entry.at : null;
    s.time = s.visitedAt ?? manual ?? (pts.length ? Math.min(...pts) : null) ?? entry?.at ?? s.createdAt;
  }
  stops.sort((a, b) => a.time - b.time || a.sortIndex - b.sortIndex);

  // Wem gehören Einträge und Fotos? Eintrag → Pin, Foto → Pin (direkt oder über den Eintrag).
  const stopById = new Map(stops.map((s) => [s.id, s]));
  for (const e of entries) {
    if (!e.stopId || !stopById.has(e.stopId)) {
      const owner = stops.find((s) => s.entryId === e.id);
      e.stopId = owner ? owner.id : null;
    }
    e.time = e.at ?? e.createdAt;
  }
  for (const p of photos) {
    p.time = p.at ?? p.createdAt;
    if (!p.stopId && p.entryId) p.stopId = entryById.get(p.entryId)?.stopId ?? null;
    if (p.stopId && !stopById.has(p.stopId)) p.stopId = null;
  }
  photos.sort((a, b) => a.time - b.time || a.sortIndex - b.sortIndex);
  entries.sort((a, b) => a.time - b.time || a.sortIndex - b.sortIndex);

  const modeOf = new Map(modeRows.map((m) => [`${m.fromStopId}>${m.toStopId}`, { mode: str(m.mode, 'CAR'), routing: m.routing ?? null, hidden: m.hidden === true, transit: m.transit === true }]));
  const via = new Map();
  for (const w of [...waypointRows].sort((a, b) => (a.sortIndex ?? 0) - (b.sortIndex ?? 0))) {
    const k = w.afterStopId ?? '';
    if (!via.has(k)) via.set(k, []);
    via.get(k).push([num(w.latitude) ?? 0, num(w.longitude) ?? 0]);
  }

  const times = [...stops.map((s) => s.time), ...photos.map((p) => p.time)].filter(Boolean);
  const defaultMode = str(t.defaultTransportMode, 'CAR');
  return {
    id: str(t.id), title: str(t.title, 'Reise'), description: str(t.description),
    start: num(t.startDate) ?? (times.length ? Math.min(...times) : null),
    end: num(t.endDate) ?? (times.length ? Math.max(...times) : null),
    createdAt: num(t.createdAt) ?? 0, coverPhotoId: t.coverPhotoId ?? null,
    defaultMode, routeMode: str(t.routeMode, 'AUTO'),
    stops, entries, photos, modeOf, via, route: routeVisits(stops, modeOf, defaultMode),
  };
}

/**
 * Reihenfolge der Linie wie in der App (ParkingRoute.kt): nach einer Wanderung
 * ab einem Parkplatz führt sie dorthin zurück. Die Rückkehr ist kein Pin.
 */
function routeVisits(stops, modeOf, defaultMode) {
  const walks = (i) => i >= 0 && i + 1 < stops.length
    && (modeOf.get(`${stops[i].id}>${stops[i + 1].id}`)?.mode ?? defaultMode) === 'WALK';
  const out = [];
  for (let i = 0; i < stops.length; i++) {
    const stop = stops[i];
    out.push(stop);
    if (!stop.parking || walks(i - 1) || !walks(i)) continue;
    while (walks(i)) out.push(stops[++i]);
    const end = stops[i];
    const leaves = i === stops.length - 1 && end.outer;
    if (!leaves && meters(end, stop) > 30) {
      out.push({ ...stop, id: `${stop.id}#zurueck`, outer: false, returnTo: stop.id, returnFrom: end.id });
    }
  }
  return out;
}

function meters(a, b) {
  const rad = Math.PI / 180;
  const h = Math.sin((b.lat - a.lat) * rad / 2) ** 2
    + Math.cos(a.lat * rad) * Math.cos(b.lat * rad) * Math.sin((b.lon - a.lon) * rad / 2) ** 2;
  return 2 * 6371000 * Math.asin(Math.min(1, Math.sqrt(h)));
}

/** Gespeicherte Wahl zum Abschnitt a → b. Weiterfahrt vom Parkplatz: ab dem letzten Fußpunkt. */
const storedLeg = (trip, a, b) => trip.modeOf.get(`${a.returnFrom ?? a.id}>${b.returnTo ?? b.id}`);

/** Verkehrsmittel und Routenwahl des Abschnitts a → b. */
export function segmentInfo(trip, a, b) {
  const s = storedLeg(trip, a, b);
  if (b.returnTo && !MODES[s?.mode]) return { mode: 'WALK', routing: s?.routing ?? null };
  return { mode: MODES[s?.mode] ? s.mode : (MODES[trip.defaultMode] ? trip.defaultMode : 'CAR'), routing: s?.routing ?? null };
}

/**
 * Linien der Reise als Liste { points: [[lat,lon],…], subtle, mode }.
 * Offline wie in der App: Bögen für Flüge, Welle fürs Boot, sonst ein weicher
 * Spline durch Pins und selbst gesetzte Zwischenpunkte.
 */
export function routeLines(trip) {
  const s = trip.route;
  if (s.length < 2) return [];
  if (trip.routeMode === 'DIRECT') {
    const runs = [[]];
    s.forEach((stop, i) => {
      if (i > 0 && storedLeg(trip, s[i - 1], stop)?.hidden) runs.push([]);
      else if (i > 0) runs.at(-1).push(...(trip.via.get(stop.id) || []));
      runs.at(-1).push([stop.lat, stop.lon]);
    });
    return runs.filter((pts) => pts.length > 1)
      .map((pts) => ({ points: smooth(pts), subtle: false, mode: trip.defaultMode }));
  }
  const out = [];
  for (let i = 1; i < s.length; i++) {
    const from = s[i - 1];
    const to = s[i];
    // In der App ausgeblendet: keine Linie.
    if (storedLeg(trip, from, to)?.hidden) continue;
    const { mode, routing } = segmentInfo(trip, from, to);
    const extra = trip.via.get(to.id) || [];
    const nodes = [[from.lat, from.lon], ...extra, [to.lat, to.lon]];
    let points;
    if (routing === 'DIRECT' && mode !== 'PLANE') {
      points = nodes;
    } else {
      const raw = [];
      for (let k = 1; k < nodes.length; k++) {
        const seg = mode === 'PLANE' ? flightArc(nodes[k - 1], nodes[k])
          : mode === 'KAYAK' ? wave(nodes[k - 1], nodes[k])
            : [nodes[k - 1], nodes[k]];
        raw.push(...(k === 1 ? seg : seg.slice(1)));
      }
      points = mode === 'PLANE' || mode === 'KAYAK' ? raw : smooth(raw);
    }
    const subtle = (i === 1 && from.outer) || (i === s.length - 1 && to.outer)
      || !!storedLeg(trip, from, to)?.transit;
    out.push({ points, subtle, mode, from, to });
  }
  return out;
}

function smooth(src) {
  if (src.length < 3) return src;
  const res = [];
  for (let i = 0; i < src.length - 1; i++) {
    const p0 = src[Math.max(i - 1, 0)], p1 = src[i], p2 = src[i + 1], p3 = src[Math.min(i + 2, src.length - 1)];
    for (let step = 0; step < 12; step++) {
      const t = step / 12, t2 = t * t, t3 = t2 * t;
      const f = (j) => 0.5 * (2 * p1[j] + (-p0[j] + p2[j]) * t + (2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]) * t2 + (-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j]) * t3);
      res.push([f(0), f(1)]);
    }
  }
  res.push(src[src.length - 1]);
  return res;
}

function flightArc(a, b) {
  const cosLat = Math.max(Math.cos(((a[0] + b[0]) / 2) * Math.PI / 180), 0.05);
  const dLat = b[0] - a[0];
  const dLon = (b[1] - a[1]) * cosLat;
  const len = Math.hypot(dLat, dLon);
  if (!len) return [a, b];
  let pLat = dLon / len, pLon = -dLat / len;
  if (pLat < 0) { pLat = -pLat; pLon = -pLon; }
  const lift = len * 0.2;
  const res = [];
  for (let i = 0; i <= 40; i++) {
    const t = i / 40, arch = 4 * t * (1 - t);
    res.push([a[0] + dLat * t + pLat * lift * arch, a[1] + (b[1] - a[1]) * t + pLon * lift * arch / cosLat]);
  }
  return res;
}

function wave(a, b) {
  const res = [];
  const dLat = b[0] - a[0], dLon = b[1] - a[1];
  const len = Math.hypot(dLat, dLon) || 1;
  const amp = len * 0.06;
  for (let i = 0; i <= 24; i++) {
    const t = i / 24;
    const side = Math.sin(t * Math.PI * 2) * amp;
    res.push([a[0] + dLat * t - (dLon / len) * side, a[1] + dLon * t + (dLat / len) * side]);
  }
  return res;
}

const dayFmt = new Intl.DateTimeFormat('de-DE', { weekday: 'short', day: 'numeric', month: 'short' });
const dateFmt = new Intl.DateTimeFormat('de-DE', { day: 'numeric', month: 'long', year: 'numeric' });
const timeFmt = new Intl.DateTimeFormat('de-DE', { hour: '2-digit', minute: '2-digit' });
export const fmtDay = (ms) => (ms ? dayFmt.format(new Date(ms)) : '');
export const fmtDate = (ms) => (ms ? dateFmt.format(new Date(ms)) : '');
export const fmtTime = (ms) => (ms ? timeFmt.format(new Date(ms)) : '');

export function fmtRange(a, b) {
  if (!a) return '';
  if (!b || new Date(a).toDateString() === new Date(b).toDateString()) return fmtDate(a);
  const da = new Date(a), db = new Date(b);
  const same = da.getFullYear() === db.getFullYear();
  const left = new Intl.DateTimeFormat('de-DE', same ? { day: 'numeric', month: 'long' } : { day: 'numeric', month: 'long', year: 'numeric' }).format(da);
  return `${left} – ${fmtDate(b)}`;
}

export function dayCount(a, b) {
  if (!a || !b) return null;
  const d = (x) => { const t = new Date(x); return Date.UTC(t.getFullYear(), t.getMonth(), t.getDate()); };
  return Math.round((d(b) - d(a)) / 86400000) + 1;
}
