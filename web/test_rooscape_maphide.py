"""Rooscape: nobody in the Wilderness on the website's live map (Toddwick, 2026-12-13: "at all, ever"). The world
leaves them out of its feed (server: platform.live.RooscapeMapHide, RooscapeMapHideTest); the website cleans every
snapshot again (rooscape_maphide.py). This fails when an upstream update moves the Wilderness's borders, drops a hook
line, or brings back the map's whole-world count (packages/rooscape-maphide)."""
import re
from pathlib import Path

import rooscape_maphide as m

ROOT = Path(__file__).resolve().parent.parent
ZONE = ROOT / "server/src/main/core/game/world/map/zone/impl/WildernessZone.java"


def test_the_borders_are_the_games():
    line = next(l for l in ZONE.read_text().splitlines() if "INSTANCE = new WildernessZone(" in l)
    boxes = tuple(tuple(map(int, b)) for b in re.findall(r"new ZoneBorders\((\d+), (\d+), (\d+), (\d+)\)", line))
    regions = tuple(int(r) for r in re.findall(r"ZoneBorders\.forRegion\((\d+)\)", line))
    assert boxes == m.BORDERS and regions == m.REGIONS


def test_wild_tiles():
    for x, y in [(3093, 3525), (3200, 3975), (2944, 3525), (3400, 3700), (3100, 9950), (3040, 10270), (3040, 10330), (2980, 10330)]:
        assert m.wild(x, y), (x, y)
    for x, y in [(3093, 3524), (3222, 3218), (3164, 3487), (2943, 3600), (3401, 3700), (3100, 9900)]:
        assert not m.wild(x, y), (x, y)
    assert m.wild("x", None)


def snapshot():
    rows = [{"n": "town", "kind": "people"}, {"n": "ditch", "kind": "people"}, {"n": "walker", "kind": "people"}]
    return {"now": 5, "delay": 300000, "end": 2, "counts": {"people": 1, "bots": 0}, "players": rows,
            "roster": [["town", 3222, 3218, 0], ["ditch", 3093, 3530, 0], ["past", 3300, 3800, 1]],
            "frames": [{"t": 1, "full": 1, "e": [{"n": "town", "x": 3222, "y": 3218, "z": 0}, {"n": "ditch", "x": 3093, "y": 3530, "z": 0},
                                                 {"n": "walker", "x": 3093, "y": 3520, "z": 0}],
                        "n": [{"n": "#1", "x": 3221, "y": 3218, "z": 0, "id": 1}, {"n": "#2", "x": 3100, "y": 9950, "z": 0, "id": 90}],
                        "p": [{"id": 1, "x": 3093, "y": 3520, "toX": 3093, "toY": 3530}, {"id": 2, "x": 3222, "y": 3218, "toX": 3224, "toY": 3218}]},
                       {"t": 2, "e": [{"n": "town", "x": 3223, "y": 3218, "z": 0, "chat": "hi"}, {"n": "walker", "x": 3093, "y": 3525, "z": 0}], "n": [],
                        "gone": ["#9"]}]}


def test_scrub_leaves_nothing_in_the_wilderness():
    d = m.scrub(snapshot())
    assert [r["n"] for r in d["players"]] == ["town", "walker"]
    assert d["roster"] == [["town", 3222, 3218, 0]]
    first, second = d["frames"]
    assert [e["n"] for e in first["e"]] == ["town", "walker"] and first["gone"] == ["ditch", "#2"]
    assert [e["n"] for e in first["n"]] == ["#1"] and [s["id"] for s in first["p"]] == [2]
    assert second["e"] == [{"n": "town", "x": 3223, "y": 3218, "z": 0, "chat": "hi"}] and second["gone"] == ["#9", "walker"]
    assert d["counts"] == {"people": 1, "bots": 0}
    for f in d["frames"]:
        for k in ("e", "n"):
            assert not any(m.wild(e["x"], e["y"]) for e in f[k])


def test_scrub_keeps_a_clean_answer_as_it_was():
    d = {"now": 1, "counts": {"people": 1}, "players": [{"n": "a", "kind": "people"}], "roster": [["a", 3222, 3218, 0]],
         "frames": [{"t": 1, "full": 1, "e": [{"n": "a", "x": 3222, "y": 3218, "z": 0}], "n": []}]}
    assert m.scrub(d) is d
    assert m.scrub({"players": []}) == {"players": []}
    assert m.scrub(None) is None


def test_the_hooks_are_in_upstreams_files():
    serve = (ROOT / "web/serve.py").read_text()
    assert "import rooscape_maphide  # Rooscape" in serve
    assert "                if not player and status == 200: d = rooscape_maphide.scrub(d)  # Rooscape\n" in serve
    assert serve.index("d = rooscape_maphide.scrub(d)") < serve.index("return (status if status in (200, 400, 404) else 502), json.dumps(d).encode()")
    assert "COPY web/rooscape_maphide.py ./" in (ROOT / "deploy/docker/Dockerfile").read_text()
    app = (ROOT / "research/orb/renderer/src/academy/LiveMapApp.tsx").read_text()
    assert "const total = live.roster.length; // Rooscape" in app
    assert 'fmt(w.id === live.world ? live.roster.length : w.players)' in app
    assert "fmt(w.players) :" not in app
