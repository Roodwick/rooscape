"""Rooscape: the live map's Replays tab has no Bench list (Toddwick, 2026-12-12: no AI anywhere players look). The Bench
is upstream's measure of language models' bots; Rooscape runs none, and its list and links name models. This fails when
an upstream update moves either hook line or adds the list back another way (packages/rooscape-nobench)."""
from pathlib import Path

APP = Path(__file__).resolve().parent.parent / "research/orb/renderer/src/academy"


def test_the_replays_tab_lists_no_bench():
    panels = (APP / "ReplayPanels.tsx").read_text()
    assert '    // ["bench", "Bench"], Rooscape: no Bench list' in panels
    views = panels[panels.index("const VIEWS"):panels.index("];", panels.index("const VIEWS"))]
    assert [l.strip() for l in views.splitlines() if l.strip().startswith("[")] == ['["picks", "Picks"],', '["brackets", "Brackets"],', '["bot", "Bots"],']


def test_the_address_cannot_open_it():
    app = (APP / "LiveMapApp.tsx").read_text()
    assert '    return view === "picks" || view === "brackets" ? { view, bot: "" } : undefined; // Rooscape: no Bench list' in app
    assert 'view === "bench" ?' not in app
