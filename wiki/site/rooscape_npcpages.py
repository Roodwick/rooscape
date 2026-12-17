"""Rooscape: one page for an NPC of several levels that has no article of its own.

The knowledge store gives each (name, level, options) its own page and, where no one of them is the one a player meets,
titles them all by level ("Forgotten ranger (level 23)"). An NPC the 2009 wiki has an article on joins that article
and its levels become the page's variants (Ice spider). Dungeoneering's floor monsters and bosses came in 2010 and have
none, so no page had their bare name and the client's Drops panel, which asks by name, found "No drop table". Here they
join one page of that name the same way, each level a variant with its own drops.
"""
from __future__ import annotations

from collections import Counter


def lone_names(kpages: list[dict], norm) -> Counter:
    """By bare name: how many NPC things are titled by it ("bare"), and how many NPC things have it ("all")."""
    c = Counter(("bare", norm(p["name"])) for p in kpages if p["kind"] == "npc" and p["title"] == p["name"])
    c.update(("all", norm(p["name"])) for p in kpages if p["kind"] == "npc")
    return c


def title(p: dict, t: str, has_article: bool, lone: Counter, text: dict, norm) -> str:
    """The page an NPC thing [p] joins: its bare name's when it is titled by a level (or other qualifier), has no
    article, others share its name and none of them nor anything else has that page; else [t], the page build.py chose.
    A lone NPC titled "Cat (1234)" keeps its page: build.py already sends its bare name there."""
    if p["kind"] != "npc" or has_article or p["title"] == p["name"]:
        return t
    bare = norm(p["name"])
    return bare if lone[("all", bare)] > 1 and not lone[("bare", bare)] and bare not in text else t
