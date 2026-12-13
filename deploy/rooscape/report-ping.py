#!/usr/bin/env python3
"""Rooscape: a Discord message for each new player bug report or feature request.

Run on toddserver as rooscape every five minutes from its crontab:

    python3 /home/rooscape/rooscape-src/deploy/rooscape/report-ping.py

Reports stay on the host (no reports_s3): each is a zip in the world's outbox, <data_dir>/<world>/data/reports/, or,
once staff mark it handled on the staff portal's Player reports tab, in data/reports-handled/. This looks at both,
remembers in --seen which it has told about, and posts each new one (its kind, its player and the start of its text)
to the Discord webhook the host's monitor uses (<data_dir>/monitor.json alerts.discord_webhook, else secrets.env
ALERT_DISCORD_WEBHOOK; never printed). The first run only remembers what is there. A post that fails is tried again
next run. It reads the zips and writes only --seen; it changes no report.
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import re
import sys
import time
import urllib.request
import zipfile
from pathlib import Path

ID = re.compile(r"[A-Za-z0-9_-]{1,80}")
PER_RUN = 5  # messages a run at most; past that one line says how many more
TEXT = 300  # characters of a report's text in its message
NAME = re.compile(r"[a-z0-9_ ]{1,12}")  # a player's name as the world keeps one
# Discord's markdown, quotes, masked links, mentions and timestamps: each is shown as itself, never acted on
MARKDOWN = re.compile(r"([\\`*_~|>#\[\]()<:@-])")
SUPPRESS_EMBEDS = 4  # no link a player wrote turns into a preview (plain messages; an embed's text makes no preview)
_spec = importlib.util.spec_from_file_location("alert_embeds", Path(__file__).resolve().parent / "alert_embeds.py")
embeds = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(embeds)  # Rooscape's Discord embeds (packages/rooscape-alert-embeds)


def plain(text: str) -> str:
    """A player's words as Discord shows them: one line, no control or invisible characters, every markdown sign escaped."""
    text = "".join(c if c.isprintable() else " " for c in text)
    text = re.sub(r"[\u200b-\u200f\u202a-\u202e\u2060-\u2069\ufeff]", "", text)
    return MARKDOWN.sub(r"\\\1", " ".join(text.split()))


def webhook(data: Path) -> str:
    try:
        hook = (json.loads((data / "monitor.json").read_text()).get("alerts") or {}).get("discord_webhook") or ""
    except (OSError, ValueError):
        hook = ""
    if not hook:
        try:
            hook = next((l.split("=", 1)[1].strip() for l in (data / "secrets.env").read_text().splitlines() if l.startswith("ALERT_DISCORD_WEBHOOK=")), "")
        except OSError:
            pass
    return hook


def send(hook: str, text: str, card: dict | None = None) -> None:
    """The message: as an embed (card) to a Discord webhook, else the plain text."""
    if card and embeds.is_discord(hook):
        body = embeds.payload(card)
    else:
        body = json.dumps({"content": text[:1900], "allowed_mentions": {"parse": []}, "flags": SUPPRESS_EMBEDS}).encode()
    req = urllib.request.Request(hook, body, {"Content-Type": "application/json", "User-Agent": "rs-monitor"})  # Discord refuses urllib's own
    urllib.request.urlopen(req, timeout=15)


def reports(world: Path) -> dict[str, Path]:
    """Every report zip of the world, waiting or handled, by id (never a part being written or Beta's test results)."""
    out = {}
    for d in (world / "data" / "reports", world / "data" / "reports-handled"):
        for f in sorted(d.glob("*.zip")) if d.is_dir() else []:
            i = f.name[:-4]
            if ID.fullmatch(i) and not i.startswith("test-"):
                out[i] = f
    return out


def read(f: Path) -> tuple[bool, str, str]:
    """A report's kind (feature or not), its player as shown and the start of its text, every part already made plain."""
    try:
        with zipfile.ZipFile(f) as z:
            r = json.loads(z.read("report.json"))
    except (OSError, ValueError, KeyError, zipfile.BadZipFile):
        r = {}
    who = str(r.get("player") or "")
    who = who if NAME.fullmatch(who) else "the login screen" if not who else "a player"
    text = " ".join(str(r.get("text") or "").split())
    return r.get("kind") == "feature", plain(who), plain(text if len(text) <= TEXT else text[:TEXT] + "...")


def summary(f: Path, site: str) -> str:
    feature, who, text = read(f)
    return f"**{'Feature request' if feature else 'Bug report'}** from {who}:\n> {text}\nRead it: {site}/admin (Player reports)"


def card(f: Path, site: str) -> dict:
    """The report as an embed: its kind, the player's words (made plain: no markdown, link or mention works) and where to read it."""
    feature, who, text = read(f)
    title = "💡 New feature request" if feature else "🐛 New bug report"
    return embeds.embed(title, embeds.GOLD if feature else embeds.PURPLE, site, f"> {text or '(no text)'}",
                        [("From", who, False), ("Read it", f"[Player reports]({site}/admin) tab of the staff page (works from home)", False)],
                        "feature" if feature else "bug", "Rooscape player reports · the player's words are shown exactly as typed")


def more_card(n: int, site: str) -> dict:
    return embeds.embed(f"📬 {n} more player reports", embeds.BLUE, site,
                        f"Too many at once to post one by one. Read them on the [Player reports]({site}/admin) tab of the staff page (from home).",
                        picture="bug", footer="Rooscape player reports")


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--data", default="/home/rooscape/osrs-academy", help="the data_dir (monitor.json, secrets.env, <world>/data/reports)")
    ap.add_argument("--world", default="express")
    ap.add_argument("--seen", default="", help="the ids told about (default <data_dir>/report-ping.json)")
    ap.add_argument("--site", default="https://rooscape.toddhub.net")
    a = ap.parse_args()
    data = Path(a.data).expanduser()
    seen_file = Path(a.seen).expanduser() if a.seen else data / "report-ping.json"
    now = reports(data / a.world)
    try:
        seen = set(json.loads(seen_file.read_text()))
    except (OSError, ValueError):
        seen_file.write_text(json.dumps(sorted(now)))
        print(f"report-ping: first run, {len(now)} reports remembered, none posted")
        return 0
    new = sorted(i for i in now if i not in seen)
    if not new:
        return 0
    hook = webhook(data)
    if not hook:
        print("report-ping: no Discord webhook in monitor.json or secrets.env: not posted")
        return 1
    told = []
    try:
        for i in new[:PER_RUN]:
            send(hook, summary(now[i], a.site.rstrip("/")), card(now[i], a.site.rstrip("/")))
            told.append(i)
            time.sleep(1.2)
        if len(new) > PER_RUN:
            send(hook, f"... and {len(new) - PER_RUN} more player reports: {a.site.rstrip('/')}/admin (Player reports)",
                 more_card(len(new) - PER_RUN, a.site.rstrip("/")))
            told += new[PER_RUN:]
    except Exception as e:
        print(f"report-ping: the webhook did not take it: {type(e).__name__}")  # never the address
    # forget ids whose zips are gone, so the file stays small
    seen_file.write_text(json.dumps(sorted((seen | set(told)) & set(now))))
    print(f"report-ping: {len(told)} of {len(new)} new reports posted")
    return 0 if len(told) == len(new) else 1


if __name__ == "__main__":
    sys.exit(main())
