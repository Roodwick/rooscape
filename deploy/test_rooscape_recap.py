"""Rooscape: the daily report is today's recap (deploy/rooscape/daily_recap.py, packages/rooscape-recap).

One marked hook in upstream's deploy/host/monitor.py main(): the recap goes out at a local time of day through
upstream's own daily summary, once, and counts what happened from the last recap to this one: planned and unplanned
starts of the game server, the checks the game was down, its speed over the whole day. Upstream's main() is run here
as it is, so an upstream change of how it decides on, sends or resets its summary fails this test."""
import importlib.util
import json
import os
import sys
import time
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parent.parent
DISCORD = "https://discord.com/api/webhooks/1/secret-part"


def load(name: str, path: str):
    spec = importlib.util.spec_from_file_location(name, ROOT / path)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


monitor = load("monitor", "deploy/host/monitor.py")
dr = load("daily_recap", "deploy/rooscape/daily_recap.py")
ae = load("alert_embeds", "deploy/rooscape/alert_embeds.py")
SERVER = "academy-express-server-1"


@pytest.fixture(autouse=True)
def eastern(monkeypatch):
    monkeypatch.setenv("TZ", "America/New_York")
    time.tzset()
    yield
    monkeypatch.undo()
    time.tzset()


def at(text: str) -> float:
    """A local (New York) time, "2026-12-14 02:17", as epoch seconds."""
    return time.mktime(time.strptime(text, "%Y-%m-%d %H:%M"))


def cfg_of(tmp_path, **thresholds) -> dict:
    return {"name": "rooscape.toddhub.net", "data_dir": str(tmp_path), "thresholds": dict(thresholds),
            "worlds": [{"name": "express", "title": "Rooscape", "id": 6, "port": 7796, "tick_ms": 600}]}


def up(tick: int = 0, tick_at: float = 0, worst: int = 40) -> dict:
    return {"express": {"tick": tick, "tickAt": int(tick_at * 1000), "tickMs": 600, "tickWorstMs": worst}}


OK_ROW = [{"key": "world.express", "level": "ok", "value": "1 people, 700 bots; tick age 90 ms", "hold": 1}]
DOWN_ROW = [{"key": "world.express", "level": "alert", "value": "/api/world silent", "hold": 1}]


def check(cfg, state, now, rows=OK_ROW, events=(), told=None, started="A", worlds=None, mode="check"):
    told = [] if told is None else told
    dr.rooscape_recap(cfg, state, list(rows), list(events), told, mode, now=now, started={SERVER: started} if started else {},
                      worlds=up() if worlds is None else worlds, machine=(60.0, 1.6, 8))
    return told


def test_the_hook_in_monitor_is_in_place_and_loads_ours():
    src = (ROOT / "deploy/host/monitor.py").read_text()
    hook = "    rooscape_recap(cfg, state, rows, events, told, o.mode)  # Rooscape:"
    assert src.count(hook) == 1, "the recap's hook in main() is gone"
    # after what is told is gathered, before it is sent and before upstream decides on its own summary
    assert src.index('told = changes(rows, state, quiet)') < src.index(hook) < src.index('outbox = state.pop("unsent"') < src.index('hour = {**DEFAULTS')
    assert monitor._recap.__module__ == "daily_recap", "monitor.py fell back to upstream's own daily summary"
    # what the hook leans on in upstream's main()
    assert 'if o.mode == "digest" or (0 <= hour <= time.gmtime().tm_hour and state.get("digest") != state["today"]):' in src
    assert 'state["digest"], state["day"] = state["today"], {"people": {}, "tick": {}, "restarts": 0}' in src


def test_the_recap_time_is_local_and_can_be_set(tmp_path):
    assert dr.recap_at(cfg_of(tmp_path)) == (2, 15) and dr.RECAP_AT == "02:15"
    assert dr.recap_at(cfg_of(tmp_path, recap_at="22:00")) == (22, 0) and dr.recap_at(cfg_of(tmp_path, recap_at="late")) == (2, 15)
    assert dr.last_target(at("2026-12-14 02:17"), (2, 15)) == at("2026-12-14 02:15")
    assert dr.last_target(at("2026-12-14 02:12"), (2, 15)) == at("2026-12-13 02:15")
    # summer time: still 02:15 on the server's clock, an hour earlier in UTC
    assert time.gmtime(dr.last_target(at("2026-12-14 09:00"), (2, 15))).tm_hour == 7
    assert time.gmtime(dr.last_target(at("2026-07-14 09:00"), (2, 15))).tm_hour == 6


def test_due_once_a_day_and_upstreams_own_hour_is_off(tmp_path):
    cfg, state = cfg_of(tmp_path), {"today": "2026-12-14", "digest": "2026-12-14"}
    check(cfg, state, at("2026-12-14 14:02"))  # the first check ever, after an install by day: no recap yet
    assert cfg["thresholds"]["digest_hour"] == -1 and state["digest"] == "2026-12-14"
    check(cfg, state, at("2026-12-15 02:12"))
    assert cfg["thresholds"]["digest_hour"] == -1
    check(cfg, state, at("2026-12-15 02:17"))  # due: upstream is told to send now
    assert cfg["thresholds"]["digest_hour"] == 0 and state["digest"] == dr.DUE and cfg["rooscape_recap"]["day"] == "Monday, December 14"
    check(cfg, state, at("2026-12-15 02:22"))  # no channel took it: still due
    assert cfg["thresholds"]["digest_hour"] == 0 and state["digest"] == dr.DUE and state["rooscape_day"]["checks"] == 4
    state["digest"] = "2026-12-15"  # upstream sent it
    check(cfg, state, at("2026-12-15 02:27"))
    assert cfg["thresholds"]["digest_hour"] == -1 and state["digest"] == "2026-12-15"
    assert state["rooscape_day"]["checks"] == 1 and state["rooscape_day"]["since"] == at("2026-12-15 02:22"), "a new day starts at the recap sent"
    check(cfg, state, at("2026-12-15 23:57"))
    assert cfg["thresholds"]["digest_hour"] == -1
    check(cfg, state, at("2026-12-16 02:17"))
    assert cfg["thresholds"]["digest_hour"] == 0
    # asked for by hand: at once
    cfg2, state2 = cfg_of(tmp_path), {"today": "2026-12-14", "digest": "2026-12-14"}
    check(cfg2, state2, at("2026-12-14 15:00"), mode="digest")
    assert cfg2["thresholds"]["digest_hour"] == 0 and "rooscape_recap" in cfg2


def test_planned_and_unplanned_restarts_and_time_down(tmp_path):
    cfg, state, t = cfg_of(tmp_path), {}, at("2026-12-14 09:02")
    (tmp_path / "monitor").mkdir()
    check(cfg, state, t, started="A")
    # a stop by hand under the restart's silence: two checks down, then up in a new container
    (tmp_path / "monitor/silence").write_text(f"world. {t + 3600:.0f}\nup. {t + 3600:.0f}\n")
    check(cfg, state, t + 300, rows=DOWN_ROW, started=None, worlds={})
    check(cfg, state, t + 600, rows=[{**OK_ROW[0], "value": "starting (up 1 min)"}], started="B", worlds={})
    check(cfg, state, t + 900, started="B")
    (tmp_path / "monitor/silence").write_text("")
    # Docker brought the server back by itself, and the wiki too; one check down outside any silence
    told = check(cfg, state, t + 1200, rows=DOWN_ROW, started="C", worlds={}, told=["ALERT      world.express: /api/world silent"],
                 events=[f"{SERVER} was restarted by Docker (its process exited; restart 1)", "academy-services-wiki-1 was restarted by Docker (out of memory; restart 1)"])
    assert told == ["ALERT      world.express: /api/world silent"]
    # the health check restarted a frozen game
    check(cfg, state, t + 1500, started="D", events=["2026-12-14T14:27:00Z express: last tick 95 s ago, for 3 checks; restarting the server"])
    # the nightly restart
    check(cfg, state, t + 1800, started="E")
    x = dr.summary(cfg, state, state["rooscape_day"], t + 1800)
    assert (x["planned"], x["unplanned"]) == (2, 3), x
    assert (x["down_planned"], x["down_unplanned"], x["alerts"]) == (10, 5, 1), x
    assert x["mem_low"] == 60 and x["load_peak"] == 20


def test_a_server_the_health_check_started_again_is_told_and_counted(tmp_path):
    cfg, state, t = cfg_of(tmp_path), {}, at("2026-12-14 09:02")
    log = tmp_path / "health.log"
    log.write_text("2026-12-13T10:00:00Z express: the server exited with 1 and nothing restarted it; starting it\n")
    assert check(cfg, state, t) == [], "an old line is not told again"
    with log.open("a") as f:
        f.write("2026-12-14T14:05:00Z express: check 1 of 3 failed: /api/world silent\n"
                "2026-12-14T14:05:00Z express: the server exited with 1 and nothing restarted it; starting it\n")
    told = check(cfg, state, t + 300, started="B")
    assert told == ["restart    2026-12-14T14:05:00Z express: the server exited with 1 and nothing restarted it; starting it"]
    assert check(cfg, state, t + 600, started="B") == []
    x = dr.summary(cfg, state, state["rooscape_day"], t + 600)
    assert (x["planned"], x["unplanned"]) == (0, 1)
    # the line is health.sh's own, and the embed reads it
    assert 'the server exited with $code and nothing restarted it; starting it' in (ROOT / "deploy/host/health.sh").read_text()
    f = ae.restart_field(told[0].split(None, 1)[1])
    assert f[0] == "🔁 Game server started again by the health check" and "code 1" in f[1] and f[2] == "world.express"


def test_the_games_speed_is_the_whole_days(tmp_path):
    cfg, state, t = cfg_of(tmp_path), {}, at("2026-12-14 09:02")
    check(cfg, state, t, worlds=up(1000, t, 40))
    check(cfg, state, t + 300, worlds=up(1500, t + 300, 80))          # 500 ticks in 300 s: full speed
    check(cfg, state, t + 600, worlds=up(1950, t + 600, 700))         # 450: a tenth lost
    check(cfg, state, t + 900, started="B", worlds=up(20, t + 900))   # a restart: that stretch is not speed
    check(cfg, state, t + 1200, started="B", worlds=up(520, t + 1200))
    x = dr.summary(cfg, state, state["rooscape_day"], t + 1200)
    assert x["speed"] == pytest.approx(100 * 1450 / 1500, abs=0.01) and x["worst"] == 700
    assert x["since"] == "9:02 AM" and x["until"] == "9:22 AM" and x["hours"] == 0.3


def test_the_recap_as_an_embed(tmp_path, monkeypatch):
    cfg, state, t = cfg_of(tmp_path), {"day": {"people": {"express": 2}, "tick": {"express": 54.0}, "restarts": 0}}, at("2026-12-14 02:17")
    (tmp_path / "backups/express").mkdir(parents=True)
    (tmp_path / "backups/express/status").write_text(f"at={at('2026-12-15 01:45'):.0f}\nok=1\nbytes=292076774\ns3=none\n")
    check(cfg, state, t, started="A", worlds=up(1000, t))
    check(cfg, state, at("2026-12-14 02:47"), started="B", worlds=up(10, at("2026-12-14 02:47")))
    check(cfg, state, at("2026-12-15 02:12"), started="B", worlds=up(10 + 140500, at("2026-12-15 02:12"), 210))
    check(cfg, state, at("2026-12-15 02:17"), started="B", worlds=up(10 + 141000, at("2026-12-15 02:17"), 90))
    rows = [monitor.row("disk./", "ok", "4% used, 2.6 TB free; inodes 1%"), monitor.row("backup.express", "ok", "32 min ago, 292 MB, on this disk only")]
    line = monitor.digest(cfg, rows, state)  # upstream's own digest
    e = json.loads(ae.rooscape_discord(DISCORD, cfg, f"{cfg['name']} daily: ok", line, b""))["embeds"][0]
    v = {f["name"]: f["value"] for f in e["fields"]}
    assert e["title"] == "🌙 Today's recap: all good" and e["color"] == ae.GREEN
    assert e["description"] == "**Monday, December 14**: Rooscape ran fine. Nothing to do."
    assert v["👥 Most players online"] == "2" and v["🔁 Restarts"] == "1 planned\nNone unplanned" and v["⏳ Time offline"] == "None"
    assert v["⏱️ Game speed"] == "Smooth all day\nran at 100.0% of full speed\nbusiest minute averaged 54 ms a tick\nslowest single tick seen 210 ms\n(lag starts at 600 ms)"
    assert v["🗄️ Backups"] == "✅ made 1:45 AM (292 MB)" and v["🔔 Alerts sent"] == "None" and v["🚨 Problems right now"] == "None"
    assert v["🖥️ Machine"] == "memory never under 60% free, busiest load 20% of the processor\ndisk 4% used"
    assert e["footer"]["text"] == "Rooscape server check · covers Mon 2:17 AM to 2:17 AM (24.0 h)"
    assert len(e["fields"]) == 8 and all(f["value"] for f in e["fields"])
    # a bad day
    state["rooscape_day"].update(auto=1, auto_server=1, starts=3, down_planned=4, down_unplanned=20, alerts=2)
    state["rooscape_day"]["ticks"]["express"][0] -= 20000
    cfg["rooscape_recap"] = dr.summary(cfg, state, state["rooscape_day"], at("2026-12-15 02:17"))
    line = monitor.digest(cfg, rows + [monitor.row("http.web", "alert", "silent")], state)
    e = json.loads(ae.rooscape_discord(DISCORD, cfg, f"{cfg['name']} daily: alert", line, b""))["embeds"][0]
    v = {f["name"]: f["value"] for f in e["fields"]}
    assert e["title"] == "🌙 Today's recap: something is wrong" and e["description"].endswith("still not right: Website.")
    assert v["🔁 Restarts"] == "2 planned\n⚠️ 1 unplanned" and v["⏳ Time offline"] == "about 20 min in planned restarts\n⚠️ about 1.7 h unplanned"
    assert v["⏱️ Game speed"].startswith("Laggy at times\nran at 85.8% of full speed") and v["🔔 Alerts sent"] == "2" and "What to do" in v
    # without the recap's numbers (the hook gone): the daily report as before
    del cfg["rooscape_recap"]
    e = json.loads(ae.rooscape_discord(DISCORD, cfg, f"{cfg['name']} daily: ok", monitor.digest(cfg, rows, state), b""))["embeds"][0]
    assert e["title"] == "☀️ Daily report: all good"


def test_upstreams_main_sends_the_recap_once_at_the_local_time(tmp_path, monkeypatch):
    """monitor.py's own main(), run check after check: nothing at upstream's 14:00 UTC, one recap after 02:15 local,
    sent again if no channel took it, and then a new day."""
    cfg = cfg_of(tmp_path)
    (tmp_path / "monitor.json").write_text(json.dumps(cfg))
    sent, clock, takes = [], [0.0], [True]
    rows = [monitor.row("world.express", "ok", "2 people, 700 bots; tick age 90 ms"), monitor.row("disk./", "ok", "4% used, 2.6 TB free; inodes 1%"),
            monitor.row("backup.express", "ok", "32 min ago, 292 MB, on this disk only")]

    def collect(c, state):
        state.setdefault("day", {"people": {}, "tick": {}, "restarts": 0})
        state["day"]["people"]["express"], state["day"]["tick"]["express"] = 2, 54.0
        state["today"] = time.strftime("%Y-%m-%d", time.gmtime())
        return list(rows), []

    def send(c, subject, text):
        if takes[0]:
            sent.append((subject, text, json.loads(ae.rooscape_discord(DISCORD, c, subject, text, b""))["embeds"][0]))
        return takes[0]

    real = dr.rooscape_recap
    monkeypatch.setattr(monitor, "collect", collect)
    monkeypatch.setattr(monitor, "send", send)
    monkeypatch.setattr(monitor, "_recap", lambda c, s, r, e, t, m: real(c, s, r, e, t, m, started={SERVER: "A"}, worlds=up(int(clock[0] / 0.6), clock[0]), machine=(60.0, 1.6, 8)))
    monkeypatch.setattr(sys, "argv", ["monitor.py", str(tmp_path / "monitor.json")])
    monkeypatch.setattr(time, "time", lambda: clock[0])
    real_gmtime, real_localtime = time.gmtime, time.localtime
    monkeypatch.setattr(time, "gmtime", lambda *a: real_gmtime(*(a or (clock[0],))))
    monkeypatch.setattr(time, "localtime", lambda *a: real_localtime(*(a or (clock[0],))))

    def run(text):
        clock[0] = at(text)
        assert monitor.main() == 0
        return json.loads((tmp_path / "monitor/state.json").read_text())

    run("2026-12-14 08:57")
    run("2026-12-14 09:02")   # 14:02 UTC, upstream's own hour
    run("2026-12-14 21:02")
    run("2026-12-15 02:12")
    assert sent == []
    takes[0] = False
    state = run("2026-12-15 02:17")
    assert sent == [] and state["digest"] == dr.DUE
    takes[0] = True
    state = run("2026-12-15 02:22")
    assert len(sent) == 1 and sent[0][0] == "rooscape.toddhub.net daily: ok" and state["digest"] == "2026-12-15"
    e = sent[0][2]
    assert e["title"] == "🌙 Today's recap: all good" and e["description"].startswith("**Monday, December 14**")
    assert e["footer"]["text"] == "Rooscape server check · covers Mon 8:57 AM to 2:22 AM (17.4 h)"
    assert {f["name"]: f["value"] for f in e["fields"]}["⏱️ Game speed"].startswith("Smooth all day\nran at 100.0% of full speed")
    state = run("2026-12-15 02:27")
    assert len(sent) == 1 and state["rooscape_day"]["since"] == at("2026-12-15 02:22") and state["rooscape_day"]["checks"] == 1
    run("2026-12-15 09:02")
    run("2026-12-16 02:12")
    assert len(sent) == 1
    run("2026-12-16 02:17")
    assert len(sent) == 2 and sent[1][2]["footer"]["text"] == "Rooscape server check · covers Tue 2:22 AM to 2:17 AM (23.9 h)"


def test_an_error_in_the_recap_leaves_the_check_running(monkeypatch, capsys):
    def boom(*a):
        raise RuntimeError("no")
    monkeypatch.setattr(monitor, "_recap", boom)
    assert monitor.rooscape_recap({}, {}, [], [], [], "check") is None
    assert "Rooscape's recap failed" in capsys.readouterr().out
