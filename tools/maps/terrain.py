"""Terrain pack: Copernicus DEM GLO-30 -> Terrarium tiles (lossless WebP) -> <id>-terrain.pmtiles.

The app reads heights from it offline (altitude, shot angle) and MapLibre can draw it as
a raster-dem source. Heights are rounded to whole metres: the DEM is not more accurate
than that, and the blue channel stays 0, so the tiles are several times smaller. Lossless WebP is ~40% smaller than PNG.

Source: Copernicus DEM GLO-30 (c) DLR e.V. 2010-2014 and (c) Airbus Defence and Space GmbH
2014-2018, provided under COPERNICUS by the European Union and ESA; all rights reserved.
Free for any use with this attribution.

    python terrain.py REGION.geojson OUT.pmtiles [--cache DIR] [--min-zoom 6] [--max-zoom 12]
"""

import argparse
import io
import math
import os
import sys
import urllib.error
import urllib.request
import warnings

import mercantile
import numpy as np
import rasterio
from PIL import Image
from rasterio.enums import Resampling
from rasterio.transform import from_bounds
from rasterio.warp import reproject

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from packs import TileType, load_region, region_tiles, write_pmtiles  # noqa: E402

DEM_URL = "https://copernicus-dem-30m.s3.amazonaws.com/{name}/{name}.tif"
SIZE = 256


def dem_name(lat, lon):
    ns = "N" if lat >= 0 else "S"
    ew = "E" if lon >= 0 else "W"
    return f"Copernicus_DSM_COG_10_{ns}{abs(lat):02d}_00_{ew}{abs(lon):03d}_00_DEM"


def fetch_dem(lat, lon, cache):
    """Path of the 1x1 degree DEM tile, downloaded once; None where there is none (sea)."""
    name = dem_name(lat, lon)
    path = os.path.join(cache, name + ".tif")
    missing = path + ".missing"
    if os.path.exists(path):
        return path
    if os.path.exists(missing):
        return None
    try:
        with urllib.request.urlopen(DEM_URL.format(name=name), timeout=120) as r, open(path + ".part", "wb") as f:
            while chunk := r.read(1 << 20):
                f.write(chunk)
    except urllib.error.HTTPError as e:
        if e.code in (403, 404):  # the bucket answers 403 for tiles that do not exist
            open(missing, "w").close()
            return None
        raise
    os.replace(path + ".part", path)
    return path


def encode(heights):
    """Terrarium: value = h + 32768 -> R = value // 256, G = value % 256, B = fraction (0 here)."""
    heights = np.nan_to_num(heights, nan=0.0)  # outside the region or sea
    v = np.clip(np.rint(heights) + 32768, 0, 65535).astype(np.uint32)
    rgb = np.zeros(heights.shape + (3,), np.uint8)
    rgb[..., 0] = v >> 8
    rgb[..., 1] = v & 255
    buf = io.BytesIO()
    Image.fromarray(rgb, "RGB").save(buf, "WEBP", lossless=True, method=6)
    return buf.getvalue()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("region")
    ap.add_argument("out")
    ap.add_argument("--cache", default="dem-cache")
    ap.add_argument("--min-zoom", type=int, default=6)
    ap.add_argument("--max-zoom", type=int, default=12)
    a = ap.parse_args()
    os.makedirs(a.cache, exist_ok=True)

    region = load_region(a.region)
    west, south, east, north = region.bounds
    sources = {}
    for lat in range(math.floor(south), math.ceil(north)):
        for lon in range(math.floor(west), math.ceil(east)):
            path = fetch_dem(lat, lon, a.cache)
            if path:
                sources[(lat, lon)] = rasterio.open(path)
    print(f"DEM tiles: {len(sources)}", file=sys.stderr)

    # Highest zoom straight from the DEM, lower zooms averaged from their children.
    z = a.max_zoom
    level = {}
    for t in region_tiles(region, z):
        b = mercantile.xy_bounds(t)
        g = mercantile.bounds(t)
        dst = np.full((SIZE, SIZE), np.nan, np.float32)
        for lat in range(math.floor(g.south), math.ceil(g.north)):
            for lon in range(math.floor(g.west), math.ceil(g.east)):
                src = sources.get((lat, lon))
                if src is None:
                    continue
                reproject(
                    source=rasterio.band(src, 1),
                    destination=dst,
                    dst_transform=from_bounds(b.left, b.bottom, b.right, b.top, SIZE, SIZE),
                    dst_crs="EPSG:3857",
                    dst_nodata=np.nan,
                    init_dest_nodata=False,
                    resampling=Resampling.bilinear,
                )
        level[(t.x, t.y)] = dst
    tiles = {(z, x, y): encode(h) for (x, y), h in level.items()}
    print(f"z{z}: {len(level)} tiles", file=sys.stderr)

    while z > a.min_zoom:
        z -= 1
        parents = {}
        for (x, y), h in level.items():
            px, py = x // 2, y // 2
            p = parents.setdefault((px, py), np.full((SIZE * 2, SIZE * 2), np.nan, np.float32))
            p[(y % 2) * SIZE:(y % 2 + 1) * SIZE, (x % 2) * SIZE:(x % 2 + 1) * SIZE] = h
        with warnings.catch_warnings():  # an all-NaN block (outside the region) stays NaN
            warnings.simplefilter("ignore", RuntimeWarning)
            level = {k: np.nanmean(p.reshape(SIZE, 2, SIZE, 2), axis=(1, 3)) for k, p in parents.items()}
        tiles.update({(z, x, y): encode(h) for (x, y), h in level.items()})
        print(f"z{z}: {len(level)} tiles", file=sys.stderr)

    write_pmtiles(
        a.out, tiles, TileType.WEBP, region.bounds, a.min_zoom, a.max_zoom,
        {
            "name": "terrain",
            "encoding": "terrarium",
            "attribution": "Copernicus DEM GLO-30 © DLR e.V. 2010-2014 and © Airbus Defence and Space GmbH 2014-2018, provided under COPERNICUS by the EU and ESA",
        },
    )
    print(f"{a.out}: {os.path.getsize(a.out) / 1e6:.1f} MB, {len(tiles)} tiles", file=sys.stderr)


if __name__ == "__main__":
    main()
