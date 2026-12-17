"""Rooscape: an NPC of several levels with no article shares one page of its bare name (wiki/site/rooscape_npcpages.py),
so the client's Drops panel, which asks by name, finds Dungeoneering's floor monsters and bosses."""

import importlib.util
import sys
from pathlib import Path

SITE = Path(__file__).resolve().parents[1] / "site"
sys.path.insert(0, str(SITE))
import rooscape_npcpages as rp  # noqa: E402

norm = lambda t: t[:1].upper() + t[1:]  # build.py's norm, enough here


def npc(name, title):
    return {"kind": "npc", "name": name, "title": title}


def test_levels_with_no_article_and_no_bare_page_join_the_bare_name():
    pages = [npc("Forgotten ranger", "Forgotten ranger (level 23)"), npc("Forgotten ranger", "Forgotten ranger (level 41)")]
    lone = rp.lone_names(pages, norm)
    assert [rp.title(p, p["title"], False, lone, {}, norm) for p in pages] == ["Forgotten ranger", "Forgotten ranger"]


def test_an_npc_with_an_article_or_a_bare_page_keeps_its_page():
    pages = [npc("Ice spider", "Ice spider"), npc("Ice spider", "Ice spider (level 17)")]
    lone = rp.lone_names(pages, norm)
    assert rp.title(pages[1], "Ice spider (level 17)", False, lone, {}, norm) == "Ice spider (level 17)"
    lone2 = rp.lone_names(pages[1:], norm)
    assert rp.title(pages[1], "Ice spider", True, lone2, {"Ice spider": "..."}, norm) == "Ice spider"
    assert rp.title(pages[1], "Ice spider (level 17)", False, lone2, {"Ice spider": "an article of another kind"}, norm) == "Ice spider (level 17)"


def test_a_lone_npc_keeps_its_page():
    cat = npc("Cat", "Cat (1234)")
    assert rp.title(cat, "Cat (1234)", False, rp.lone_names([cat], norm), {}, norm) == "Cat (1234)"


def test_other_kinds_are_left_alone():
    item = {"kind": "item", "name": "Bow string", "title": "Bow string (19152)"}
    assert rp.title(item, "Bow string (19152)", False, rp.lone_names([item], norm), {}, norm) == "Bow string (19152)"


def test_the_builder_calls_it():
    src = (SITE / "build.py").read_text()
    assert "        t = rooscape_npcpages.title(p, t, art in text, lone, text, norm)  # Rooscape:" in src
