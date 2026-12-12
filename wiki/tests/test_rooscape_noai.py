"""Rooscape: the wiki has no word of AI play (site/rooscape_noai.py). These fail when an upstream update changes a text an
edit replaces, or adds a new mention, so the edits are brought up to date before the update is installed."""
from pathlib import Path

import build
import rooscape_noai

PAGES = Path(__file__).resolve().parent.parent / "pages"


def test_every_edit_still_finds_its_text():
    academy = build.load_academy_pages(PAGES)
    for title, edits in rooscape_noai.EDITS.items():
        assert title in academy, f"wiki/pages has no {title}"
        for old, _ in edits:
            assert old in academy[title], f"{title} no longer has: {old}"


def test_no_page_mentions_ai_play():
    out = rooscape_noai.pages(build.load_academy_pages(PAGES))
    assert not rooscape_noai.DROP & set(out)
    for title, text in out.items():
        found = rooscape_noai.WORDS.findall(rooscape_noai.LORE.sub("", text))
        assert not found, (title, found)


def test_a_section_goes_down_to_the_next_heading():
    text = "a\n== Co-pilot ==\nb\n=== More ===\nc\n== Logging in ==\nd"
    assert rooscape_noai.drop_sections(text) == "a\n== Logging in ==\nd"
