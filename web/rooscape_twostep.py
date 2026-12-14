"""Rooscape: two-factor on the Account page (/account).

Any player turns two-factor on here (an authenticator app's code; the world's platform.accounts.RooscapeTwoStep
answers totp_status, totp_begin, totp_confirm and totp_off, and asks the page's own sign-in for the code once it is
on). This module names those actions for serve.py's ACTIONS, sends the sign-in's session with every account action
(as `signed`: the world wants it beside the password of a login that has two-factor on), and adds the section and the sign-in's
code box to pages/account.html and the code's step to static/site.js as they are served, so upstream's files stay
untouched apart from serve.py's hook lines. static/rooscape-twostep.js draws the section. Every edit is found by an
anchor; an anchor upstream changed raises, and web/test_rooscape_twostep.py fails before an update installs.
"""

from __future__ import annotations

# the Account actions and the fields each passes on (serve.py ACTIONS); the sign-in gains its code
ACTIONS = {"login": ("name", "password", "code"), "totp_status": ("name",), "totp_begin": ("name", "password"),
           "totp_confirm": ("name", "code"), "totp_off": ("name", "password", "code")}


def fields(fields: dict, session: str) -> dict:
    """An account action's fields with the sign-in's session (the cookie's, never the page's) as `signed`, whatever the
    action. Not as `session`: that is upstream's word for the actions a session stands in for the password in, and
    the world reads `signed` only beside a password or for two-factor's own actions."""
    fields.pop("signed", None)
    if session:
        fields["signed"] = session[:64]
    return fields


LOGIN_BEFORE = '    <button class="btn big primary" type="submit">Log in</button>'
LOGIN_CODE = """    <div id="login-code-row" hidden>
      <label for="login-code">Authenticator code</label>
      <input id="login-code" name="code" maxlength="11" inputmode="numeric" autocomplete="one-time-code" autocapitalize="none" autocorrect="off" spellcheck="false" aria-describedby="login-code-hint">
      <p class="hint" id="login-code-hint">The 6 digits your authenticator app shows now. Lost your phone? Type one of your recovery codes.</p>
    </div>
"""
SECTION_BEFORE = '    <details class="sec" id="sec-password" name="account">'
SECTION = """    <details class="sec" name="account" id="sec-twostep">
      <summary><h2>Two-factor</h2><span class="state" id="ts-sum"></span></summary>
      <p class="hint">A second lock on your login: a 6-digit code from an authenticator app on your phone. The game asks for it the first time you log in on a computer, and this page asks each time you sign in. With it on, a stolen password alone opens nothing. Staff must have it on.</p>
      <p id="ts-state"></p>
      <form id="ts-begin" class="account-form" novalidate hidden>
        <label for="ts-begin-password">Your password</label>
        <input id="ts-begin-password" name="password" type="password" maxlength="{{password.max}}" autocomplete="current-password" required>
        <p class="row"><button class="btn primary" type="submit">Turn two-factor on</button></p>
      </form>
      <div id="ts-setup" hidden>
        <h2>1. Add Rooscape to your authenticator app</h2>
        <p>Any authenticator app works (Aegis, 2FAS, Google Authenticator, Microsoft Authenticator). Scan this with the app:</p>
        <p id="ts-qr" class="ts-qr"></p>
        <p>No camera? On this device, <a id="ts-uri">open it in your app</a>, or choose "enter a setup key" in the app and type this key (time-based, 6 digits):</p>
        <p class="sum"><code id="ts-secret"></code> <button type="button" class="copy" data-copy-from="ts-secret">Copy</button></p>
        <p class="hint">The key is shown this once and never again.</p>
        <form id="ts-confirm" class="account-form" novalidate>
          <h2>2. Type the code the app shows</h2>
          <label for="ts-confirm-code">Six digits</label>
          <input id="ts-confirm-code" name="code" maxlength="6" inputmode="numeric" autocomplete="one-time-code" required>
          <p class="row"><button class="btn primary" type="submit">Turn it on</button></p>
        </form>
      </div>
      <div id="ts-recovery" hidden>
        <h2 tabindex="-1">Two-factor is on. Keep these recovery codes</h2>
        <p>Each works once in place of a code if you lose your phone. They are shown this once: write them down or save them somewhere safe.</p>
        <pre id="ts-codes"></pre>
        <p class="row"><button type="button" class="copy" data-copy-from="ts-codes">Copy</button></p>
        <p class="hint">Every remembered computer was signed out of the game: each asks for a code the next time you log in on it, once.</p>
      </div>
      <details class="act" id="ts-off-box" hidden>
        <summary>Turn two-factor off</summary>
        <form id="ts-off" class="account-form" novalidate>
          <label for="ts-off-password">Your password</label>
          <input id="ts-off-password" name="password" type="password" maxlength="{{password.max}}" autocomplete="current-password" required>
          <label for="ts-off-code">A code from your app, or a recovery code</label>
          <input id="ts-off-code" name="code" maxlength="11" autocomplete="one-time-code" autocapitalize="none" spellcheck="false" required>
          <p class="row"><button class="btn primary" type="submit">Turn two-factor off</button></p>
        </form>
      </details>
      <p class="msg" id="ts-msg" role="status" aria-live="polite"></p>
    </details>
"""
SCRIPT = '<script src="/static/rooscape-twostep.js" defer></script>\n'

# site.js: the Account page's sign-in sends its code, and an answer that asks for one shows the box
SEND = "act('login', { name: login.name.value.trim(), password: login.password.value }));"
SEND_NEW = "act('login', { name: login.name.value.trim(), password: login.password.value, code: login.code ? login.code.value.trim() : '' }));"
ASK = "if (!d.ok) { fail('#login-msg', d); if (d.error === 'login') login.password.select(); return; }"
ASK_NEW = "if (!d.ok && window.rooscapeTwoStep && window.rooscapeTwoStep.login(d, login)) return;\n        " + ASK


def _swap(text: str, old: str, new: str, where: str) -> str:
    if text.count(old) != 1:
        raise ValueError(f"rooscape_twostep: the anchor for {where} is gone (upstream changed it): {old[:60]!r}")
    return text.replace(old, new)


def page(name: str, body: str) -> str:
    """pages/<name>.html as Rooscape serves it: /account gets the sign-in's code box and the Two-factor section."""
    if name != "account":
        return body
    body = _swap(body, LOGIN_BEFORE, LOGIN_CODE + LOGIN_BEFORE, "the sign-in's code box")
    return _swap(body, SECTION_BEFORE, SECTION + SECTION_BEFORE, "the Two-factor section") + SCRIPT


def site_js(text: str) -> str:
    """static/site.js as Rooscape serves it: the Account page's sign-in gives its code."""
    return _swap(_swap(text, SEND, SEND_NEW, "the sign-in's code"), ASK, ASK_NEW, "the sign-in's ask")
