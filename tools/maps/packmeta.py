"""Prints one metadata field of a published PMTiles pack, reading only its header and metadata
over HTTP ranges; prints nothing if the pack or the field does not exist.

    python packmeta.py URL FIELD        e.g. the EOX layer a photo pack was built from
"""

import gzip
import json
import struct
import sys
import urllib.request


def get(url, start, length):
    req = urllib.request.Request(url, headers={"Range": f"bytes={start}-{start + length - 1}"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


def main():
    url, field = sys.argv[1:3]
    try:
        header = get(url, 0, 127)
    except Exception:
        return
    if header[:7] != b"PMTiles":
        return
    offset, length = struct.unpack_from("<QQ", header, 24)
    data = get(url, offset, length)
    if header[97] == 2:  # internal compression gzip
        data = gzip.decompress(data)
    value = json.loads(data).get(field)
    if value is not None:
        print(value)


if __name__ == "__main__":
    main()
