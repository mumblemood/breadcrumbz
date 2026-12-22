#!/bin/sh
# Trägt den direkten Download-Link der neuesten APK ins README ein.
# Aufruf: sh scripts/update-readme-link.sh Breadcrumbz_v0.46.apk [README.md]
set -eu

APK="$1"
README="${2:-README.md}"

VERSION=$(printf '%s\n' "$APK" | sed -nE 's/^Breadcrumbz_(v[0-9]+(\.[0-9]+)+)\.apk$/\1/p')
if [ -z "$VERSION" ]; then
  echo "Unerwarteter APK-Name: $APK" >&2
  exit 1
fi
if ! grep -q '^<!-- download:start' "$README" || ! grep -q '^<!-- download:end' "$README"; then
  echo "Markierungen download:start/download:end fehlen in $README" >&2
  exit 1
fi

URL="https://github.com/mumblemood/breadcrumbz/releases/download/latest/$APK"
TMP=$(mktemp)
awk -v line="**[⬇ Breadcrumbz $VERSION herunterladen]($URL)**" '
  /^<!-- download:end/ { skip = 0 }
  !skip { print }
  /^<!-- download:start/ { print line; skip = 1 }
' "$README" > "$TMP"
cat "$TMP" > "$README"
rm -f "$TMP"
