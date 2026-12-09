"""
The regions offered for offline maps: Polish voivodeships, Ukrainian oblasts and Russia's
Kaliningrad Oblast, from Natural Earth's admin-1 boundaries (public domain). Selected by ISO 3166-2 code, so Crimea and Sevastopol
count as Ukraine. Kyiv City goes with Kyiv Oblast and Sevastopol with Crimea.

Writes into the output folder:
- regions.json: id, country, name, area, bounding box and a simplified outline of each region
  (the outline draws the thumbnail in the app);
- <id>.geojson: the region buffered by about 2 km, for cutting the map, photo and terrain.

Usage: python regions.py ne_10m_admin_1_states_provinces.geojson OUT_DIR [--only pl-ma,ua-23]
"""
import argparse
import json
import os

from pyproj import Geod
from shapely.geometry import mapping, shape
from shapely.ops import unary_union

# Voivodeships by their Polish names, as people there say them.
POLISH = {
    "PL-DS": "Dolnośląskie", "PL-KP": "Kujawsko-pomorskie", "PL-LU": "Lubelskie", "PL-LB": "Lubuskie",
    "PL-LD": "Łódzkie", "PL-MA": "Małopolskie", "PL-MZ": "Mazowieckie", "PL-OP": "Opolskie",
    "PL-PK": "Podkarpackie", "PL-PD": "Podlaskie", "PL-PM": "Pomorskie", "PL-SL": "Śląskie",
    "PL-SK": "Świętokrzyskie", "PL-WN": "Warmińsko-mazurskie", "PL-WP": "Wielkopolskie", "PL-ZP": "Zachodniopomorskie",
}
# Merged into the region named on the right.
MERGE = {"UA-30": "UA-32", "UA-40": "UA-43"}
UKRAINIAN = {"UA-43": "Crimea", "UA-32": "Kyiv Oblast"}
# Single regions of other countries, by code.
OTHER = {"RU-KGD": "Kaliningrad Oblast"}

GEOD = Geod(ellps="WGS84")


def area_km2(geom):
    return abs(GEOD.geometry_area_perimeter(geom)[0]) / 1e6


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("naturalearth")
    ap.add_argument("out")
    ap.add_argument("--only", default="")
    args = ap.parse_args()
    only = {s.strip().lower() for s in args.only.split(",") if s.strip()}

    features = json.load(open(args.naturalearth, encoding="utf-8"))["features"]
    parts = {}
    for f in features:
        code = (f["properties"].get("iso_3166_2") or "").upper()
        if not (code.startswith("PL-") or code.startswith("UA-") or code in OTHER):
            continue
        code = MERGE.get(code, code)
        parts.setdefault(code, []).append((shape(f["geometry"]), f["properties"]))

    os.makedirs(args.out, exist_ok=True)
    regions = []
    for code, items in sorted(parts.items()):
        rid = code.lower()
        if only and rid not in only:
            continue
        geom = unary_union([g for g, _ in items]).buffer(0)
        props = next(p for g, p in items if (p.get("iso_3166_2") or "").upper() == code)
        country = code[:2].lower()
        if code in OTHER:
            name = OTHER[code]
        elif country == "pl":
            name = POLISH[code]
        else:
            name = UKRAINIAN.get(code) or f"{props.get('name_en') or props['name']} Oblast"
        # About 2 km around the border (0.02° of latitude), so a range on the border is covered.
        cut = geom.buffer(0.02)
        with open(os.path.join(args.out, f"{rid}.geojson"), "w", encoding="utf-8") as fh:
            json.dump({"type": "Feature", "properties": {"id": rid}, "geometry": mapping(cut)}, fh)
        outline = geom.simplify(0.02, preserve_topology=True)
        regions.append({
            "id": rid,
            "country": country,
            "name": name,
            "areaKm2": round(area_km2(geom)),
            "bbox": [round(v, 4) for v in cut.bounds],
            # Rings of [lon, lat] rounded to ~100 m: enough for a thumbnail.
            "outline": [[[round(x, 3), round(y, 3)] for x, y in poly.exterior.coords]
                        for poly in (outline.geoms if outline.geom_type == "MultiPolygon" else [outline])],
        })
    with open(os.path.join(args.out, "regions.json"), "w", encoding="utf-8") as fh:
        json.dump(regions, fh, ensure_ascii=False)
    print(f"{len(regions)} regions")


if __name__ == "__main__":
    main()
