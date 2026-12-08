"""index.json for the app: every region with the packs the "maps" release has for it.

    python index.py REGIONS.json ASSETS.json OUT.json

ASSETS.json is `gh release view maps --json assets` (name, size, url, updatedAt).
Pack names: <region>-map.pmtiles, <region>-photo.pmtiles, <region>-terrain.pmtiles.
A region shows up only once it has at least one pack, so a partial build is still usable.
"""

import json
import sys
from datetime import datetime, timezone

LAYERS = ("map", "photo", "terrain")

ATTRIBUTION = {
    "map": "© OpenStreetMap contributors (ODbL), OpenMapTiles schema",
    "photo": "Sentinel-2 cloudless - https://s2maps.eu by EOX IT Services GmbH (Contains modified Copernicus Sentinel data), CC BY-NC-SA 4.0",
    "terrain": "Copernicus DEM GLO-30, provided under COPERNICUS by the EU and ESA",
}


def main():
    regions_path, assets_path, out_path = sys.argv[1:4]
    with open(regions_path) as f:
        regions = json.load(f)
    with open(assets_path) as f:
        assets = {a["name"]: a for a in json.load(f)["assets"]}

    out = []
    for r in regions:
        layers = {}
        for layer in LAYERS:
            a = assets.get(f"{r['id']}-{layer}.pmtiles")
            if a:
                layers[layer] = {"url": a["url"], "size": a["size"], "updated": a["updatedAt"]}
        if layers:
            out.append({**r, "layers": layers})

    doc = {
        "version": 1,
        "generated": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "attribution": ATTRIBUTION,
        "regions": out,
    }
    with open(out_path, "w") as f:
        json.dump(doc, f, ensure_ascii=False, separators=(",", ":"))
    print(f"{len(out)} regions with packs", file=sys.stderr)


if __name__ == "__main__":
    main()
