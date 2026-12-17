"""Rooscape: Dungeoneering's floor monsters show their drops (the dump's "dgDrops", wiki/knowledge/build.py dg_drops)."""

import importlib.util
from pathlib import Path

_spec = importlib.util.spec_from_file_location("knowledge_build_dg", Path(__file__).resolve().parents[2] / "wiki/knowledge/build.py")
kb = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(kb)


def test_a_floor_monsters_rows_become_its_drop_links():
    # Given an icefiend page, its bones and ashes pages, and a dump row for each
    s = kb.Store({})
    fiend, bones, coins = s.page("npc", "Icefiend", {"level": 12}), s.page("item", "Ashes", {}), s.page("item", "Rusty coins", {})
    s.of[("npc", 10140)], s.of[("item", 19000)], s.of[("item", 19601)] = fiend, bones, coins
    kb.dg_drops(s, {"dgDrops": {"10140": [[19000, "1", "always"], [19601, "10-100", "1/12"], [5, "1", "1/9"]]}})
    # Then the npc drops both known items with their counts and rates, and each item is dropped by it
    drops = [l for l in fiend["links"] if l["rel"] == "drops"]
    assert [(l["count"], l["rate"]) for l in drops] == [("1", "always"), ("10-100", "1/12")]
    assert any(l["rel"] == "dropped_by" for l in coins["links"]) and s.stats["dgDropTables"] == 1


def test_a_dump_without_them_changes_nothing():
    s = kb.Store({})
    kb.dg_drops(s, {})
    assert not s.pages and not s.stats


def test_the_builder_calls_it():
    src = (Path(__file__).resolve().parents[2] / "wiki/knowledge/build.py").read_text()
    assert "    dg_drops(s, dump)  # Rooscape:" in src
