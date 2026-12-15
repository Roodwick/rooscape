"""Rooscape: the item icons redrawn with their textures (deploy/rooscape/item-icons/) are still the files in the tree.

Upstream exports item icons with textured surfaces in one flat colour; Rooscape replaced those icons with the game
client's own drawing. An upstream update that exports the icons again would put the flat ones back: this fails then,
and deploy/rooscape/item-icons/README.md says how to draw them again.
"""

from __future__ import annotations

import hashlib
import json
import struct
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
ITEMS = HERE.parent / "server" / "data" / "academy" / "sprites" / "item"
REDRAWN = json.loads((HERE / "rooscape" / "item-icons" / "redrawn.json").read_text())


def colours(png: bytes) -> int:
    """How many colours an 8-bit RGBA PNG's solid pixels have (rows unfiltered or filtered by PNG's five ways)."""
    w, h = struct.unpack(">II", png[16:24])
    assert png[24:26] == b"\x08\x06"
    data, at = b"", 8
    while at + 8 <= len(png):
        n, kind = struct.unpack(">I4s", png[at:at + 8])
        data += png[at + 8:at + 8 + n] if kind == b"IDAT" else b""
        at += 12 + n
    raw, line, prev, seen = zlib.decompress(data), w * 4, bytearray(w * 4), set()
    for y in range(h):
        f, row = raw[y * (line + 1)], bytearray(raw[y * (line + 1) + 1:(y + 1) * (line + 1)])
        for i in range(line):
            a, b, c = (row[i - 4] if i >= 4 else 0), prev[i], (prev[i - 4] if i >= 4 else 0)
            p = a + b - c
            paeth = a if abs(p - a) <= abs(p - b) and abs(p - a) <= abs(p - c) else b if abs(p - b) <= abs(p - c) else c
            row[i] = (row[i] + [0, a, b, (a + b) // 2, paeth][f]) & 255
        seen |= {bytes(row[i:i + 3]) for i in range(0, line, 4) if row[i + 3]}
        prev = row
    return len(seen)


def test_every_redrawn_icon_is_the_file_in_the_tree():
    assert len(REDRAWN) >= 70
    wrong = [i for i, sha in REDRAWN.items() if hashlib.sha256((ITEMS / f"{i}.png").read_bytes()).hexdigest() != sha]
    assert not wrong, f"upstream's flat icons are back for {wrong}: deploy/rooscape/item-icons/README.md"


def test_the_fire_capes_show_their_lava_and_every_icon_is_a_32_pixel_cell():
    for i in ("6570", "16600", "3122"):  # fire cape, infernal cape, granite shield
        assert i in REDRAWN and colours((ITEMS / f"{i}.png").read_bytes()) > 20, i
    for i in REDRAWN:
        assert struct.unpack(">II", (ITEMS / f"{i}.png").read_bytes()[16:24]) == (32, 32), i
