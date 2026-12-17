#!/usr/bin/env python3
"""Rooscape: the welcome message of Discord's #play-rooscape channel, with the links a new player needs, and the rules.

    python3 deploy/rooscape/play-post.py --show     what would be posted, nothing sent
    python3 deploy/rooscape/play-post.py            posts it, once
    python3 deploy/rooscape/play-post.py --update   rewrites that same message in place (after a change of wording here)
    ... --rules                                     the same for the second message, the server's rules (RULES)

Run on toddserver as rooscape, by hand, and only after Toddwick has seen and approved the message: nothing posts by
itself, no cron line calls this. The message is one embed (card): three steps to start playing (create an account,
download the game, log in) and the pages worth knowing (your account, wiki, hiscores, live map, source code), with the
game's own icon as the website serves it enlarged (web/rooscape_icons.py) and the home page's picture. Every link is
made from the website's own address (monitor.json's name), the wiki beside it (wiki.<name>) and REPO: no other address
is ever in it (test_rooscape_play.py holds that, and that every page linked is one the website serves).

The channel's webhook address is a secret: it is the one line of <data_dir>/play-webhook (mode 600), put there by
deploy/rooscape/play-secret.sh, never printed and never in the tree. Before posting, the webhook is asked which channel
it posts to, and #updates or #game-feed (OTHERS) are refused. The channel has ONE such message: where it went is kept
in <data_dir>/play-posted.json (channel and message id, no secret), a second run says so and sends nothing, and
--update edits that message where it is, so the channel never fills with copies. The rules message is kept the same way
under that file's "rules" key. Python's own library only.
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import sys
import time
import urllib.request
from pathlib import Path

OTHERS = {"1582405486366425170": "#updates", "1582429900726345908": "#game-feed"}  # channels this never posts to (ids, not secrets)
REPO = "https://github.com/Roodwick/rooscape"
ICON = "quest"  # /icon/quest.png: the quest tab's star
PICTURE = "/static/reel/player-poster.jpg"  # the home page's picture
RULES = ("Do not doxx people or make threats of violence or harm.",  # Toddwick's words, 2026-12-17
         "Do not exploit bugs.",
         "Do not advertise other servers.",
         "Do not use autoclickers, macros, or bots/automation of any kind.",
         "Do not bypass AFK logout timers.")
RULES_ITEM = 3840  # /icon/item/3840.png: the Holy book
AGENT = {"User-Agent": "rs-monitor"}  # Discord refuses urllib's own

_spec = importlib.util.spec_from_file_location("alert_embeds", Path(__file__).resolve().parent / "alert_embeds.py")
embeds = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(embeds)  # Rooscape's Discord embeds (packages/rooscape-alert-embeds)


def links(site: str) -> dict[str, str]:
    """Every address the message links, by name."""
    return {"signup": f"{site}/signup", "download": f"{site}/download", "account": f"{site}/account", "hiscores": f"{site}/hiscores",
            "map": f"{site}/map", "wiki": "https://wiki." + site.removeprefix("https://"), "repo": REPO}


def card(site: str) -> dict:
    """The message: the steps to start as the description, the pages worth knowing as fields."""
    to = links(site)
    steps = ("RuneScape as it was around 2009: every skill, quest and minigame, free to play with friends.\n\n"
             "**Start playing in three steps**\n"
             f"**1.** [Create your account]({to['signup']}): a name and a password\n"
             f"**2.** [Download the game]({to['download']}): Windows, Mac and Linux\n"
             "**3.** Start Rooscape, choose **Existing User** and log in")
    fields = [("Your account", f"[Characters, password and two-factor]({to['account']})", True),
              ("Wiki", f"[Guides, quests, prices and drop rates]({to['wiki']})", True),
              ("Hiscores", f"[Overall and every skill]({to['hiscores']})", True),
              ("Live map", f"[Who is where, right now]({to['map']})", True),
              ("Source code", f"[Rooscape on GitHub]({to['repo']})", True)]
    e = embeds.embed("Welcome to Rooscape", embeds.GOLD, site, steps, fields, footer="See you in Gielinor")
    e["url"] = site
    e["thumbnail"] = {"url": f"{site}/icon/{ICON}.png"}
    e["image"] = {"url": site + PICTURE}
    e.pop("timestamp", None)  # a standing message, not an event
    return e


def rules_card(site: str) -> dict:
    """The second message: the server's rules, numbered, in the welcome message's style."""
    rules = "Keep Rooscape fair and friendly for everyone.\n\n" + "\n".join(f"**{n}.** {rule}" for n, rule in enumerate(RULES, 1))
    e = embeds.embed("Rooscape rules", embeds.GOLD, site, rules, footer="Thanks for keeping Rooscape fair")
    e["thumbnail"] = {"url": f"{site}/icon/item/{RULES_ITEM}.png"}
    e.pop("timestamp", None)  # a standing message, not an event
    return e


def webhook(data: Path) -> str:
    try:
        return (data / "play-webhook").read_text().strip()
    except OSError:
        return ""


def ask(req: urllib.request.Request) -> bytes:
    with urllib.request.urlopen(req, timeout=15) as r:
        return r.read()


def site_of(data: Path) -> str:
    try:
        return embeds.site_of(str(json.loads((data / "monitor.json").read_text()).get("name") or ""))
    except (OSError, ValueError):
        return ""


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Post the welcome message to Discord's #play-rooscape channel")
    ap.add_argument("--data", type=Path, default=Path("/home/rooscape/osrs-academy"), help="the host's data folder")
    ap.add_argument("--show", action="store_true", help="print what would be posted and send nothing")
    ap.add_argument("--update", action="store_true", help="rewrite the message posted before, in place")
    ap.add_argument("--rules", action="store_true", help="the rules message instead of the welcome message")
    a = ap.parse_args(argv)
    site = site_of(a.data)
    if not site:
        print("play-post: the website's address is not known (monitor.json's name): nothing sent", file=sys.stderr)
        return 1
    e = rules_card(site) if a.rules else card(site)
    what = "rules message" if a.rules else "welcome message"
    if a.show:
        print(json.dumps(e, indent=1))
        print("play-post: shown only, nothing sent")
        return 0
    seen_file = a.data / "play-posted.json"
    try:
        whole = json.loads(seen_file.read_text())
    except (OSError, ValueError):
        whole = {}
    seen = whole.get("rules", {}) if a.rules else whole
    if a.update and not seen.get("message"):
        print("play-post: nothing was posted before, so there is nothing to update: run without --update", file=sys.stderr)
        return 1
    if seen.get("message") and not a.update:
        print(f"play-post: the {what} was posted before: nothing sent (--update rewrites it in place)", file=sys.stderr)
        return 1
    hook = webhook(a.data)
    if not embeds.is_discord(hook):
        print("play-post: no #play-rooscape webhook stored (deploy/rooscape/play-secret.sh stores it): nothing sent", file=sys.stderr)
        return 1
    try:
        where = str(json.loads(ask(urllib.request.Request(hook, headers=AGENT))).get("channel_id") or "")
        if not where or where in OTHERS:
            print(f"play-post: the stored webhook posts to {OTHERS.get(where, 'no channel Discord names')}, not #play-rooscape: nothing sent", file=sys.stderr)
            return 1
        if a.update and where != seen.get("channel"):
            print("play-post: the stored webhook is of another channel than the message posted before: nothing sent", file=sys.stderr)
            return 1
        head = {"Content-Type": "application/json", **AGENT}
        if a.update:
            req = urllib.request.Request(f"{hook}/messages/{int(seen['message'])}", embeds.payload(e), head, method="PATCH")
        else:
            req = urllib.request.Request(hook + "?wait=true", embeds.payload(e), head)
        message = str(json.loads(ask(req)).get("id") or "")
    except Exception as x:  # noqa: BLE001 - the address is a secret: say what kind of failure, never the address
        print(f"play-post: Discord did not take it ({type(x).__name__}{' ' + str(x.code) if hasattr(x, 'code') else ''}): nothing recorded, run again", file=sys.stderr)
        return 1
    if not a.update:
        seen = {"channel": where, "message": message, "posted": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
    else:
        seen["updated"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
    if a.rules:
        whole["rules"] = seen
    else:
        seen = {**whole, **seen}
    tmp = seen_file.with_suffix(".json.new")
    tmp.write_text(json.dumps(whole if a.rules else seen, indent=1) + "\n")
    tmp.replace(seen_file)
    print(f"play-post: the {what} is " + ("rewritten in place" if a.update else "posted to #play-rooscape"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
