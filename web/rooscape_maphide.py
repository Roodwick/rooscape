"""Rooscape (local change, not upstream): nobody in the Wilderness on the website's live map.

The world leaves them out of its map feed itself (server/src/main/platform/live/RooscapeMapHide.kt: the game's own
Wilderness test, so no place there ever leaves the world). This is the website's second lock on the same door: every
snapshot the site gets from a world (/api/map/players) is cleaned here before it is kept or served, by the Wilderness
zone's borders as the game has them (server/src/main/core/game/world/map/zone/impl/WildernessZone.java; the test
test_rooscape_maphide.py fails when the two differ). So even a world on an older build shows nobody there."""

# (x0, y0, x1, y1) inclusive, any floor: the Wilderness above ground, its dungeon under Edgeville, and regions 12192,
# 12193 and 11937 (the deep Wilderness dungeons), as WildernessZone's INSTANCE lists them.
BORDERS = ((2944, 3525, 3400, 3975), (3070, 9924, 3135, 10002))
REGIONS = (12192, 12193, 11937)


def wild(x, y) -> bool:
    """Whether the tile (x, y) is in the Wilderness by the zone's borders (any floor; a bad tile counts as wild)."""
    try:
        x, y = int(x), int(y)
    except (TypeError, ValueError):
        return True
    return any(x0 <= x <= x1 and y0 <= y <= y1 for x0, y0, x1, y1 in BORDERS) or ((x >> 6) << 8 | (y >> 6)) in REGIONS


def scrub(d):
    """A world's map snapshot without anyone standing in the Wilderness: out of every frame and the roster; a row
    (name, kind, combat, look) only for a character still in a frame or the roster, the frames' indexes renumbered to
    match; the counts from the last frame, as the world counts them."""
    if not isinstance(d, dict):
        return d
    rows = d.get("players") or []
    frames = [[e for e in f.get("p") or [] if isinstance(e, list) and len(e) >= 3 and not wild(e[1], e[2])] for f in d.get("frames") or []]
    roster = [e for e in d.get("roster") or [] if isinstance(e, list) and len(e) >= 3 and not wild(e[1], e[2])]
    if sum(map(len, frames)) == sum(len(f.get("p") or []) for f in d.get("frames") or []) and len(roster) == len(d.get("roster") or []):
        return d  # nobody there: the snapshot as the world sent it
    named = {e[0] for e in roster}
    used = {e[0] for p in frames for e in p}
    new = {}
    for i, r in enumerate(rows):
        if i in used or (isinstance(r, dict) and r.get("n") in named and r.get("n") is not None):
            new[i] = len(new)
    out = dict(d)
    if "players" in d:
        out["players"] = [rows[i] for i in new]
    if "frames" in d:
        out["frames"] = [{**f, "p": [[new[e[0]], *e[1:]] for e in p if e[0] in new]} for f, p in zip(d.get("frames") or [], frames)]
    if "roster" in d:
        out["roster"] = roster
    if "counts" in d:
        counts = {k: 0 for k in d.get("counts") or {}}
        for e in (frames[-1] if frames else []):
            r = rows[e[0]] if isinstance(e[0], int) and 0 <= e[0] < len(rows) else None
            if isinstance(r, dict):
                counts[r.get("kind")] = counts.get(r.get("kind"), 0) + 1
        out["counts"] = counts
    return out
