"""Rooscape: the game's icons enlarged for Discord embeds (web/rooscape_icons.py, /icon/...)."""

from __future__ import annotations

import json
import re
import struct
import zlib
from pathlib import Path

import rooscape_icons as icons
import serve
from test_serve import ask, base  # noqa: F401 - the site on a local port

HERE = Path(__file__).resolve().parent
SPRITES = HERE.parent / "server" / "data" / "academy" / "sprites"


def pixels(png: bytes) -> tuple[int, int, list[bytes]]:
    """An 8-bit RGBA PNG written with no row filter (as enlarge writes) as its rows."""
    w, h = struct.unpack(">II", png[16:24])
    data, at = b"", 8
    while at + 8 <= len(png):
        n, kind = struct.unpack(">I4s", png[at:at + 8])
        assert zlib.crc32(png[at + 4:at + 8 + n]) == struct.unpack(">I", png[at + 8 + n:at + 12 + n])[0]
        data += png[at + 8:at + 8 + n] if kind == b"IDAT" else b""
        at += 12 + n
    raw = zlib.decompress(data)
    assert all(raw[y * (w * 4 + 1)] == 0 for y in range(h))
    return w, h, [raw[y * (w * 4 + 1) + 1:(y + 1) * (w * 4 + 1)] for y in range(h)]


def test_every_named_icon_has_its_sprite_and_every_skill_has_a_name():
    # the names: the site's own hiscores icons for every skill (Dungeoneering too), and the side tabs'
    js = (HERE / "static" / "site.js").read_text()
    site = dict(re.findall(r"(\w+): (\d+)", re.search(r"const ICON = \{([^}]*)\}", js).group(1)))
    for skill, sprite in site.items():
        assert icons.NAMES[skill.lower()] == int(sprite), skill
    assert len(icons.SKILLS) == 25 and {"combat", "stats", "quest", "music"} <= set(icons.TABS)
    for name, sprite in icons.NAMES.items():
        assert (SPRITES / "ui" / f"{sprite}.png").is_file(), name


def test_an_icon_is_its_sprite_with_each_pixel_a_block_on_a_square_canvas():
    for path, src in (("/icon/attack.png", "ui/197.png"), ("/icon/stats.png", "ui/898.png"), ("/icon/item/4151.png", "item/4151.png")):
        small = (SPRITES / src).read_bytes()
        w, h = struct.unpack(">II", small[16:24])
        side, big_h, rows = pixels(icons.icon(SPRITES, path))
        assert side == big_h == max(w, h) * icons.SCALE and side >= 100, path
        # every block is one colour, and the picture is not empty
        s = icons.SCALE
        for y in range(0, side, s):
            for x in range(0, side, s):
                block = {rows[y + dy][(x + dx) * 4:(x + dx) * 4 + 4] for dy in range(s) for dx in range(s)}
                assert len(block) == 1, (path, x, y)
        assert any(r[i + 3] for r in rows for i in range(0, side * 4, 4)), path


def test_enlarge_reads_every_row_filter_and_leaves_other_pictures_alone():
    # a 2x2 RGBA picture written with each of PNG's row filters comes out the same picture, enlarged
    want = [bytes([10, 20, 30, 255, 40, 50, 60, 128]), bytes([70, 80, 90, 0, 100, 110, 120, 255])]

    def filtered(f: int) -> bytes:
        out, prev = b"", bytes(8)
        for row in want:
            line = bytearray()
            for i in range(8):
                a, b, c = (row[i - 4] if i >= 4 else 0), prev[i], (prev[i - 4] if i >= 4 else 0)
                p = a + b - c
                paeth = a if abs(p - a) <= abs(p - b) and abs(p - a) <= abs(p - c) else b if abs(p - b) <= abs(p - c) else c
                line.append((row[i] - [0, a, b, (a + b) // 2, paeth][f]) & 255)
            out += bytes([f]) + bytes(line)
            prev = row
        return out

    for f in range(5):
        png = b"\x89PNG\r\n\x1a\n" + icons._chunk(b"IHDR", struct.pack(">IIBBBBB", 2, 2, 8, 6, 0, 0, 0)) + icons._chunk(b"IDAT", zlib.compress(filtered(f))) + icons._chunk(b"IEND", b"")
        side, _, rows = pixels(icons.enlarge(png, 2))
        assert side == 4 and rows[0] == rows[1] == want[0][:4] * 2 + want[0][4:] * 2 and rows[2] == rows[3] == want[1][:4] * 2 + want[1][4:] * 2, f
    assert icons.enlarge(b"GIF89a") == b"GIF89a"


def test_only_icon_paths_with_a_sprite_answer():
    for path in ("/icon/nosuchname.png", "/icon/item/999999.png", "/icon/item/../ui/1.png", "/icon/ui/1.jpg", "/icon/Attack.png", "/icon/item/-1.png"):
        assert icons.icon(SPRITES, path) is None, path


def test_every_item_a_monster_or_a_chest_can_give_has_its_picture():
    # the drop tables' items (the feed of rare drops shows their pictures): each has an exported sprite, but for the
    # tables' own stand-ins, which are no items a player can hold
    drops = (HERE.parent / "server" / "data" / "configs" / "drop_tables.json").read_text()
    names = {int(i["id"]): i.get("name", "") for i in json.loads((HERE.parent / "server" / "data" / "configs" / "item_configs.json").read_text())}
    missing = {int(i) for i in re.findall(r'"id"\s*:\s*"?(\d+)', drops) if int(i) in names and not (SPRITES / "item" / f"{int(i)}.png").is_file()}
    assert all("Drop Table" in names[i] for i in missing), sorted(missing)


def test_the_site_serves_icons_and_the_hook_and_the_copy_are_there(base):  # noqa: F811
    was, serve.Handler.sprites = serve.Handler.sprites, SPRITES
    try:
        status, headers, body = ask(base + "/icon/dungeoneering.png")
        item, none = ask(base + "/icon/item/995.png")[0], ask(base + "/icon/nosuchname.png")[0]
    finally:
        serve.Handler.sprites = was
    assert status == 200 and body[:8] == b"\x89PNG\r\n\x1a\n" and headers.get("Content-Type") == "image/png"
    assert item == 200 and none == 404
    assert "if rooscape_icons.answer(self, path): return  # Rooscape" in (HERE / "serve.py").read_text()
    assert "COPY web/rooscape_icons.py ./" in (HERE.parent / "deploy" / "docker" / "Dockerfile").read_text()
