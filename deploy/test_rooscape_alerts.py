"""Rooscape: Discord messages as embeds in plain words (deploy/rooscape/alert_embeds.py, packages/rooscape-alert-embeds).

The host check (upstream's deploy/host/monitor.py, one marked hook in its send()), the player report ping and the daily
upstream check send Discord's own webhooks an embed: a plain title, a coloured bar, an item picture, the time, and what
to do. Upstream's message forms are made by upstream's own code here, so an upstream change to them fails this test
instead of turning the embeds back into raw text unseen. Any other address keeps the plain message."""
import importlib.util
import json
import time
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DISCORD = "https://discord.com/api/webhooks/1/secret-part"


def load(name: str, path: str):
    spec = importlib.util.spec_from_file_location(name, ROOT / path)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


monitor = load("monitor", "deploy/host/monitor.py")
ae = load("alert_embeds", "deploy/rooscape/alert_embeds.py")
CFG = {"name": "rooscape.toddhub.net", "data_dir": "/nowhere",
       "worlds": [{"name": "express", "title": "Rooscape", "id": 6, "port": 7796, "tick_ms": 600}]}


def check_embed(e: dict) -> None:
    """Within Discord's limits, with the time, and every text a string."""
    assert e["title"] and len(e["title"]) <= 256 and e["timestamp"].endswith("Z") and isinstance(e["color"], int)
    assert len(e.get("description", "")) <= 4096 and len(e.get("fields", [])) <= 25
    for f in e.get("fields", []):
        assert f["name"] and f["value"] and len(f["name"]) <= 256 and len(f["value"]) <= 1024
    total = len(e["title"]) + len(e.get("description", "")) + sum(len(f["name"]) + len(f["value"]) for f in e.get("fields", []))
    assert total + len(e.get("footer", {}).get("text", "")) < 6000


def test_the_hook_in_monitor_is_in_place_and_loads_ours():
    src = (ROOT / "deploy/host/monitor.py").read_text()
    assert src.count("body = rooscape_discord(hook, cfg, subject, text, body)") == 1, "the hook in send() is gone"
    assert 'body = json.dumps({"content": f"**{subject}**\\n{text}"[:1900]}).encode()\n        body = rooscape_discord(' in src
    assert monitor.rooscape_discord.__module__ == "alert_embeds", "monitor.py fell back to plain messages"


def test_only_discords_own_webhooks_get_embeds():
    assert ae.is_discord(DISCORD) and ae.is_discord("https://discordapp.com/api/webhooks/2/x")
    for other in ("http://127.0.0.1:9/hook", "https://discord.example/api/webhooks/1/x", "https://evil.com/discord.com/api/webhooks/1",
                  "http://discord.com/api/webhooks/1/x", "https://discord.com/other", "not a url"):
        assert not ae.is_discord(other), other
    assert ae.rooscape_discord("http://127.0.0.1:9/hook", CFG, "s", "t", b"plain") == b"plain"


def send_through_monitor(monkeypatch, subject: str, text: str) -> dict:
    """monitor.send with a Discord webhook: the embed it posts."""
    sent = []
    monkeypatch.setattr(monitor.urllib.request, "urlopen", lambda req, timeout: sent.append(json.loads(req.data)))
    assert monitor.send({**CFG, "alerts": {"discord_webhook": DISCORD}}, subject, text)
    assert len(sent) == 1 and "content" not in sent[0] and sent[0]["allowed_mentions"] == {"parse": []}
    e = sent[0]["embeds"][0]
    check_embed(e)
    return e


def test_a_problem_and_its_recovery_in_plain_words(monkeypatch):
    # upstream's own changes(): the website's and wiki's containers gone, then back
    state, now = {}, time.time()
    rows = [monitor.row("up.services-web", "alert", "no such container"), monitor.row("http.wiki", "alert", "silent"),
            monitor.row("world.express", "ok", "1 people, 706 bots; tick age 549 ms")]
    told = monitor.changes(rows, state, {})
    assert len(told) == 2
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: 2 changes (alert now)", "2026-12-12T17:57Z\n" + "\n".join(told))
    assert e["title"] == "🔴 Problem: Website, Wiki" and e["color"] == ae.RED
    values = {f["name"]: f["value"] for f in e["fields"]}
    assert values["🔴 Website"].startswith("Not running") and values["🔴 Wiki"].startswith("Not answering")
    assert "15 minutes" in values["What to do"]
    assert e["thumbnail"]["url"] == "https://rooscape.toddhub.net/sprite/item/2347.png"
    assert e["author"]["icon_url"] == "https://rooscape.toddhub.net/sprite/ui/168.png"
    assert "up.services-web" in e["footer"]["text"]  # the check's own name, for whoever looks into it
    # 10 minutes later both are back
    for k in state["levels"].values():
        k["since"] = now - 600
    rows = [monitor.row("up.services-web", "ok", "running, up 1 min"), monitor.row("http.wiki", "ok", "answers 200", hold=1),
            monitor.row("world.express", "ok", "1 people, 706 bots; tick age 549 ms")]
    told = monitor.changes(rows, state, {})
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: 2 changes (ok now)", "2026-12-12T18:07Z\n" + "\n".join(told))
    assert e["title"] == "✅ Working again: Website, Wiki" and e["color"] == ae.GREEN
    values = {f["name"]: f["value"] for f in e["fields"]}
    assert values["✅ Website"] == "Running (started 1 min ago). It was down for 10 min."
    assert values["✅ Wiki"] == "Answering normally. It was down for 10 min."
    assert values["What to do"] == "Nothing to do."
    assert e["thumbnail"]["url"].endswith("/3024.png")


def test_the_game_world_and_a_restart(monkeypatch):
    state = {"levels": {"world.express": {"level": "alert", "since": time.time() - 300, "runs": 0}}}
    told = monitor.changes([monitor.row("world.express", "ok", "0 people, 258 bots; tick age 95 ms")], state, {})
    told.append("restart    academy-express-server-1 was restarted by Docker (out of memory; restart 3)")
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: 2 changes (ok now)", "2026-12-13T07:47Z\n" + "\n".join(told))
    values = {f["name"]: f["value"] for f in e["fields"]}
    assert values["✅ The game"] == "Running: 0 players and 258 bots online. It was down for 5 min."
    assert values["🔁 Game server restarted by itself"].startswith("Docker started it again because it ran out of memory")


def test_every_value_monitor_writes_reads_as_a_sentence():
    for key, level, value, want in [
        ("world.express", "alert", "/api/world silent", "Not answering at all"),
        ("world.express", "alert", "last tick 45 s ago", "Frozen: the game has not moved for 45 seconds."),
        ("world.express", "alert", "tick 9 has not advanced since the last check", "Frozen"),
        ("world.express", "ok", "starting (up 1 min)", "Starting up (1 min so far)."),
        ("tick.express", "warn", "mean 350 of 600 ms, worst 900, lag 1; queue 3 (oldest 2000 ms)", "Getting slow"),
        ("up.express-db", "alert", "exited, up 3 min", "Stopped (Docker says: exited)."),
        ("up.services-tls", "warn", "running, unhealthy, up 2 h", "Running, but it says it is unhealthy"),
        ("http.web", "alert", "answers 502", "Answering with an error (502)."),
        ("disk./", "warn", "85% used, 40.0 GB free; inodes 3%", "Getting full: 85% used, 40.0 GB free."),
        ("memory", "alert", "5% available of 32.0 GB", "Almost out: 5% of 32.0 GB free."),
        ("load", "warn", "9.0 8.0 7.0 on 4 cores", "Busy: average load 8.0 on 4 processor cores."),
        ("backup.express", "alert", "none for 27 h", "None made for 27 h."),
        ("backup.express", "ok", "10 h ago, 300 MB, on this disk only", "Last one 10 h ago (300 MB)."),
        ("tls", "ok", "80 days left at least, 5 names", "Fine: 80 days left"),
    ]:
        assert ae.plainly(key, level, value).startswith(want), (key, ae.plainly(key, level, value))
    assert ae.name_of("up.express-server") == "Game server" and ae.name_of("disk./") == "Disk space" and ae.name_of("odd.x") == "odd.x"


def test_the_daily_summary(monkeypatch):
    # upstream's own digest()
    rows = [monitor.row("disk./", "ok", "3% used, 900 GB free; inodes 1%"), monitor.row("backup.express", "ok", "6 h ago, 300 MB, on this disk only"),
            monitor.row("http.web", "alert", "silent")]
    state = {"day": {"people": {"express": 2}, "tick": {"express": 91.0}, "restarts": 0}}
    line = monitor.digest(CFG, rows, state)
    e = send_through_monitor(monkeypatch, f"{CFG['name']} daily: alert", line)
    values = {f["name"]: f["value"] for f in e["fields"]}
    assert e["title"] == "☀️ Daily report: something is wrong" and e["color"] == ae.RED
    assert values["👥 Most players online"] == "2" and values["⏱️ Game speed"].startswith("Smooth all day")
    assert values["💾 Disk space"] == "3% used" and values["🗄️ Backups"] == "✅ 1 of 1 made" and values["🔁 Unplanned restarts"] == "None"
    assert values["🚨 Problems right now"] == "🔴 Website" and "What to do" in values
    ok = monitor.digest(CFG, rows[:2], state)
    e = send_through_monitor(monkeypatch, f"{CFG['name']} daily: ok", ok)
    assert e["title"] == "☀️ Daily report: all good" and e["color"] == ae.GREEN and e["thumbnail"]["url"].endswith("/2575.png")
    assert "What to do" not in {f["name"] for f in e["fields"]}


def test_the_test_message_and_an_unknown_one(monkeypatch):
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: a test", f"A test from toddserver: the alerts of {CFG['name']} reach you.")
    assert e["title"] == "🐔 Test message" and "sent from toddserver" in e["footer"]["text"]
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: 1 changes (warn now)", "2026-12-13T07:47Z\nsomething new upstream wrote")
    assert "something new upstream wrote" in json.dumps(e)  # never dropped


def test_an_error_in_ours_still_sends_upstreams_message(monkeypatch):
    monkeypatch.setattr(ae, "monitor_embed", lambda *a: 1 / 0)
    assert ae.rooscape_discord(DISCORD, CFG, "s", "t", b"plain") == b"plain"


def test_a_player_report_is_an_embed_whose_words_do_nothing(tmp_path, monkeypatch):
    rp = load("report_ping", "deploy/rooscape/report-ping.py")
    with zipfile.ZipFile(tmp_path / "r.zip", "w") as z:
        z.writestr("report.json", json.dumps({"kind": "feature", "player": "can_o_bean",
                                              "text": "see [here](https://evil.example) <@123> @everyone **loud** https://x.example"}))
    sent = []
    monkeypatch.setattr(rp.urllib.request, "urlopen", lambda req, timeout: sent.append(json.loads(req.data)))
    rp.send(DISCORD, rp.summary(tmp_path / "r.zip", "https://rooscape.toddhub.net"), rp.card(tmp_path / "r.zip", "https://rooscape.toddhub.net"))
    body = sent[0]
    assert body["allowed_mentions"] == {"parse": []} and "flags" not in body and "content" not in body
    e = body["embeds"][0]
    check_embed(e)
    assert e["title"] == "💡 New feature request" and e["color"] == ae.GOLD and e["thumbnail"]["url"].endswith("/2528.png")
    for raw in ("[here](", "<@123>", "**loud**", "https://x", " @everyone"):
        assert raw not in e["description"], raw
    assert "\\@everyone" in e["description"]
    assert e["fields"][0] == {"name": "From", "value": "can\\_o\\_bean", "inline": False}
    assert "(https://rooscape.toddhub.net/admin)" in e["fields"][1]["value"]
    # any other address: the plain message, as before
    rp.send("https://discord.example/api/webhooks/1/x", "plain text", rp.card(tmp_path / "r.zip", "https://s"))
    assert sent[1]["content"] == "plain text" and sent[1]["flags"] == 4


def test_the_upstream_report_is_an_embed_and_the_block_stays_plain(monkeypatch):
    uc = load("upstream_check", "deploy/rooscape/upstream-check.py")
    sent = []
    monkeypatch.setattr(uc.urllib.request, "urlopen", lambda req, timeout: sent.append(json.loads(req.data)))
    monkeypatch.setattr(uc.time, "sleep", lambda s: None)
    r = {"local": "e13fc9a58", "base": "d7c50cb38", "tip": "bbbbbbbb3", "patches": 28, "tests": {"deploy": "pass"}, "tested_at": "aaaaaaaa1",
         "conflicts": [], "first_bad": None, "unnamed": [],
         "steps": [{"commit": "aaaaaaaa1", "subject": "x", "date": "2026-12-12", "state": "ready", "touches": []},
                   {"commit": "bbbbbbbb3", "subject": "y " * 300, "date": "2026-12-12", "state": "red", "touches": []}] * 20}
    n = uc.post(DISCORD, uc.report(r), uc.prompt(r))
    assert n == len(sent) >= 2
    for body in sent[:-1]:
        check_embed(body["embeds"][0])
    first = sent[0]["embeds"][0]
    assert first["title"] == "🐟 Upstream check: 40 new changes from OSRS Academy" and first["color"] == ae.ORANGE
    assert sent[-1]["content"].count("```") == 2 and "embeds" not in sent[-1]
    assert "Nothing is installed until you approve" in sent[-2]["embeds"][0]["fields"][-1]["value"]
    sent.clear()
    uc.post(DISCORD, uc.report({**r, "steps": []}))
    assert len(sent) == 1 and sent[0]["embeds"][0]["title"] == "🐟 Upstream check: nothing new"
