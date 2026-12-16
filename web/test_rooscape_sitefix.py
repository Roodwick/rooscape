"""Rooscape: the website's emptied button and smeared lines (web/rooscape_sitefix.py). This fails when an upstream
update moves an anchor the mends hang on, drops serve.py's hook lines or the Dockerfile's copy: put them back before
installing (packages/rooscape-sitefix)."""
import re
from pathlib import Path

import pytest

import rooscape_noai
import rooscape_reports
import rooscape_sitefix
import rooscape_twostep

HERE = Path(__file__).resolve().parent


def test_a_click_swaps_only_a_short_number():
    raw = (HERE / "static" / "site.js").read_text()
    for js in (raw, rooscape_noai.site_js(raw)):
        out = rooscape_twostep.site_js(rooscape_reports.site_js(rooscape_sitefix.site_js(js)))
        assert ".closest('.big')" not in out
        assert "const b = e.target.closest && e.target.closest('span.big[data-short]');" in out
    # the number is still made as the handler finds it
    assert '<span class="big" title="${fmt(v)}${unit}" data-short="' in raw


def test_every_big_button_would_have_been_emptied():
    """Why: the pages' stone buttons carry the class the handler looked for, and none has a short form."""
    buttons = [m for p in (HERE / "pages").glob("*.html") for m in re.findall(r'<(?:a|button) class="btn big[^>]*>', p.read_text())]
    assert len(buttons) >= 10 and not any("data-short" in b for b in buttons)


def test_a_moved_anchor_is_seen():
    with pytest.raises(ValueError):
        rooscape_sitefix.site_js("const b = e.target.closest('.short');")
    with pytest.raises(ValueError):
        rooscape_sitefix.site_css("main { margin: 0 }")
    with pytest.raises(ValueError):
        rooscape_sitefix.page("home", '<p class="lead">One line.</p>')


def test_the_css_is_upstreams_then_the_whole_pixel_centring():
    raw = (HERE / "static" / "site.css").read_text()
    out = rooscape_sitefix.site_css(raw)
    assert out.startswith(raw) and out[len(raw):] == rooscape_sitefix.CSS
    assert "round(down, 50%, 1px)" in out and 'body:not([data-page="map"]) main' in out
    # nothing upstream's centres these another way since
    assert raw.count(".hero h1 {") == 2 and "translate:" not in raw


def test_the_home_leads_lines_are_each_their_own_with_and_without_ai_play():
    raw = (HERE / "pages" / "home.html").read_text()
    for body in (raw, rooscape_noai.page("home", raw)):
        out = rooscape_sitefix.page("home", body)
        lead = re.search(r'<p class="lead">.*?</p>', out)[0]
        assert lead.count('<span class="line">') == 2 and "<br>" not in lead
        assert re.sub(r"</?span[^>]*>", "", lead).replace("</p>", "") == re.search(r'<p class="lead">.*?</p>', body)[0].replace("<br>", "").replace("</p>", "")
        assert out.replace(lead, "") == body.replace(re.search(r'<p class="lead">.*?</p>', body)[0], "")
    assert rooscape_sitefix.page("worlds", "x<br>y") == "x<br>y"


def test_serve_and_the_image_carry_it():
    src = (HERE / "serve.py").read_text()
    for hook in ("import rooscape_sitefix", "body = rooscape_sitefix.page(name, body)", "js = rooscape_sitefix.site_js(js)",
                 'if path == "/static/site.css":', "rooscape_sitefix.site_css("):
        assert hook in src, f"web/serve.py lost {hook}"
    assert src.index('if path == "/static/site.css":') < src.index('for prefix, root, age in (("/static/"')
    assert "COPY web/rooscape_sitefix.py ./" in (HERE.parent / "deploy" / "docker" / "Dockerfile").read_text()
