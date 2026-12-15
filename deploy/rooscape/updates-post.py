#!/usr/bin/env python3
"""Rooscape: the short list of what players may notice after an update, posted to Discord's #updates channel.

    python3 deploy/rooscape/updates-post.py deploy/rooscape/updates/2026-12-15.txt --show   what would be posted, nothing sent
    python3 deploy/rooscape/updates-post.py deploy/rooscape/updates/2026-12-15.txt          posts it, once

Run on toddserver as rooscape, by hand, after the update is installed and only after Toddwick has read and approved
the list (03-DECISIONS.md): nothing posts by itself, no cron line calls this.

The list is a file in deploy/rooscape/updates/, named by its date: one line a change, in plain words, only what a
player may notice in the game, the client or on the website. Lines starting with # and empty lines are not posted.
A line `icon: <name>` picks the embed's picture from the game's own icons as the website serves them enlarged
(web/rooscape_icons.py: a skill or side tab by name, like `icon: combat`, or an item, like `icon: item/4151`); without
one it is the settings spanner.
The rules a list must keep are checked here before anything is sent (check): few lines, each short, one sentence,
no link, no mention, no word of AI play, nothing of the server's insides.

The channel's webhook address is a secret: it is the one line of <data_dir>/updates-webhook (mode 600), put there by
deploy/rooscape/updates-secret.sh, never printed and never in the tree. Before posting, the webhook is asked which
channel it posts to, and anything but #updates (CHANNEL) is refused, so a list can never land in the alerts channel
or the alerts in #updates. A list is posted once: its name and sha256 are kept in <data_dir>/updates-posted.json and a
second run says so and sends nothing (--again posts it anyway). Python's own library only.
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import re
import sys
import time
import urllib.request
from pathlib import Path

CHANNEL = "1582405486366425170"  # Discord's #updates channel (an id, not a secret)
MAX_LINES = 10
MAX_CHARS = 90
NAME = re.compile(r"(\d{4})-(\d\d)-(\d\d)(?:-[a-z0-9]{1,12})?\.txt")
# what a list never says: AI play (03-DECISIONS: the world's bots are bots), upstream's name, the server's insides
WORDS = re.compile(r"\bAIs?\b|\bRL\b|co-?pilot|\bagents?\b|\bMCP\b|\bClaude\b|ChatGPT|language model|OSRS Academy|upstream|\bcommits?\b"
                   r"|\bmerged?\b|docker|container", re.IGNORECASE)
LINK = re.compile(r"https?:|www\.|discord\.gg|\w\.(?:com|net|org|gg|io)\b", re.IGNORECASE)
MARKDOWN = re.compile(r"([\\`*_~|>#\[\]<@])")
ICON = re.compile(r"icon:\s*((?:item|ui)/\d{1,6}|[a-z]{3,20})", re.IGNORECASE)
DEFAULT_ICON = "settings"
MONTHS = "January February March April May June July August September October November December".split()

_spec = importlib.util.spec_from_file_location("alert_embeds", Path(__file__).resolve().parent / "alert_embeds.py")
embeds = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(embeds)  # Rooscape's Discord embeds (packages/rooscape-alert-embeds)


def lines_of(text: str) -> list[str]:
    """The list's lines: no comments, no empty lines, a leading dash or bullet dropped."""
    out = []
    for raw in text.splitlines():
        line = " ".join(raw.split())
        if not line or line.startswith("#") or ICON.fullmatch(line):
            continue
        out.append(re.sub(r"^[-*•]\s+", "", line))
    return out


def icon_of(text: str) -> str:
    """The list's `icon:` line (the last one), else the default."""
    found = [m.group(1).lower() for m in (ICON.fullmatch(" ".join(raw.split())) for raw in text.splitlines()) if m]
    return found[-1] if found else DEFAULT_ICON


def check(lines: list[str]) -> list[str]:
    """What is wrong with a list, as sentences; empty when it may be posted."""
    bad = []
    if not lines:
        bad.append("the list has no line")
    if len(lines) > MAX_LINES:
        bad.append(f"{len(lines)} lines: a list has at most {MAX_LINES} (say only what a player may notice)")
    for n, line in enumerate(lines, 1):
        if len(line) > MAX_CHARS:
            bad.append(f"line {n} has {len(line)} characters: at most {MAX_CHARS}")
        if re.search(r"[.!?;]\s+\S", line):
            bad.append(f"line {n} is more than one sentence")
        if "@" in line or LINK.search(line):
            bad.append(f"line {n} has a link or a mention")
        if WORDS.search(line):
            bad.append(f"line {n} says '{WORDS.search(line).group(0)}', which a list never says")
        if any(not c.isprintable() for c in line):
            bad.append(f"line {n} has a character that cannot be shown")
    return bad


def title_of(name: str) -> str:
    m = NAME.fullmatch(name)
    if not m or not 1 <= int(m.group(2)) <= 12 or not 1 <= int(m.group(3)) <= 31:
        raise ValueError(f"a list is named by its date, like 2026-12-15.txt, not {name}")
    return f"Update: {int(m.group(3))} {MONTHS[int(m.group(2)) - 1]} {m.group(1)}"


def card(name: str, lines: list[str], site: str = "", icon: str = DEFAULT_ICON) -> dict:
    """The message: the date as the title, one bullet a line, every markdown sign shown as itself."""
    body = "\n".join("• " + MARKDOWN.sub(r"\\\1", line) for line in lines)
    e = embeds.embed(title_of(name), embeds.GREEN, site, body)
    if site:
        e["thumbnail"] = {"url": f"{site}/icon/{icon}.png"}
    e.pop("timestamp", None)  # the title is the date; Discord shows when it was posted
    return e


def webhook(data: Path) -> str:
    try:
        return (data / "updates-webhook").read_text().strip()
    except OSError:
        return ""


def ask(req: urllib.request.Request) -> bytes:
    with urllib.request.urlopen(req, timeout=15) as r:
        return r.read()


def channel_of(hook: str) -> str:
    """The channel a Discord webhook posts to, as Discord says."""
    req = urllib.request.Request(hook, headers={"User-Agent": "rs-monitor"})  # Discord refuses urllib's own
    return str(json.loads(ask(req)).get("channel_id") or "")


def site_of(data: Path) -> str:
    try:
        return embeds.site_of(str(json.loads((data / "monitor.json").read_text()).get("name") or ""))
    except (OSError, ValueError):
        return ""


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Post an approved update list to Discord's #updates channel")
    ap.add_argument("list", type=Path, help="deploy/rooscape/updates/<date>.txt")
    ap.add_argument("--data", type=Path, default=Path("/home/rooscape/osrs-academy"), help="the host's data folder")
    ap.add_argument("--show", action="store_true", help="print what would be posted and send nothing")
    ap.add_argument("--again", action="store_true", help="post a list that was posted before")
    a = ap.parse_args(argv)
    try:
        raw = a.list.read_bytes()
        title = title_of(a.list.name)
    except (OSError, ValueError) as e:
        print(f"updates-post: {e}", file=sys.stderr)
        return 1
    lines, icon = lines_of(raw.decode("utf-8", "replace")), icon_of(raw.decode("utf-8", "replace"))
    bad = check(lines)
    if bad:
        print("updates-post: nothing sent:\n  " + "\n  ".join(bad), file=sys.stderr)
        return 1
    print(title + f"  [icon: {icon}]\n" + "\n".join("  - " + l for l in lines))
    if a.show:
        print("updates-post: shown only, nothing sent")
        return 0
    sha = hashlib.sha256(raw).hexdigest()
    seen_file = a.data / "updates-posted.json"
    try:
        seen = json.loads(seen_file.read_text())
    except (OSError, ValueError):
        seen = {}
    if not a.again and (a.list.name in seen or sha in {v.get("sha256") for v in seen.values()}):
        print(f"updates-post: {a.list.name} was posted before: nothing sent (--again posts it anyway)", file=sys.stderr)
        return 1
    hook = webhook(a.data)
    if not embeds.is_discord(hook):
        print("updates-post: no #updates webhook stored (deploy/rooscape/updates-secret.sh stores it): nothing sent", file=sys.stderr)
        return 1
    try:
        where = channel_of(hook)
        if where != CHANNEL:
            print("updates-post: the stored webhook does not post to #updates: nothing sent", file=sys.stderr)
            return 1
        req = urllib.request.Request(hook + "?wait=true", embeds.payload(card(a.list.name, lines, site_of(a.data), icon)),
                                     {"Content-Type": "application/json", "User-Agent": "rs-monitor"})
        ask(req)
    except Exception as e:  # noqa: BLE001 - the address is a secret: say what kind of failure, never the address
        print(f"updates-post: Discord did not take it ({type(e).__name__}{' ' + str(e.code) if hasattr(e, 'code') else ''}): nothing recorded, run again", file=sys.stderr)
        return 1
    seen[a.list.name] = {"sha256": sha, "posted": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "lines": len(lines)}
    tmp = seen_file.with_suffix(".json.new")
    tmp.write_text(json.dumps(seen, indent=1) + "\n")
    tmp.replace(seen_file)
    print(f"updates-post: posted to #updates ({len(lines)} lines)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
