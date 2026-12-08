Offline map packs for the Ballistics app (Settings > Offline maps). Not an app release.

One file per region and layer, in PMTiles format. The app reads `index.json`.

- `*-map.pmtiles`: © OpenStreetMap contributors. Data under the Open Database License (ODbL 1.0), https://www.openstreetmap.org/copyright. Vector tiles in the OpenMapTiles schema, built with Planetiler.
- `*-photo.pmtiles`: Sentinel-2 cloudless - https://s2maps.eu by EOX IT Services GmbH (Contains modified Copernicus Sentinel data). Licensed CC BY-NC-SA 4.0, and these packs are shared under the same licence.
- `*-terrain.pmtiles`: Copernicus DEM GLO-30 © DLR e.V. 2010-2014 and © Airbus Defence and Space GmbH 2014-2018, provided under COPERNICUS by the European Union and ESA. Heights rounded to whole metres, Terrarium encoding.
- Region outlines: Natural Earth (public domain).

Built by `.github/workflows/maps.yml` from `tools/maps/`.
