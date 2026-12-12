"""Photo pack: Sentinel-2 cloudless mosaic by EOX -> WebP tiles -> <id>-photo.pmtiles.

The same imagery the app shows online in the Photo and Hybrid layers, so offline looks
the same, only without the Polish orthophoto. Zoom 13 is the mosaic's own 10 m detail.
The mosaic changes once a year, so the workflow rebuilds this pack only when --layer
changes; the monthly run reuses the last one.

Licence (2018 and later mosaics): CC BY-NC-SA 4.0, "Sentinel-2 cloudless - https://s2maps.eu
by EOX IT Services GmbH (Contains modified Copernicus Sentinel data <year>)". Non-commercial:
fine while the app is free and has no ads. ShareAlike: the packs are published under the
same licence (see the release notes the workflow writes).

    python photo.py REGION.geojson OUT.pmtiles [--layer s2cloudless-2025_3857] [--max-zoom 13]
"""

import argparse
import http.client
import io
import os
import sys
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from packs import TileType, load_region, region_tiles, write_pmtiles  # noqa: E402

URL = "https://tiles.maps.eox.at/wmts/1.0.0/{layer}/default/g/{z}/{y}/{x}.jpg"
AGENT = "KGW Labs Ballistics offline-pack builder (+https://github.com/krzysztofgw-pl/ballistics-calculator)"


def fetch(url, tries=6):
    """The tile's bytes; None for a tile the server does not have, or one that kept failing."""
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": AGENT})
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return None
        except (OSError, http.client.HTTPException):
            # Dropped connections, resets, short reads: wait and try again.
            pass
        time.sleep(2 ** i)
    print(f"  gave up on {url}", file=sys.stderr)
    return FAILED


FAILED = object()  # sentinel: the tile kept failing


def webp(jpg, quality):
    buf = io.BytesIO()
    Image.open(io.BytesIO(jpg)).convert("RGB").save(buf, "WEBP", quality=quality, method=6)
    return buf.getvalue()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("region")
    ap.add_argument("out")
    ap.add_argument("--layer", default="s2cloudless-2025_3857")
    ap.add_argument("--url", default=URL, help="tile URL template (for tests)")
    ap.add_argument("--min-zoom", type=int, default=5)
    ap.add_argument("--max-zoom", type=int, default=13)
    ap.add_argument("--quality", type=int, default=72)
    ap.add_argument("--workers", type=int, default=4, help="parallel requests; keep it low, EOX is a free service")
    a = ap.parse_args()

    region = load_region(a.region)
    wanted = [(t.z, t.x, t.y) for z in range(a.min_zoom, a.max_zoom + 1) for t in region_tiles(region, z)]
    print(f"{len(wanted)} tiles", file=sys.stderr)

    def one(zxy):
        z, x, y = zxy
        data = fetch(a.url.format(layer=a.layer, z=z, x=x, y=y))
        if data is FAILED:
            return zxy, FAILED
        return zxy, webp(data, a.quality) if data else None

    tiles = {}
    failed = 0
    with ThreadPoolExecutor(a.workers) as pool:
        for i, (zxy, data) in enumerate(pool.map(one, wanted), 1):
            if data is FAILED:
                failed += 1
            elif data:
                tiles[zxy] = data
            if i % 500 == 0:
                print(f"  {i}/{len(wanted)}", file=sys.stderr)

    # A few holes are tolerable (the online imagery fills them when there is signal); many are not.
    if failed > len(wanted) // 100:
        sys.exit(f"{failed} of {len(wanted)} tiles failed")
    # A wrong layer name answers 404 everywhere: an empty pack must not replace a good one.
    if len(tiles) < len(wanted) // 2:
        sys.exit(f"only {len(tiles)} of {len(wanted)} tiles exist; is --layer {a.layer} right?")
    year = a.layer.split("-")[1].split("_")[0] if "-" in a.layer else ""
    write_pmtiles(
        a.out, tiles, TileType.WEBP, region.bounds, a.min_zoom, a.max_zoom,
        {
            "name": "photo",
            "layer": a.layer,
            "license": "CC BY-NC-SA 4.0",
            "attribution": f"Sentinel-2 cloudless - https://s2maps.eu by EOX IT Services GmbH (Contains modified Copernicus Sentinel data {year})",
        },
    )
    print(f"{a.out}: {os.path.getsize(a.out) / 1e6:.1f} MB, {len(tiles)} tiles", file=sys.stderr)


if __name__ == "__main__":
    main()
