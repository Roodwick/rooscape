"""Rooscape: the staff portal's Player reports tab (web/rooscape_reports.py, static/rooscape-reports.js; the world's
side is server platform.live.RooscapePlayerReports). This fails when an upstream update moves an anchor the tab is
put in by, drops serve.py's hook lines or the Dockerfile's copy: put them back before installing
(packages/rooscape-reports)."""
import re
from pathlib import Path

import rooscape_noai
import rooscape_reports
import serve

HERE = Path(__file__).resolve().parent
JS = HERE / "static" / "rooscape-reports.js"


def test_the_admin_page_gets_the_tab_and_its_pane():
    s = rooscape_reports.page("admin", (HERE / "pages" / "admin.html").read_text())
    assert '<button data-tab="playerreports">Player reports</button>' in s
    assert s.count('data-pane="playerreports"') == 1 and 'id="pr-list"' in s
    assert '<script src="/static/rooscape-reports.js" defer></script>' in s
    assert "{{" not in s.split('data-pane="playerreports"')[1].split('data-pane="controls"')[0], "the shell's fill would eat it"
    assert rooscape_reports.page("home", "x") == "x"


def test_site_js_loads_the_tab_with_and_without_ai_play():
    raw = (HERE / "static" / "site.js").read_text()
    for js in (raw, rooscape_noai.site_js(raw)):
        out = rooscape_reports.site_js(js)
        assert "playerreports: () => window.rooscapeReports && window.rooscapeReports(post, world)" in out
        assert "b.dataset.tab === 'playerreports' && !may('bugreports')" in out


def test_serve_passes_the_actions_and_runs_the_hooks():
    for action, fields in rooscape_reports.STAFF.items():
        assert serve.STAFF[action] == fields
        assert action not in serve.STAFF_HOME, "asked of the world the portal shows, which holds the reports"
    src = (HERE / "serve.py").read_text()
    assert "body = rooscape_reports.page(name, body)" in src
    assert "rooscape_reports.site_js(js)" in src


def test_the_image_copies_the_module():
    assert "COPY web/rooscape_reports.py ./" in (HERE.parent / "deploy" / "docker" / "Dockerfile").read_text()


def test_players_words_never_go_in_as_html():
    js = JS.read_text()
    assert "innerHTML" not in js and "insertAdjacentHTML" not in js and "outerHTML" not in js
    for action in rooscape_reports.STAFF:
        assert f"'{action}'" in js


def test_the_world_knows_the_actions():
    kt = (HERE.parent / "server" / "src" / "main" / "platform" / "live" / "RooscapePlayerReports.kt").read_text()
    for action in rooscape_reports.STAFF:
        assert re.search(rf'"{action}" to Staff\.Action\(2,', kt), action
