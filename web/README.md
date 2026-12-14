# Breadcrumbz Web-Ansicht

Reine HTML/JavaScript-Seite ohne Build-Schritt, veröffentlicht über
`.github/workflows/pages.yml` auf GitHub Pages.

- `js/zip.js` liest nur das ZIP-Inhaltsverzeichnis und einzelne Einträge (Blob.slice + DecompressionStream, ZIP64).
- `js/crypt.js` entschlüsselt `.breadcrumbz` mit Passwort (Gegenstück zu `ShareCrypto.kt`, Web Crypto).
- `js/trip.js` liest `reise_daten.json` / `reise.json` (Format wie `BackupJson.kt`), Pin-Reihenfolge wie `RouteOrder.kt`, Linien wie `RouteStyling.kt` (offline).
- `js/photos.js` entpackt Fotos erst bei Bedarf, Vorschau 480 px, höchstens 90 im Speicher. Verschickte Reisen: Vollbild höchstens 1200 px, kein „Bild speichern“.
- `vendor/leaflet` Leaflet 1.9.4 (BSD-2), `fonts/` Caveat und Nunito (SIL OFL), auf Latein verkleinert.

Ändert sich das Dateiformat in der App, muss `js/trip.js` mitgezogen werden.

Lokal testen: `python3 -m http.server` im Ordner `web/` und http://localhost:8000 öffnen.
