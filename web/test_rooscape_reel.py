"""Rooscape: the home page's film (static/reel/player.mp4) is Rooscape's own cut of upstream's. Toddwick, 2026-12-13:
no clip that says OSRS Academy, AI or iPhone. Kept from upstream's 1:16 film: 0:10.6-0:42.5 and 0:46.03-1:02 (47.9 s);
gone are the opening and closing title cards, Group Finder ("gaps filled by AI"), AI co-pilot and iPhone. Re-made with
ffmpeg trim/atrim 10.6:42.5 and 46.03:61.99, concat, libx264 crf 22, aac 128k, +faststart (packages/rooscape-reel-trim).
This fails when an upstream update replaces the film: cut the new one by the same rule before installing."""
import hashlib
import struct
from pathlib import Path

FILM = Path(__file__).resolve().parent / "static" / "reel" / "player.mp4"
SHA256 = "a19f042ef1a2865fdbe3a68c9c8ab6d89fb4f0e64ba598b51aef846d868f155f"


def test_the_film_is_rooscapes_cut():
    assert hashlib.sha256(FILM.read_bytes()).hexdigest() == SHA256, "static/reel/player.mp4 is not Rooscape's cut"


def test_the_film_runs_48_seconds_and_starts_at_once():
    head = FILM.read_bytes()[:1 << 20]
    at = head.find(b"mvhd")
    assert 0 <= at < 4096, "the film's index is not at its start (+faststart)"
    scale, length = struct.unpack(">II", head[at + 16:at + 24]) if head[at + 4] == 0 else struct.unpack(">IQ", head[at + 24:at + 36])
    assert abs(length / scale - 47.867) < 0.1
