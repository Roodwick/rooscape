"""Rooscape: the staff portal's Player reports tab (/admin).

Players' bug reports and feature requests stay on the host (no reports_s3): the world reads them from its outbox and
answers the staff actions below (server platform.live.RooscapePlayerReports, administrator and owner only). This
module adds the tab to pages/admin.html and its loader to static/site.js as they are served, and names the actions
for serve.py's STAFF, so upstream's files stay untouched apart from serve.py's hook lines. static/rooscape-reports.js
draws the tab. Every edit is found by an anchor; an anchor upstream changed raises, and web/test_rooscape_reports.py
fails before an update installs.
"""

from __future__ import annotations

# the staff actions and the fields each passes on (serve.py STAFF)
STAFF = {"bugreports": ("handled",), "bugreport": ("target",), "bugreport_zip": ("target",), "bugreport_done": ("target", "open")}

TAB = '<button data-tab="log">Audit log</button>'
PANE_BEFORE = '  <div data-pane="controls" hidden>'
PANE = """  <div data-pane="playerreports" hidden>
    <h2>Player reports <span class="dim" id="pr-world"></span></h2>
    <p class="hint">Bug reports and feature requests from the game, newest first. They stay on this server. Open one to see its screenshot and files; Mark handled moves it out of the waiting pile (the world stops taking reports once 100 MB wait there).</p>
    <div class="admin-row">
      <div class="seg" id="pr-filter" role="group" aria-label="Show"><button data-show="open" class="on">Waiting</button><button data-show="all">All, handled too</button></div>
      <div class="seg" id="pr-kind" role="group" aria-label="Kind"><button data-kind="" class="on">Both</button><button data-kind="bug">Bugs</button><button data-kind="feature">Feature requests</button></div>
      <span class="dim" id="pr-count"></span>
    </div>
    <table class="admin-table"><thead><tr><th>When (UTC)</th><th>Kind</th><th>Player</th><th>What they wrote</th><th>Size</th><th></th></tr></thead><tbody id="pr-list"></tbody></table>
    <p class="msg" id="pr-msg" role="status" aria-live="polite"></p>
    <div id="pr-one" hidden>
      <h2 id="pr-title"></h2>
      <p class="row"><button class="btn" type="button" id="pr-zip">Download zip</button> <button class="btn" type="button" id="pr-done"></button> <button class="btn quiet" type="button" id="pr-close">Close</button></p>
      <pre id="pr-text"></pre>
      <div id="pr-screens"></div>
      <div id="pr-files"></div>
    </div>
  </div>
<script src="/static/rooscape-reports.js" defer></script>

"""
# site.js: the tab's loader (window.rooscapeReports, from static/rooscape-reports.js, given the portal's post and world),
# and the tab hidden from a sign-in whose role may not list reports
LOAD = "const LOAD = { moderation: reports,"
LOAD_NEW = "const LOAD = { playerreports: () => window.rooscapeReports && window.rooscapeReports(post, world), moderation: reports,"
HIDE = "b.dataset.tab === 'capacity' && !may('capacity');"
HIDE_NEW = "b.dataset.tab === 'capacity' && !may('capacity') || b.dataset.tab === 'playerreports' && !may('bugreports');"


def _swap(text: str, old: str, new: str, where: str) -> str:
    if text.count(old) != 1:
        raise ValueError(f"rooscape_reports: the anchor for {where} is gone (upstream changed it): {old[:60]!r}")
    return text.replace(old, new)


def page(name: str, body: str) -> str:
    """pages/<name>.html as Rooscape serves it: /admin gets the Player reports tab and pane."""
    if name != "admin":
        return body
    body = _swap(body, TAB, TAB + '<button data-tab="playerreports">Player reports</button>', "the tab")
    return _swap(body, PANE_BEFORE, PANE + PANE_BEFORE, "the pane")


def site_js(text: str) -> str:
    """static/site.js as Rooscape serves it: the portal loads the Player reports tab."""
    return _swap(_swap(text, LOAD, LOAD_NEW, "the tab's loader"), HIDE, HIDE_NEW, "the tab's role check")
