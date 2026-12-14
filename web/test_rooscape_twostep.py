"""Rooscape: two-factor on the Account page (web/rooscape_twostep.py, static/rooscape-twostep.js; the world's side is
server platform.accounts.RooscapeTwoStep). This fails when an upstream update moves an anchor the section or the
sign-in's code is put in by, drops serve.py's hook lines or the Dockerfile's copy: put them back before installing
(packages/rooscape-twostep)."""
import json
from pathlib import Path

import rooscape_noai
import rooscape_reports
import rooscape_twostep
import serve

HERE = Path(__file__).resolve().parent
JS = HERE / "static" / "rooscape-twostep.js"


def test_the_account_page_gets_the_code_box_and_the_section():
    for raw in ((HERE / "pages" / "account.html").read_text(), rooscape_noai.page("account", (HERE / "pages" / "account.html").read_text())):
        s = rooscape_twostep.page("account", raw)
        assert s.count('id="login-code"') == 1 and s.index('id="login-code"') < s.index('type="submit">Log in</button>')
        assert s.count('id="sec-twostep"') == 1 and s.index('id="sec-twostep"') < s.index('id="sec-password"')
        assert s.endswith('<script src="/static/rooscape-twostep.js" defer></script>\n')
        assert "AI" not in rooscape_twostep.SECTION and "OSRS Academy" not in rooscape_twostep.SECTION
    assert rooscape_twostep.page("home", "x") == "x"


def test_site_js_sends_the_code_and_asks_for_it_with_and_without_ai_play():
    raw = (HERE / "static" / "site.js").read_text()
    for js in (raw, rooscape_noai.site_js(raw)):
        out = rooscape_twostep.site_js(rooscape_reports.site_js(js))
        assert "code: login.code ? login.code.value.trim() : ''" in out
        assert out.index("window.rooscapeTwoStep.login(d, login)) return;") < out.index("fail('#login-msg', d)")


def test_serve_passes_the_actions_the_code_and_the_session():
    assert serve.ACTIONS["login"] == ("name", "password", "code")
    for action, fields in rooscape_twostep.ACTIONS.items():
        assert serve.ACTIONS[action] == fields
    src = (HERE / "serve.py").read_text()
    assert "ACTIONS.update(rooscape_twostep.ACTIONS)" in src
    assert "fields = rooscape_twostep.fields(fields, session)" in src
    assert "body = rooscape_twostep.page(name, body)" in src
    assert "rooscape_twostep.site_js(" in src
    assert rooscape_twostep.fields({"name": "a", "password": "p"}, "s" * 80) == {"name": "a", "password": "p", "signed": "s" * 64}
    assert rooscape_twostep.fields({"name": "a"}, "") == {"name": "a"}, "no sign-in: nothing is added"


def test_the_session_goes_to_the_world_beside_the_password(monkeypatch):
    """What the world is sent for a password action of a signed-in visitor: the cookie's session too."""
    sent = {}
    site = object.__new__(serve.Site)
    site.token, site.signup_url = "t", "http://world"
    site.mail = type("M", (), {"on": False})()
    site.accounts = type("L", (), {"allow": lambda self, a: True})()
    site.deliver = lambda mail, *who: None
    def fetch(url, headers, body):
        sent.update(url=url, body=json.loads(body))
        return 200, {"ok": True}
    site.fetch = fetch
    assert site.account("password", {"name": "a", "password": "p", "new_password": "n", "signed": "the page's own"}, "203.0.113.9", "cookie") == (200, {"ok": True})
    assert sent["body"] == {"name": "a", "password": "p", "new_password": "n", "signed": "cookie", "address": "203.0.113.9"}
    site.account("login", {"name": "a", "password": "p", "code": "123456"}, "203.0.113.9", "")
    assert sent["body"] == {"name": "a", "password": "p", "code": "123456", "address": "203.0.113.9"}
    site.account("totp_confirm", {"name": "a", "code": "123456"}, "203.0.113.9", "cookie")
    assert sent["url"].endswith("/api/account/totp_confirm") and sent["body"]["signed"] == "cookie"


def test_the_image_copies_the_module():
    assert "COPY web/rooscape_twostep.py ./" in (HERE.parent / "deploy" / "docker" / "Dockerfile").read_text()


def test_nothing_goes_in_as_html_and_the_world_knows_the_actions():
    js = JS.read_text()
    assert "innerHTML" not in js and "insertAdjacentHTML" not in js and "outerHTML" not in js
    kt = (HERE.parent / "server" / "src" / "main" / "platform" / "accounts" / "RooscapeTwoStep.kt").read_text()
    for action in rooscape_twostep.ACTIONS:
        if action != "login":
            assert f"'{action}'" in js and f'"{action}"' in kt, action
