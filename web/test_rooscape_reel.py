"""Rooscape: the home page's film (static/reel/player.mp4) is Rooscape's own cut of upstream's. Toddwick, 2026-12-13:
upstream's 1:16 film from 0:10.6 to 1:02 (51.4 s), without the opening and closing title cards and the AI co-pilot
and iPhone clips (no AI play; the iPhone page is hidden). Re-made with ffmpeg -ss 10.6 -to 62.0 (libx264 crf 22, aac
128k, +faststart). This fails when an upstream update replaces the film: cut the new one the same way before installing."""
import hashlib
import struct
from pathlib import Path

FILM = Path(__file__).resolve().parent / "static" / "reel" / "player.mp4"
SHA256 = "4331e270bf8adaf3b4b2b0de06387d2aed62950f4e299ce49b25174417fa093b"


def test_the_film_is_rooscapes_cut():
    assert hashlib.sha256(FILM.read_bytes()).hexdigest() == SHA256, "static/reel/player.mp4 is not Rooscape's cut"


def test_the_film_runs_51_seconds_and_starts_at_once():
    head = FILM.read_bytes()[:1 << 20]
    at = head.find(b"mvhd")
    assert 0 <= at < 4096, "the film's index is not at its start (+faststart)"
    scale, length = struct.unpack(">II", head[at + 16:at + 24]) if head[at + 4] == 0 else struct.unpack(">IQ", head[at + 24:at + 36])
    assert abs(length / scale - 51.4) < 0.1
