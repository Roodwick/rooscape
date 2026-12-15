"""Rooscape: the update lists for Discord's #updates channel (deploy/rooscape/updates-post.py, deploy/rooscape/updates/).

A list is short lines of what a player may notice; it goes to #updates and nowhere else, once, and only when it is run
by hand. These hold that: the rules a list must keep, every list in the tree against them, the channel check before a
post, the once-only record, and that no cron line or other script posts one by itself.
"""

from __future__ import annotations

import importlib.util
import json
import re
from pathlib import Path

import pytest

HERE = Path(__file__).resolve().parent
ROOSCAPE = HERE / "rooscape"
_spec = importlib.util.spec_from_file_location("updates_post", ROOSCAPE / "updates-post.py")
post = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(post)

HOOK = "https://discord.com/api/webhooks/123456789012345678/" + "a" * 60


@pytest.fixture
def host(tmp_path, monkeypatch):
    """A data folder with a stored webhook, a list, and Discord stood in for: what was asked of it is kept."""
    data = tmp_path / "data"
    data.mkdir()
    (data / "updates-webhook").write_text(HOOK + "\n")
    (data / "monitor.json").write_text(json.dumps({"name": "rooscape.example.net"}))
    lst = tmp_path / "2026-12-15.txt"
    lst.write_text("# a comment\nInferno: a Jal-Ak splits into three blobs, not six\n\n- The stone's holder keeps it in hand\n")
    asked = []
    state = {"channel": post.CHANNEL}

    def ask(req):
        asked.append(req)
        return json.dumps({"channel_id": state["channel"]}).encode()

    monkeypatch.setattr(post, "ask", ask)
    return data, lst, asked, state


def test_a_list_is_its_lines_without_comments_or_bullets():
    assert post.lines_of("# no\n\n- one\n* two\n• three\n  four  words \n") == ["one", "two", "three", "four words"]


@pytest.mark.parametrize("line", [
    "x" * (post.MAX_CHARS + 1),
    "Two sentences. Like this",
    "See https://example.org for more",
    "Thanks @everyone",
    "see rooscape.example.com",
    "Your AI plays better",
    "RL bots fight harder",
    "Taken from upstream",
    "The co-pilot is gone",
    "Merged 163 commits",
])
def test_a_line_that_breaks_a_rule_stops_the_list(line):
    assert post.check(["A fine line", line])


def test_a_list_is_short_and_not_empty():
    assert post.check([]) and post.check(["line"] * (post.MAX_LINES + 1))
    assert not post.check(["line"] * post.MAX_LINES)


def test_every_list_in_the_tree_keeps_the_rules_and_is_named_by_its_date():
    lists = sorted((ROOSCAPE / "updates").glob("*"))
    assert lists, "deploy/rooscape/updates/ holds the lists"
    for f in lists:
        post.title_of(f.name)
        assert not post.check(post.lines_of(f.read_text())), f.name


def test_the_message_is_one_embed_of_bullets_with_no_mention_and_no_markdown_acted_on():
    card = post.card("2026-12-15.txt", ["Mining *rocks* <@1>", "Second"])
    assert card["title"] == "Update: 15 December 2026"
    assert card["description"] == "• Mining \\*rocks\\* \\<\\@1\\>\n• Second"
    body = json.loads(post.embeds.payload(card))
    assert body["allowed_mentions"] == {"parse": []} and "content" not in body and len(body["embeds"]) == 1


def test_the_picture_is_the_lists_icon_from_the_websites_enlarged_icons():
    text = "# c\nicon: combat\nFirst\n"
    assert post.lines_of(text) == ["First"] and post.icon_of(text) == "combat"
    assert post.icon_of("First\n") == post.DEFAULT_ICON and post.icon_of("icon: item/4151\nx\n") == "item/4151"
    assert post.card("2026-12-15.txt", ["First"], "https://rooscape.example.net", "combat")["thumbnail"] == {"url": "https://rooscape.example.net/icon/combat.png"}
    assert "thumbnail" not in post.card("2026-12-15.txt", ["First"])
    # every icon a list in the tree names is one the website serves
    spec = importlib.util.spec_from_file_location("rooscape_icons", HERE.parent / "web" / "rooscape_icons.py")
    icons = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(icons)
    sprites = HERE.parent / "server" / "data" / "academy" / "sprites"
    assert icons.icon(sprites, f"/icon/{post.DEFAULT_ICON}.png")
    for f in (ROOSCAPE / "updates").glob("*.txt"):
        assert icons.icon(sprites, f"/icon/{post.icon_of(f.read_text())}.png"), f.name


def test_show_sends_nothing(host, capsys):
    data, lst, asked, _ = host
    assert post.main([str(lst), "--data", str(data), "--show"]) == 0
    assert asked == [] and not (data / "updates-posted.json").exists()
    assert "Jal-Ak" in capsys.readouterr().out


def test_a_list_is_posted_to_updates_once(host, capsys):
    data, lst, asked, _ = host
    assert post.main([str(lst), "--data", str(data)]) == 0
    # first Discord is asked which channel the webhook posts to, then the one message goes
    assert [r.get_method() for r in asked] == ["GET", "POST"]
    body = json.loads(asked[1].data)
    assert body["embeds"][0]["description"].count("•") == 2 and body["allowed_mentions"] == {"parse": []}
    assert json.loads((data / "updates-posted.json").read_text())["2026-12-15.txt"]["lines"] == 2
    # a second run sends nothing, under another name neither; --again does
    assert post.main([str(lst), "--data", str(data)]) == 1 and len(asked) == 2
    twin = lst.with_name("2026-12-16.txt")
    twin.write_bytes(lst.read_bytes())
    assert post.main([str(twin), "--data", str(data)]) == 1 and len(asked) == 2
    assert post.main([str(lst), "--data", str(data), "--again"]) == 0 and len(asked) == 4
    out = capsys.readouterr()
    assert HOOK not in out.out + out.err


def test_a_webhook_of_another_channel_is_refused(host, capsys):
    data, lst, asked, state = host
    state["channel"] = "1"
    assert post.main([str(lst), "--data", str(data)]) == 1
    assert [r.get_method() for r in asked] == ["GET"] and not (data / "updates-posted.json").exists()


def test_no_webhook_or_a_bad_list_sends_nothing(host):
    data, lst, asked, _ = host
    lst.write_text("Two sentences. Here\n")
    assert post.main([str(lst), "--data", str(data)]) == 1
    lst.write_text("Fine\n")
    (data / "updates-webhook").unlink()
    assert post.main([str(lst), "--data", str(data)]) == 1
    (data / "updates-webhook").write_text("http://127.0.0.1:9/hook\n")
    assert post.main([str(lst), "--data", str(data)]) == 1
    assert asked == []


def test_a_failed_post_is_not_recorded_and_the_address_is_never_printed(host, monkeypatch, capsys):
    data, lst, _, _ = host

    def down(req):
        raise OSError(f"cannot reach {req.full_url}")

    monkeypatch.setattr(post, "ask", down)
    assert post.main([str(lst), "--data", str(data)]) == 1
    out = capsys.readouterr()
    assert not (data / "updates-posted.json").exists() and HOOK not in out.out + out.err and "a" * 20 not in out.out + out.err


def test_nothing_posts_a_list_by_itself_and_no_address_is_in_the_tree():
    # only a person runs updates-post.py: no cron line, script or compose file names it
    for f in [HERE / "stack.sh", *ROOSCAPE.glob("*.sh"), *ROOSCAPE.glob("*.py"), *(HERE / "host").glob("*")]:
        if f.name in ("updates-post.py", "updates-secret.sh") or not f.is_file():
            continue
        assert "updates-post" not in f.read_text(errors="replace"), f.name
    for f in (ROOSCAPE / "updates-post.py", ROOSCAPE / "updates-secret.sh", *(ROOSCAPE / "updates").glob("*")):
        assert not re.search(r"api/webhooks/\d{5,}/\w{20,}", f.read_text()), f.name
    assert post.CHANNEL == "1582405486366425170"
