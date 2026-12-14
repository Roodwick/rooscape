"""Rooscape: the site's mails look like the site (web/rooscape_mailstyle.py). This fails when an upstream update drops
serve.py's hook line or the Dockerfile's copy, changes the site's colours the mails copy, or words a mail so that its
link is no longer a line of its own: put it right before installing (packages/rooscape-mailstyle)."""
import re
from pathlib import Path

import rooscape_mailstyle as style
import serve

HERE = Path(__file__).resolve().parent
SITE = "https://rooscape.example"
TOKEN = "T0ken-_abcDEF"


class Smtp:
    sent = []

    def __init__(self, host, port, timeout=None):
        pass

    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False

    def starttls(self, context=None):
        pass

    def login(self, user, password):
        pass

    def send_message(self, m):
        Smtp.sent.append(m)


def mails():
    for kind, (subject, text) in serve.MAILS.items():
        yield kind, subject, text.format(name="Bramble 2", site=SITE, token=TOKEN)


def test_every_mail_goes_as_plain_text_first_and_the_sites_look_second():
    Smtp.sent = []
    mail = serve.Mail({"backend": "smtp", "host": "smtp.example", "port": 587, "from": "no-reply@rooscape.example"}, "u", "p", smtp=Smtp)
    for kind, subject, text in mails():
        mail.send("to@example.org", subject, text)
        m = Smtp.sent[-1]
        assert m.get_content_type() == "multipart/alternative", kind
        plain, dressed = m.get_payload()
        assert plain.get_content_type() == "text/plain" and plain.get_content().strip() == text.strip(), "the words upstream wrote, untouched"
        assert dressed.get_content_type() == "text/html" and "<h1" in dressed.get_content()
        assert m["From"] == "Rooscape <no-reply@rooscape.example>" and m["Subject"] == subject


def test_a_link_on_its_own_line_is_a_button_and_every_word_is_there():
    for kind, subject, text in mails():
        page = style.page(subject, text)
        seen = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", page.split("</head>")[1]))
        for word in re.sub(r"https?://\S+", " ", text).split():
            assert word.replace("'", "&#x27;") in seen or word in seen, (kind, word)
        for url in re.findall(r"https?://\S+", text):
            assert f'href="{url}"' in page, (kind, url)
    reset = style.page(*[(s, t) for k, s, t in mails() if k == "reset"][0])
    confirm = style.page(*[(s, t) for k, s, t in mails() if k == "confirm"][0])
    assert ">Set a new password</a>" in reset and reset.count(f"{SITE}/reset?token={TOKEN}") == 3, "the button, the link to copy and its text"
    assert ">Confirm this email</a>" in confirm


def test_the_look_is_the_sites_own_colours_and_fonts():
    css = (HERE / "static" / "site.css").read_text()
    root = css[css.index(":root"):css.index("}", css.index(":root"))]
    for name, value in (("--bg", style.BG), ("--line", style.LINE), ("--text", style.TEXT), ("--dim", style.DIM), ("--yellow", style.YELLOW), ("--orange", style.ORANGE)):
        assert f"{name}: {value}" in root, f"the site's {name} changed: the mails copy it"
    assert "rgb(80, 84, 96)" in css and style.PANEL == "#50545f", "the stone panel's grey"
    assert "RuneScape, 'Trebuchet MS', Verdana, sans-serif" in css and style.FONT == "RuneScape, 'Trebuchet MS', Verdana, sans-serif"
    assert "url(/font/RuneScape-Plain-12.ttf)" in css and "url(/font/RuneScape-Bold-12.ttf)" in css
    page = style.page("Hello", f"Go here:\n{SITE}/reset?token=t")
    assert f"url({SITE}/font/RuneScape-Plain-12.ttf)" in page and f"url({SITE}/font/RuneScape-Bold-12.ttf)" in page


def test_nothing_from_the_text_goes_in_as_html_and_nothing_else_is_loaded():
    page = style.page('A <b>"subject"</b>', 'Hello <script>alert(1)</script> & "you"\n\nhttps://rooscape.example/reset?token=a"><img src=x>')
    assert "<script>" not in page and "<img" not in page and "<b>" not in page
    assert "&lt;script&gt;alert(1)&lt;/script&gt; &amp; &quot;you&quot;" in page
    for kind, subject, text in mails():
        page = style.page(subject, text)
        loads = set(re.findall(r"""(?:src=["']?|url\()\s*([^"')\s>]+)""", page))
        assert loads == {f"{SITE}/font/RuneScape-Plain-12.ttf", f"{SITE}/font/RuneScape-Bold-12.ttf"}, (kind, loads)
        assert "<img" not in page and "<script" not in page and "<form" not in page, "no picture to track an opening, no script"
        assert set(re.findall(r'href="([^"]+)"', page)) <= {SITE} | set(re.findall(r"https?://\S+", text)), "only the mail's own links and the site"
    assert "url(" not in style.page("Hello", "No link here."), "no site known: no font asked for"
    assert "url(" not in style.page("Hello", "http://plain.example/reset?token=t"), "fonts only over HTTPS"


def test_a_mail_that_cannot_be_dressed_still_goes_plain(monkeypatch):
    Smtp.sent = []
    monkeypatch.setattr(style, "page", lambda subject, text: 1 / 0)
    serve.Mail({"backend": "smtp", "host": "smtp.example", "from": "no-reply@rooscape.example"}, smtp=Smtp).send("to@example.org", "Subject", "Words.")
    assert Smtp.sent[-1].get_content_type() == "text/plain" and Smtp.sent[-1].get_content().strip() == "Words."


def test_serve_dresses_what_it_sends():
    src = (HERE / "serve.py").read_text()
    assert "import rooscape_mailstyle" in src
    assert src.index("m.set_content(text)") < src.index("rooscape_mailstyle.dress(m, subject, text)") < src.index("with self.smtp(self.host")
    assert "COPY web/rooscape_mailstyle.py ./" in (HERE.parent / "deploy" / "docker" / "Dockerfile").read_text()
