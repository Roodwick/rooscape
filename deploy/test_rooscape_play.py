"""Rooscape: the welcome message of Discord's #play-rooscape channel (deploy/rooscape/play-post.py, play-secret.sh).

One message with the links a new player needs. These hold: every link is the website's, the wiki's or the repository's
and names a page the website serves; no word of AI play; it is posted once, by hand, never to #updates or #game-feed;
--update rewrites that one message in place; the webhook's address is never printed and no cron line posts it.
"""

from __future__ import annotations

import importlib.util
import json
import re
from pathlib import Path

import pytest

HERE = Path(__file__).resolve().parent
ROOSCAPE = HERE / "rooscape"
_spec = importlib.util.spec_from_file_location("play_post", ROOSCAPE / "play-post.py")
post = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(post)

SITE = "https://rooscape.example.net"
HOOK = "https://discord.com/api/webhooks/123456789012345678/" + "a" * 60
WORDS = re.compile(r"\bAIs?\b|\bRL\b|co-?pilot|\bagents?\b|\bMCP\b|ChatGPT|OSRS Academy|upstream", re.IGNORECASE)


@pytest.fixture
def host(tmp_path, monkeypatch):
    """A data folder with a stored webhook, and Discord stood in for: what was asked of it is kept."""
    (tmp_path / "play-webhook").write_text(HOOK + "\n")
    (tmp_path / "monitor.json").write_text(json.dumps({"name": "rooscape.example.net"}))
    asked = []
    state = {"channel": "42"}

    def ask(req):
        asked.append(req)
        return json.dumps({"channel_id": state["channel"], "id": "777"}).encode()

    monkeypatch.setattr(post, "ask", ask)
    return tmp_path, asked, state


def test_every_link_is_the_websites_the_wikis_or_the_repositorys_and_its_page_is_served():
    card = post.card(SITE)
    text = json.dumps(card)
    found = set(re.findall(r"https?://[^\s\")\]]+", text))
    assert set(post.links(SITE).values()) <= found
    allowed = (SITE, "https://wiki.rooscape.example.net", post.REPO)
    assert all(u == a or u.startswith(a + "/") for u in found for a in allowed if u.startswith(a)) and all(u.startswith(allowed) for u in found)
    serve = (HERE.parent / "web" / "serve.py").read_text()
    for name in ("signup", "download", "account", "hiscores", "map"):
        assert post.links(SITE)[name] == f"{SITE}/{name}" and f'"/{name}": "{name}"' in serve, name
    assert (HERE.parent / "web" / "static" / "reel" / "player-poster.jpg").is_file() and card["image"]["url"] == SITE + post.PICTURE
    spec = importlib.util.spec_from_file_location("rooscape_icons", HERE.parent / "web" / "rooscape_icons.py")
    icons = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(icons)
    assert icons.icon(HERE.parent / "server" / "data" / "academy" / "sprites", f"/icon/{post.ICON}.png")
    assert card["thumbnail"]["url"] == f"{SITE}/icon/{post.ICON}.png"


def test_the_message_is_one_embed_within_discords_limits_with_no_mention_and_no_word_of_ai_play():
    card = post.card(SITE)
    body = json.loads(post.embeds.payload(card))
    assert body["allowed_mentions"] == {"parse": []} and "content" not in body and len(body["embeds"]) == 1
    assert len(card["description"]) <= 4096 and len(card["fields"]) <= 25 and "timestamp" not in card
    words = " ".join([card["title"], card["description"], card["footer"]["text"]] + [f["name"] + " " + f["value"] for f in card["fields"]])
    assert not WORDS.search(re.sub(r"\(https?://[^)]+\)", "", words)) and "@" not in words


def test_show_sends_nothing(host, capsys):
    data, asked, _ = host
    assert post.main(["--data", str(data), "--show"]) == 0
    assert asked == [] and not (data / "play-posted.json").exists()
    assert "Welcome to Rooscape" in capsys.readouterr().out


def test_it_is_posted_once_and_update_rewrites_that_message_in_place(host, capsys):
    data, asked, state = host
    assert post.main(["--data", str(data), "--update"]) == 1 and asked == []
    assert post.main(["--data", str(data)]) == 0
    assert [r.get_method() for r in asked] == ["GET", "POST"] and asked[1].full_url == HOOK + "?wait=true"
    assert json.loads((data / "play-posted.json").read_text())["message"] == "777"
    assert post.main(["--data", str(data)]) == 1 and len(asked) == 2
    assert post.main(["--data", str(data), "--update"]) == 0
    assert asked[3].get_method() == "PATCH" and asked[3].full_url == HOOK + "/messages/777"
    state["channel"] = "43"  # a webhook of another channel cannot rewrite it
    assert post.main(["--data", str(data), "--update"]) == 1 and len(asked) == 5
    out = capsys.readouterr()
    assert HOOK not in out.out + out.err


@pytest.mark.parametrize("channel", [*post.OTHERS, ""])
def test_a_webhook_of_updates_or_the_game_feed_is_refused(host, channel):
    data, asked, state = host
    state["channel"] = channel
    assert post.main(["--data", str(data)]) == 1
    assert [r.get_method() for r in asked] == ["GET"] and not (data / "play-posted.json").exists()


def test_no_webhook_or_no_site_sends_nothing(host):
    data, asked, _ = host
    (data / "play-webhook").unlink()
    assert post.main(["--data", str(data)]) == 1
    (data / "monitor.json").write_text("{}")
    assert post.main(["--data", str(data), "--show"]) == 1 and asked == []


def test_the_address_is_pasted_never_an_argument_and_nothing_posts_by_itself():
    secret = (ROOSCAPE / "play-secret.sh").read_text()
    assert "read -rs hook" in secret and "chmod 600" in secret and "play-webhook" in secret
    for other in ("monitor.json", "updates-webhook", "gamefeed-webhook"):
        assert other in secret, other
    for f in list(ROOSCAPE.glob("*.sh")) + list(ROOSCAPE.glob("*.txt")) + list((HERE / "host").glob("*")):
        if f.is_file() and f.name != "play-secret.sh":
            assert "play-post" not in f.read_text(errors="replace"), f.name


def test_the_rules_message_holds_the_five_rules_word_for_word_with_no_link_mention_or_word_of_ai_play():
    card = post.rules_card(SITE)
    assert card["title"] == "Rooscape rules" and card["color"] == post.embeds.GOLD and "timestamp" not in card
    assert [re.sub(r"^\*\*\d\.\*\* ", "", line) for line in card["description"].split("\n")[2:]] == list(post.RULES)
    assert len(post.RULES) == 5 and "Do not exploit bugs." in post.RULES
    assert card["thumbnail"]["url"] == f"{SITE}/icon/item/{post.RULES_ITEM}.png"
    assert (HERE.parent / "server" / "data" / "academy" / "sprites" / "item" / f"{post.RULES_ITEM}.png").is_file()
    words = " ".join([card["title"], card["description"], card["footer"]["text"]])
    assert not WORDS.search(words) and "@" not in words and "http" not in words


def test_the_rules_are_posted_once_beside_the_welcome_message_and_each_updates_only_itself(host, capsys):
    data, asked, state = host
    assert post.main(["--data", str(data), "--rules", "--show"]) == 0 and asked == []
    assert "Rooscape rules" in capsys.readouterr().out
    assert post.main(["--data", str(data), "--rules", "--update"]) == 1 and asked == []
    assert post.main(["--data", str(data)]) == 0  # the welcome message, as id 777
    assert post.main(["--data", str(data), "--rules"]) == 0
    seen = json.loads((data / "play-posted.json").read_text())
    assert seen["message"] == "777" and seen["rules"]["message"] == "777" and seen["rules"]["channel"] == "42"
    assert "Rooscape rules" in json.loads(asked[3].data)["embeds"][0]["title"]
    assert post.main(["--data", str(data), "--rules"]) == 1 and len(asked) == 4
    assert post.main(["--data", str(data), "--rules", "--update"]) == 0 and asked[5].get_method() == "PATCH"
    assert post.main(["--data", str(data), "--update"]) == 0
    assert "Welcome to Rooscape" in json.loads(asked[7].data)["embeds"][0]["title"]
    seen = json.loads((data / "play-posted.json").read_text())
    assert "updated" in seen and "updated" in seen["rules"] and seen["rules"]["posted"]
    out = capsys.readouterr()
    assert HOOK not in out.out + out.err + (data / "play-posted.json").read_text()
