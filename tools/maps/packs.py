"""Shared helpers for the offline region packs: region outlines, tile lists, PMTiles output."""

import json

import mercantile
from pmtiles.tile import Compression, TileType, zxy_to_tileid
from pmtiles.writer import Writer
from shapely.geometry import box, shape
from shapely.prepared import prep


def load_region(path):
    """The region outline written by regions.py (<id>.geojson), as a shapely geometry."""
    with open(path) as f:
        data = json.load(f)
    if data.get("type") == "FeatureCollection":
        data = data["features"][0]
    if data.get("type") == "Feature":
        data = data["geometry"]
    return shape(data)


def region_tiles(region, zoom):
    """All tiles of one zoom level that touch the region."""
    west, south, east, north = region.bounds
    test = prep(region)
    for t in mercantile.tiles(west, south, east, north, zooms=zoom):
        b = mercantile.bounds(t)
        if test.intersects(box(b.west, b.south, b.east, b.north)):
            yield t


def write_pmtiles(path, tiles, tile_type, bounds, min_zoom, max_zoom, metadata):
    """tiles: dict {(z, x, y): bytes}. Written in tile-id order, so the archive is clustered."""
    ordered = sorted(tiles.items(), key=lambda kv: zxy_to_tileid(*kv[0]))
    west, south, east, north = bounds
    with open(path, "wb") as f:
        w = Writer(f)
        for (z, x, y), data in ordered:
            w.write_tile(zxy_to_tileid(z, x, y), data)
        w.finalize(
            {
                "tile_type": tile_type,
                "tile_compression": Compression.NONE,
                "min_zoom": min_zoom,
                "max_zoom": max_zoom,
                "min_lon_e7": int(west * 1e7),
                "min_lat_e7": int(south * 1e7),
                "max_lon_e7": int(east * 1e7),
                "max_lat_e7": int(north * 1e7),
                "center_zoom": max(min_zoom, max_zoom - 4),
                "center_lon_e7": int((west + east) / 2 * 1e7),
                "center_lat_e7": int((south + north) / 2 * 1e7),
            },
            metadata,
        )


__all__ = ["load_region", "region_tiles", "write_pmtiles", "TileType"]
