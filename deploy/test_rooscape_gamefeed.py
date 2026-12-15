"""Rooscape: Discord's #game-feed (deploy/rooscape/gamefeed.py; the world's side is platform/live/RooscapeGameFeed.kt).

The rules (which levels, totals, experience, quests, deaths and drops are told), the lists of drops.txt against the
game's own items, the reading of the world's file (each line once, through its rename, never a flood, a failed post
tried again), the secret's handling, and the three marked lines an upstream update must not lose."""
import fnmatch
import importlib.util
import json
import os
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "deploy/rooscape/gamefeed.py"
SECRET = ROOT / "deploy/rooscape/gamefeed-secret.sh"
LINE = ("* * * * * flock -n /home/rooscape/osrs-academy/gamefeed.lock /usr/bin/python3 /home/rooscape/rooscape-src/deploy/rooscape/gamefeed.py run"
        " >> /home/rooscape/osrs-academy/gamefeed.log 2>&1")
HOOK = "https://discord.com/api/webhooks/123456789012345678/" + "a" * 60
SITE = "https://rooscape.example"
NOW = 1_800_000_000


def load():
    spec = importlib.util.spec_from_file_location("gamefeed", SCRIPT)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    m.time.sleep = lambda s: None
    return m


def ev(kind, t=NOW, **more):
    return {"t": t * 1000, "kind": kind, "player": "iron_bob", "rights": 0, **more}


def titles(m, e):
    return [c["title"] for c in m.cards(e, SITE, m.load_drops())]


# ---- the rules ----

def test_every_fifth_level_and_the_tops_are_told():
    m = load()
    assert [n for n in range(1, 121) if m.level_mark(n - 1, n)] == list(range(5, 100, 5)) + [99, 120]
    assert m.level_mark(1, 12) == 10  # a quest's reward over several levels: the highest passed, once
    assert titles(m, ev("level", skill="Woodcutting", **{"from": 49}, level=50, total=734, totalFrom=733, combat=61)) == ["Iron Bob reached level 50 Woodcutting"]
    assert titles(m, ev("level", skill="Woodcutting", **{"from": 50}, level=51, total=735, totalFrom=734, combat=61)) == []
    c = m.cards(ev("level", skill="Runecrafting", **{"from": 98}, level=99, total=1750, totalFrom=1749, combat=100), SITE, [])
    assert c[0]["title"] == "🎉 Iron Bob reached level 99 Runecrafting!" and c[0]["thumbnail"]["url"] == SITE + "/icon/runecraft.png"
    assert c[1]["title"] == "Iron Bob reached total level 1,750"
    assert titles(m, ev("level", skill="Attack", **{"from": 98}, level=99, total=2376, totalFrom=2375, combat=126, maxed=True))[1] == "🏆 Iron Bob has reached level 99 in every skill!"


def test_total_level_marks():
    m = load()
    told = [n for n in range(1, m.TOTAL_MAX + 1) if m.total_mark(n - 1, n)]
    assert told[:15] == list(range(100, 1501, 100)) and told[15:18] == [1550, 1600, 1650] and told[-1] == m.TOTAL_MAX == 2496


def test_experience_marks():
    m = load()
    assert titles(m, ev("xp", skill="Fishing", **{"from": 24_999_999}, xp=25_000_001)) == ["Iron Bob reached 25M Fishing experience"]
    assert titles(m, ev("xp", skill="Fishing", **{"from": 12_999_999}, xp=13_000_001)) == []
    assert titles(m, ev("xp", skill="Fishing", **{"from": 199_999_999}, xp=200_000_000)) == ["Iron Bob reached 200M Fishing experience"]
    assert titles(m, ev("totalxp", **{"from": 9_999_999}, xp=10_000_001)) == ["Iron Bob reached 10M total experience"]
    assert titles(m, ev("totalxp", **{"from": 999_999_999}, xp=1_000_000_001)) == ["Iron Bob reached 1B total experience"]
    assert titles(m, ev("totalxp", **{"from": 1_499_999_999}, xp=1_500_000_001)) == ["Iron Bob reached 1.5B total experience"]
    assert titles(m, ev("totalxp", **{"from": 11_999_999}, xp=12_000_001)) == []


def test_a_quest_tells_its_points_and_the_last_one_twice():
    m = load()
    c = m.cards(ev("quest", quest="Dragon Slayer", points=2, qp=34, qpMax=300, done=21, quests=150, all=False), SITE, [])
    assert [x["title"] for x in c] == ["Iron Bob completed Dragon Slayer"]
    assert c[0]["description"] == "Quest points: 34 of 300 (+2)\nQuests done: 21 of 150" and c[0]["thumbnail"]["url"] == SITE + "/icon/quest.png"
    c = m.cards(ev("quest", quest="While Guthix Sleeps", points=5, qp=300, qpMax=300, done=150, quests=150, all=True), SITE, [])
    assert c[1]["title"] == "🏆 Iron Bob has completed every quest!" and c[1]["thumbnail"]["url"].endswith("/icon/item/9813.png")


def test_a_death_names_its_killer_and_a_safe_one_is_not_told():
    m = load()
    c = m.cards(ev("death", by={"kind": "npc", "name": "Hill Giant", "combat": 28}, safe=False, combat=61, total=734), SITE, [])
    assert c[0]["title"] == "💀 Iron Bob died" and c[0]["description"].startswith("Killed by **Hill Giant** (level 28).")
    assert "Killed by **Pk Master** (level 90)." in m.cards(ev("death", by={"kind": "player", "name": "pk_master", "combat": 90}, safe=False), SITE, [])[0]["description"]
    assert "Nobody dealt the last blow" in m.cards(ev("death", by=None, safe=False), SITE, [])[0]["description"]
    assert m.cards(ev("death", by={"kind": "npc", "name": "Barricade"}, safe=True), SITE, []) == []


def test_only_listed_drops_are_told():
    m = load()
    c = m.cards(ev("drop", item=4151, name="Abyssal whip", amount=1, **{"from": "Abyssal demon"}), SITE, m.load_drops())
    assert c[0]["title"] == "⭐ Iron Bob received Abyssal whip" and c[0]["description"] == "Dropped by **Abyssal demon**."
    assert c[0]["thumbnail"]["url"] == SITE + "/icon/item/4151.png" and c[0]["color"] == m.embeds.GOLD
    assert titles(m, ev("drop", item=4101, name="Mystic robe top", amount=1, **{"from": "Gargoyle"})) == ["Iron Bob received Mystic robe top"]
    assert titles(m, ev("drop", item=4708, name="Ahrim's hood", amount=1, **{"from": None}, first=True)) == ["⭐ Iron Bob received Ahrim's hood"]
    for junk in ("Bones", "Coins", "Rune platebody", "Sardine", "Clue scroll", "Dragon bones", "Half a meat pie", "null", ""):
        assert titles(m, ev("drop", item=1, name=junk, amount=30, **{"from": "Goblin"})) == [], junk
    # a tier taken off POST_TIERS is not told
    m.POST_TIERS = ("jackpot",)
    assert titles(m, ev("drop", item=4101, name="Mystic robe top", amount=1)) == []


def test_a_drop_says_where_it_came_from_and_its_chance():
    m = load()

    def text(**more):
        return m.cards(ev("drop", item=4151, name="Abyssal whip", amount=1, **more), SITE, m.load_drops())[0].get("description", "")
    assert text(**{"from": "Abyssal demon"}, odds=512.0, per="kill") == "Dropped by **Abyssal demon**.\nDrop chance: 1 in 512."
    assert text(**{"from": "Bloodveld"}, odds=16384.2, per="kill", first=True) == "Dropped by **Bloodveld**.\nDrop chance: 1 in 16,384.\nNew in their collection log."
    assert text(sources=["Barrows Chests"], odds=350.2, per="chest", brothers=6) == "From a Barrows chest.\nChance: 1 in 350 per chest for this piece (6 of 6 brothers killed)."
    assert text(sources=["Hard Treasure Trails"], odds=180, per="casket") == "From a hard clue casket.\nChance: 1 in 180 per casket."
    assert text(sources=["The Fight Caves"]) == "For defeating TzTok-Jad in the Fight Caves."
    assert text(sources=["Slayer", "Nex"]) == "From **Nex**."
    assert text(sources=["Slayer"]) == "" and text() == "" and text(odds=None) == ""
    assert text(**{"from": "Rat"}, odds=3.25) == "Dropped by **Rat**.\nDrop chance: 1 in 3.2." or text(**{"from": "Rat"}, odds=3.25) == "Dropped by **Rat**.\nDrop chance: 1 in 3.3."
    for odd in (1.0, 0, -4, "x", float("inf"), [1]):  # nothing the world should send, and nothing shown for it
        assert "chance" not in text(odds=odd).lower(), odd
    # every category of the collection log that is a place has its sentence
    log = json.loads((ROOT / "server/data/academy/collection_log.json").read_text())
    for c in log["categories"]:
        if c["tab"] != "Bosses" and c["name"] not in m.QUIET_SOURCES:
            assert c["name"] in m.SOURCES, c["name"]
    assert "Barrows Chests" in m.SOURCES


def test_every_line_of_the_lists_names_an_item_of_the_game():
    m = load()
    names = {" ".join(str(x.get("name", "")).lower().split()) for x in json.loads((ROOT / "server/data/configs/item_configs.json").read_text())}
    drops = m.load_drops()
    assert {t for t, _ in drops} == {"jackpot", "notable"} and len(drops) > 150
    for tier, pat in drops:
        assert any(fnmatch.fnmatchcase(n, pat) for n in names), f"[{tier}] {pat}: no such item in the game"
    # what the game itself calls rare (item_configs rare_item) and can be worn or wielded whole is on a list
    for must in ("abyssal whip", "armadyl hilt", "elysian sigil", "dragon claws", "torva platebody", "dharok's greataxe", "draconic visage", "berserker ring"):
        assert m.tier_of(must, drops) == "jackpot", must


def test_a_card_has_the_time_it_happened_in_its_footer_and_shows_names_plainly():
    m = load()
    c = m.cards({**ev("death", by={"kind": "npc", "name": "[x](http://e.example) @everyone"}, safe=False), "player": "<@1>"}, SITE, [])[0]
    assert c["timestamp"] == "2027-01-15T08:00:00Z" and c["footer"]["text"] == "Rooscape game feed"
    assert c["title"] == "💀 A player died" and "\\[x\\]\\(http\\://e.example\\) \\@everyone" in c["description"]
    assert json.loads(m.embeds.payload(c))["allowed_mentions"] == {"parse": []}


def test_the_feed_says_nothing_of_ai_play():
    text = SCRIPT.read_text() + (ROOT / "deploy/rooscape/gamefeed/drops.txt").read_text()
    assert not re.search(r"\bAIs?\b|\bRL\b|co-?pilot|\bagents?\b|Claude|OSRS Academy", text)


# ---- reading the world's file ----

def setup(tmp_path, m, monkeypatch, sent, fail=None):
    data = tmp_path / "osrs-academy"
    live = data / "express/data/logs/live"
    live.mkdir(parents=True)
    (data / "gamefeed-webhook").write_text(HOOK + "\n")
    monkeypatch.setattr(m, "channel_of", lambda hook: m.CHANNEL)

    def post(hook, batch):
        assert hook == HOOK and 0 < len(batch) <= 10
        if fail and fail[0]:
            return False
        sent.append([c["title"] for c in batch])
        return True
    monkeypatch.setattr(m, "post", post)
    return data, live / "gamefeed.jsonl"


def write(feed, *events):
    with feed.open("a") as f:
        for e in events:
            f.write(json.dumps(e) + "\n")


def whip(n=0, t=NOW):
    return ev("drop", t=t, item=4151, name="Abyssal whip", amount=1 + n, **{"from": "Abyssal demon"})


def test_each_line_is_posted_once_and_the_first_run_posts_nothing(tmp_path, monkeypatch, capsys):
    m, sent = load(), []
    data, feed = setup(tmp_path, m, monkeypatch, sent)
    assert m.once(data, "express", SITE, {}, NOW) == 0  # no file yet
    write(feed, whip())
    assert m.once(data, "express", SITE, {}, NOW) == 0 and sent == []  # the first run starts at the end
    write(feed, whip(), ev("drop", item=526, name="Bones", amount=1), ev("level", skill="Attack", **{"from": 4}, level=5, total=40, totalFrom=39, combat=4))
    with feed.open("a") as f:
        f.write('{"t": 1, "kind": "dro')  # a line the world is still writing
    assert m.once(data, "express", SITE, {}, NOW) == 2
    assert sent == [["⭐ Iron Bob received Abyssal whip", "Iron Bob reached level 5 Attack"]]
    assert m.once(data, "express", SITE, {}, NOW) == 0 and len(sent) == 1
    assert HOOK not in capsys.readouterr().out


def test_a_failed_post_is_tried_again(tmp_path, monkeypatch):
    m, sent, fail = load(), [], [True]
    data, feed = setup(tmp_path, m, monkeypatch, sent, fail)
    write(feed, whip())
    m.once(data, "express", SITE, {}, NOW)
    write(feed, whip(1))
    assert m.once(data, "express", SITE, {}, NOW) == -1 and sent == []
    fail[0] = False
    assert m.once(data, "express", SITE, {}, NOW) == 1 and sent == [["⭐ Iron Bob received 2 x Abyssal whip"]]


def test_old_lines_and_piles_are_passed_over(tmp_path, monkeypatch):
    m, sent = load(), []
    data, feed = setup(tmp_path, m, monkeypatch, sent)
    write(feed, whip())
    m.once(data, "express", SITE, {}, NOW)
    write(feed, whip(t=NOW - m.MAX_AGE_S - 5))  # the job was off: not told late
    assert m.once(data, "express", SITE, {}, NOW) == 0 and sent == []
    write(feed, *[whip(i) for i in range(m.MAX_PER_READ + 7)])
    assert m.once(data, "express", SITE, {}, NOW) == m.MAX_PER_READ
    assert [len(b) for b in sent] == [10, 10, 10] and sent[-1][-1] == f"⭐ Iron Bob received {m.MAX_PER_READ + 7} x Abyssal whip"


def test_the_worlds_rename_of_a_large_file_loses_no_line(tmp_path, monkeypatch):
    m, sent = load(), []
    data, feed = setup(tmp_path, m, monkeypatch, sent)
    write(feed, whip())
    m.once(data, "express", SITE, {}, NOW)
    write(feed, whip(1))
    feed.rename(feed.with_name("gamefeed.1.jsonl"))
    write(feed, whip(2))
    assert m.once(data, "express", SITE, {}, NOW) == 2
    assert sent == [["⭐ Iron Bob received 2 x Abyssal whip", "⭐ Iron Bob received 3 x Abyssal whip"]]
    assert m.once(data, "express", SITE, {}, NOW) == 0


def test_only_the_game_feed_channel_is_posted_to(tmp_path, monkeypatch, capsys):
    m, sent = load(), []
    data, feed = setup(tmp_path, m, monkeypatch, sent)
    write(feed, whip())
    m.once(data, "express", SITE, {}, NOW)
    write(feed, whip())
    monkeypatch.setattr(m, "channel_of", lambda hook: "1582405486366425170")  # #updates
    assert m.once(data, "express", SITE, {}, NOW) == -1 and sent == []
    (data / "gamefeed-webhook").unlink()
    assert m.once(data, "express", SITE, {}, NOW) == -1 and sent == []
    assert m.CHANNEL == "1582429900726345908" and HOOK not in capsys.readouterr().out


# ---- the secret, the cron line, the world's side ----

def test_the_secret_is_stored_600_and_never_the_other_channels(tmp_path):
    data = tmp_path / "d"
    data.mkdir()
    env = {**os.environ, "ROOSCAPE_DATA": str(data)}
    r = subprocess.run(["bash", str(SECRET)], input=HOOK + "\n", text=True, capture_output=True, env=env)
    assert r.returncode == 0 and HOOK not in r.stdout + r.stderr
    f = data / "gamefeed-webhook"
    assert f.read_text() == HOOK + "\n" and (f.stat().st_mode & 0o777) == 0o600
    other = HOOK[:-1] + "b"
    (data / "updates-webhook").write_text(other + "\n")
    r = subprocess.run(["bash", str(SECRET)], input=other + "\n", text=True, capture_output=True, env=env)
    assert r.returncode == 1 and f.read_text() == HOOK + "\n"
    assert subprocess.run(["bash", str(SECRET), HOOK], capture_output=True, env=env).returncode == 1  # never an argument
    assert subprocess.run(["bash", str(SECRET), "--remove"], capture_output=True, env=env).returncode == 0 and not f.exists()


def test_just_up_keeps_the_cron_line():
    stack = (ROOT / "deploy/stack.sh").read_text()
    writes = [l for l in stack.splitlines() if "crontab" in l and not l.lstrip().startswith("#")]
    assert writes
    for l in writes:
        for dropped in re.findall(r"grep -v '([^']+)'", l):
            assert dropped.replace("$w", "express") not in LINE, dropped
    assert LINE.split(" run")[0].split("python3 ")[1].endswith("deploy/rooscape/gamefeed.py") and LINE in SCRIPT.read_text().replace("<data_dir>", "/home/rooscape/osrs-academy")


def test_the_worlds_three_marked_lines_stand():
    src = ROOT / "server/src/main"
    assert (src / "platform/live/RooscapeGameFeed.kt").is_file()
    for path, call in (("core/game/node/entity/player/Player.java", "platform.live.RooscapeGameFeed.died(this, killer, zoneHandled); // Rooscape"),
                       ("core/game/node/entity/npc/drop/NPCDropTables.java", "platform.live.RooscapeGameFeed.npcDrops(p, npc, drops); // Rooscape"),
                       ("content/system/CollectionLog.kt", "platform.live.RooscapeGameFeed.obtained(player, item, amount, had == 0) // Rooscape")):
        assert (src / path).read_text().count(call) == 1, path
    # the drops are written before the collection log is told of them (it is told of the same items)
    drop = (src / "core/game/node/entity/npc/drop/NPCDropTables.java").read_text()
    assert drop.index("RooscapeGameFeed.npcDrops") < drop.index("CollectionLog.obtain(p, drops)")
    # the sender reads what the world writes, where it writes it
    kt = (src / "platform/live/RooscapeGameFeed.kt").read_text()
    assert 'File("data/logs/live/gamefeed.jsonl")' in kt and '"gamefeed.1.jsonl"' in kt
    for kind in ("level", "xp", "totalxp", "quest", "death", "drop"):
        assert f'"{kind}"' in kt and f'kind == "{kind}"' in SCRIPT.read_text()
