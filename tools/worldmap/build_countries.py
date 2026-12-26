#!/usr/bin/env python3
"""Baut die Länderdaten der Weltkarte (app/src/main/assets/world/*.bin).

Quelle: Natural Earth 1:10m, Ländergrenzen in der deutschen Sichtweise
(gemeinfrei), https://www.naturalearthdata.com – Datei:
https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_10m_admin_0_countries_deu.geojson

Aufruf:  npm install mapshaper
         python3 build_countries.py ne_10m_admin_0_countries_deu.geojson node_modules/.bin/mapshaper

Dateiformat (Zahlen als LEB128, Vorzeichen per Zickzack):
  Anzahl Länder; je Land: Code, Name (Länge + UTF-8), Anzahl Flächen;
  je Fläche: Anzahl Ringe (der erste ist der Umriss, der Rest sind Löcher);
  je Ring: Anzahl Punkte, dann Länge/Breite in Tausendstel Grad, jeweils als
  Abstand zum vorigen Punkt des Rings. Der Schlusspunkt wird weggelassen.
"""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

OUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/world"

# Stützpunkte und unbewohnte Riffe zählen nicht als eigenes Land.
MERGE = {"ESB": "CYP", "WSB": "CYP", "USG": "CUB", "BRI": "BRA", "CLP": "FRA",
         "CSI": "AUS", "ATC": "AUS", "IOA": "AUS"}
DROP = {"BRT", "PGA", "SCR"}
# Kürzere, im Alltag übliche Namen.
NAMES = {"CHN": "China", "USA": "USA", "GBR": "Großbritannien",
         "COD": "Kongo (Dem. Rep.)", "COG": "Kongo (Rep.)",
         "TWN": "Taiwan", "FSM": "Mikronesien", "CPV": "Kap Verde",
         "UMI": "Kleinere US-Inseln", "MAC": "Macau", "CYP": "Zypern", "MDA": "Moldau"}

LEVELS = {
    # Genau genug, um einen Pin nahe der Grenze richtig zuzuordnen (~800 m).
    "countries_fine.bin": ["-simplify", "dp", "interval=800", "keep-shapes"],
    # Für den Blick auf die ganze Welt; kleine Inseln fallen weg.
    "countries_coarse.bin": ["-simplify", "dp", "interval=8000", "keep-shapes",
                             "-filter-islands", "min-area=300km2"],
}


def unsigned(value):
    out = bytearray()
    while value > 127:
        out.append(value & 127 | 128)
        value >>= 7
    out.append(value)
    return bytes(out)


def signed(value):
    return unsigned(value * 2 if value >= 0 else -value * 2 - 1)


def text(value):
    raw = value.encode("utf-8")
    return unsigned(len(raw)) + raw


def clean_rings(polygon):
    """Ringe in Tausendstel Grad; leer, wenn vom Umriss nichts übrig bleibt."""
    rings = []
    for index, ring in enumerate(polygon):
        points = []
        for lon, lat in ring:
            point = (round(lon * 1000), round(lat * 1000))
            if not points or points[-1] != point:
                points.append(point)
        if points[0] == points[-1]:
            points.pop()
        if len(points) >= 3:
            rings.append(points)
        elif index == 0:
            return []
    return rings


def encode(features):
    out = bytearray(unsigned(len(features)))
    for feature in features:
        geometry = feature["geometry"]
        polygons = geometry["coordinates"]
        if geometry["type"] == "Polygon":
            polygons = [polygons]
        shapes = [rings for rings in map(clean_rings, polygons) if rings]
        out += text(feature["properties"]["code"]) + text(feature["properties"]["name"])
        out += unsigned(len(shapes))
        for rings in shapes:
            out += unsigned(len(rings))
            for points in rings:
                out += unsigned(len(points))
                last = (0, 0)
                for point in points:
                    out += signed(point[0] - last[0]) + signed(point[1] - last[1])
                    last = point
    return bytes(out)


def main(source, mapshaper):
    data = json.loads(Path(source).read_text(encoding="utf-8"))
    names = {f["properties"]["ADM0_A3"]: f["properties"]["NAME_DE"] for f in data["features"]}
    names.update(NAMES)
    features = []
    for feature in data["features"]:
        code = feature["properties"]["ADM0_A3"]
        if code in DROP:
            continue
        code = MERGE.get(code, code)
        features.append({"type": "Feature", "geometry": feature["geometry"],
                         "properties": {"code": code, "name": names[code]}})
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as folder:
        plain = Path(folder, "in.json")
        plain.write_text(json.dumps({"type": "FeatureCollection", "features": features}))
        for name, simplify in LEVELS.items():
            result = Path(folder, "out.json")
            subprocess.run(
                [mapshaper, plain, "-dissolve", "code", "copy-fields=name", *simplify,
                 "-clean", "-sort", "name", "-o", result, "format=geojson",
                 "precision=0.001", "force"], check=True)
            simple = json.loads(result.read_text(encoding="utf-8"))["features"]
            raw = encode([f for f in simple if f["geometry"]])
            (OUT / name).write_bytes(raw)
            print(name, len(simple), "Länder,", len(raw), "Bytes")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
