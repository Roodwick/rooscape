"""Rooscape: three faults of the website's pages, mended as the pages are served (Toddwick, 2026-12-15), so upstream's
files stay as they are.

1. A big button went blank after a click (seen on going back to the page). site.js swaps a hiscores number between its
   short and full form on a click, and finds the number by the class `big`: a stone button is `btn big` too, has no
   short form, and so was emptied. Here the handler takes only the number's own element.
2. Centred lines of the game's pixel font came out blurred or sharp by chance. A line centred in its box starts on a
   half pixel when the room left over is odd, and the browser smears it. Here the page's column, the hero's heading,
   the home lead's lines and the button rows are each centred on a whole pixel.
3. The world list's line for the world (deploy/config.py ROOSCAPE_ABOUT) is not here: it is the deploy's.

Each anchor is found exactly once in upstream's file, or this raises: an upstream update that moves one is seen by
web/test_rooscape_sitefix.py before it is installed (packages/rooscape-sitefix)."""
from __future__ import annotations

import re

BIG = "e.target.closest('.big')"
BIG_NEW = "e.target.closest('span.big[data-short]')"

# the home page's lead: two lines parted by a <br>, each centred on its own
LEAD = re.compile(r'<p class="lead">([^<]*(?:<(?!br>|/p>)[^<]*)*)<br>([^<]*(?:<(?!br>|/p>)[^<]*)*)</p>')

CSS = """
/* ---- Rooscape (rooscape_sitefix.py): the pixel font is centred on whole pixels, so no line is smeared ---- */
body:not([data-page="map"]) main { margin-left: max(0px, round(down, calc((100% - 1000px) / 2), 1px)); margin-right: auto; }
.hero > h1, .cta, .lead > .line { position: relative; left: round(down, 50%, 1px); translate: round(down, -50%, 1px) 0; width: fit-content; max-width: 100%; margin-left: 0; margin-right: 0; }
.hero > .lead:has(> .line) { max-width: none; }
.lead > .line { display: block; max-width: min(100%, 520px); }
"""


def _swap(text: str, old: str, new: str, where: str) -> str:
    if text.count(old) != 1:
        raise ValueError(f"rooscape_sitefix: the anchor for {where} is gone (upstream changed it): {old[:60]!r}")
    return text.replace(old, new)


def site_js(text: str) -> str:
    """static/site.js as Rooscape serves it: a click swaps a hiscores number's form and leaves a button alone."""
    return _swap(text, BIG, BIG_NEW, "the short number's click")


def site_css(text: str) -> str:
    """static/site.css as Rooscape serves it: upstream's, then the whole-pixel centring."""
    for anchor, where in (("main { flex: 1; width: 100%; max-width: 1000px; margin: 0 auto;", "the page's column"),
                          (".lead { font-size: 16px; max-width: 520px; margin: 12px auto; }", "the lead"),
                          (".cta { display: flex; flex-wrap: wrap; gap: 10px; justify-content: center;", "the button row")):
        _swap(text, anchor, anchor, where)
    return text + CSS


def page(name: str, body: str) -> str:
    """pages/<name>.html as Rooscape serves it: the home lead's two lines are each their own."""
    if name != "home":
        return body
    out, n = LEAD.subn(r'<p class="lead"><span class="line">\1</span><span class="line">\2</span></p>', body)
    if n != 1:
        raise ValueError("rooscape_sitefix: the home page's two-line lead is gone (upstream changed it)")
    return out
