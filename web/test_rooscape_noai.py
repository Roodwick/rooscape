"""Rooscape: the site has no word of AI play (rooscape_noai.py). These fail when an upstream update changes a text an
edit replaces, or adds a new mention, so the edits are brought up to date before the update is installed."""
import re
from pathlib import Path

import rooscape_noai
import serve
from test_serve import ask, base  # noqa: F401 (base is the server fixture)

HERE = Path(__file__).resolve().parent
WORDS = re.compile(r"\bAIs?\b|co-?pilot|\bagents?\b|\bMCP\b|\bClaude\b|ChatGPT|language model", re.I)


def test_every_edit_still_finds_its_text_once():
    for name, edits in rooscape_noai.PAGES.items():
        text = (HERE / "pages" / f"{name}.html").read_text()
        for old, _ in edits:
            assert text.count(old) == 1, f"pages/{name}.html no longer has: {old}"
    js = (HERE / "static" / "site.js").read_text()
    for old, _ in rooscape_noai.SITE_JS:
        assert js.count(old) == 1, f"static/site.js no longer has: {old}"


def test_no_page_mentions_ai_play(base):  # noqa: F811
    site = serve.Handler.site
    site.ai_play, site.hidden = False, ("/ai", "/connect", "/ladder", "/league", "/research", "/iphone")
    try:
        for path in ("/connect", "/league", "/static/bot.py"):
            assert ask(base + path)[0] == 404, path
        for path in serve.PAGES:
            if any(path == h or path.startswith(h + "/") for h in site.hidden):
                continue
            status, _, body = ask(base + path)
            page = re.sub(r"<script\b.*?</script>", "", body.decode(), flags=re.S)
            # what a visitor reads: the text, and the hover titles and alt texts (not ids and classes)
            text = re.sub(r"<[^>]*>", " ", page) + " ".join(re.findall(r'(?:title|alt|placeholder|aria-label)="([^"]*)"', page))
            assert status == 200 and not WORDS.findall(text), (path, WORDS.findall(text))
        js = ask(base + "/static/site.js")[2].decode()
        for gone in ("% AI", "AI resident", "with an AI at the controls", "co-pilots", "'Your AI'", "RL agents", "connected AI"):
            assert gone not in js, gone
    finally:
        site.ai_play, site.hidden = True, ()
