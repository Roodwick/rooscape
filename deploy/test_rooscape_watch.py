"""Rooscape: the health watch (deploy/rooscape/health_watch.py): what it calls drifting, upward and downward, against
made-up weeks of history; that a healthy week says nothing; when and how it tells; the emergency restart's limits; and
that the nightly restart script it starts and the numbers of the world it reads are still there."""
import importlib.util
import json
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "deploy/rooscape/health_watch.py"
HEALTH = ROOT / "server/src/main/platform/live/Health.kt"
LINE = ("*/5 * * * * flock -n /home/rooscape/osrs-academy/watch/lock /usr/bin/python3 /home/rooscape/rooscape-src/deploy/rooscape/health_watch.py run"
        " >> /home/rooscape/osrs-academy/watch/watch.log 2>&1")
HOOK = "https://discord.com/api/webhooks/123456789012345678/" + "a" * 60
NOW = 1_800_014_400  # a Wednesday, 14:00 UTC


def load():
    spec = importlib.util.spec_from_file_location("health_watch", SCRIPT)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


def week(days=4.0, now=NOW, **drift):
    """A world started `days` ago, a look every five minutes; drift: key -> function of the uptime in days giving the value."""
    start, out = now - days * 86400, []
    base = {"len": 600, "mean": 23.0, "worst": 55, "lag": 0, "people": 2, "bots": 735, "rl": 16, "fights": 190, "heap": 1000, "used": 1500,
            "max": 6144, "rss": 4200, "thr": 341, "fds": 800, "q": 10, "qold": 200, "plan": 0, "planms": 6.0, "seats": 12, "ge": 16000,
            "errs": 1, "excs": 0, "kinds": {"[Thing]": 1}, "mem": 63.0, "swap": 40.0, "wswap": 70, "swin": 0, "load": 0.05, "psi": 0.0, "disk": 5.0, "game": True, "feed": True,
            "upd": False, "img": "abc", "parts": {"pulses": 8.5, "npcs": 2.4, "gc_pause": 0.2}}
    t = start + 300
    while t <= now:
        up = t - start
        s = {"t": int(t), "st": int(start), "up": int(up), "tick": int(up / 0.6), "steps": int(up * 17), "late": 0, **json.loads(json.dumps(base))}
        if up < 3600:
            s["bots"] = int(735 * up / 3600)
        for k, f in drift.items():
            s[k] = f(up / 86400)
        out.append(s)
        t += 300
    return out


def keys(m, history, now=NOW, known=None):
    return {f["key"]: f for f in m.judge(m.View(history, now), known)}


# ---- what is drifting ----

def test_a_healthy_week_says_nothing():
    m = load()
    assert keys(m, week(6.9)) == {}
    assert keys(m, week(0.3)) == {}  # a young world: nothing is judged


def test_memory_that_fills_is_told_with_a_forecast_before_it_is_full():
    m = load()
    f = keys(m, week(3, heap=lambda d: 1000 + 700 * d))["heap"]   # 3,100 MB of 6,144: half full, 5,222 in 3 days
    assert f["level"] == "warn" and "growing fast" in f["title"] and "700 MB a day" in f["text"] and "3 days" in f["text"]
    assert keys(m, week(5, heap=lambda d: 1000 + 700 * d))["heap"]["title"] == "Game memory is filling up"   # 4,500 MB: 73%
    assert keys(m, week(5, heap=lambda d: 1000 + 900 * d))["heap"]["level"] == "alert"                      # 5,500 MB: 90%
    assert "heap" not in keys(m, week(6, heap=lambda d: 1000 + 60 * d))   # a slow rise that a week does not fill


def test_bots_that_go_missing_are_told_and_so_are_too_many():
    m = load()
    f = keys(m, week(4, bots=lambda d: int(735 - 30 * d) if d > 0.05 else 30))["bots"]
    assert f["level"] == "warn" and "going missing" in f["title"] and "normally" in f["text"]
    assert keys(m, week(4, bots=lambda d: int(735 - 60 * d)))["bots"]["level"] == "alert"
    assert "more bots" in keys(m, week(4, bots=lambda d: int(735 + 80 * d)))["bots"]["title"]
    assert "trained" in keys(m, week(4, rl=lambda d: 16 if d < 2 else 5))
    assert "fights" in keys(m, week(4, fights=lambda d: 190 if d < 2 else 40))
    assert "ge" not in keys(m, week(4, ge=lambda d: 16000 if d < 2 else 0))   # shown, never judged: 0 when nobody sells
    assert "seats" in keys(m, week(4, seats=lambda d: 12 if d < 2 else 0))


def test_a_game_that_gets_slower_is_told_with_the_part_that_grew():
    m = load()
    f = keys(m, week(4, mean=lambda d: 23 + 8 * max(0, d - 1), parts=lambda d: {"pulses": 8.5 + 8 * max(0, d - 1), "npcs": 2.4}))["tick"]
    assert f["level"] == "warn" and "normally 23 ms" in f["text"] and "pulses" in f["text"]
    assert keys(m, week(4, mean=lambda d: 23 + 30 * max(0, d - 1)))["tick"]["level"] == "alert"
    assert "lag" in keys(m, week(4, lag=lambda d: 2 if d > 3.98 else 0))
    assert "worst" in keys(m, week(4, worst=lambda d: 55 if d < 3 else 400))
    assert "gc" in keys(m, week(4, parts=lambda d: {"gc_pause": 0.2 if d < 3 else 9.0}))


def test_errors_threads_and_the_machine():
    m = load()
    f = keys(m, week(4, errs=lambda d: 1 if d < 3.5 else 9, kinds=lambda d: {"[Thing]": 1, "[BotTrade]": 8}))["errors"]
    assert f["level"] == "warn" and "normally 12" in f["text"] and "[BotTrade]" in f["text"]
    assert keys(m, week(4, errs=lambda d: 1 if d < 3.5 else 60))["errors"]["level"] == "alert"
    assert "threads" in keys(m, week(4, thr=lambda d: 341 + 100 * d))
    assert "files" in keys(m, week(4, fds=lambda d: 800 + 400 * d))
    assert "rss" in keys(m, week(4, rss=lambda d: 4200 + 1500 * d))
    assert "pressure" in keys(m, week(4, psi=lambda d: 0 if d < 3.9 else 12.0))
    assert "swap" not in keys(m, week(4, swap=lambda d: 12 if d < 3 else 60))   # a fuller swap alone is not swapping
    assert "swap" in keys(m, week(4, swin=lambda d: int(d * 86400 * 300)))     # 300 kB/s read back in, all the time
    assert "swap" not in keys(m, week(4, swin=lambda d: int(d * 86400 * 30)))  # 30 kB/s: a page now and then
    assert "swap" not in keys(m, week(4, swin=lambda d: 1000 if d < 3.95 else 5))  # the machine restarted: counter went back
    assert "gameswap" not in keys(m, week(4, wswap=lambda d: 72))
    # the game's memory in swap is told only with steady swap-in while the game is slow (2026-12-18: 308 MB, 196 kB/s, 23 ms)
    parked = dict(wswap=lambda d: 72 if d < 3.9 else 600, swin=lambda d: int(d * 86400 * 196))
    assert "gameswap" not in keys(m, week(4, **parked))                                        # ticks normal: says nothing
    slow = dict(mean=lambda d: 23 if d < 3.9 else 60, lag=lambda d: 2 if d > 3.9 else 0)
    f = keys(m, week(4, **parked, **slow))["gameswap"]
    assert f["level"] == "warn" and "600 MB" in f["text"] and "196 kB/s" in f["text"] and "tick" in f["text"]
    assert "gameswap" not in keys(m, week(4, wswap=lambda d: 600, swin=lambda d: 0, **slow))     # nothing read back: not swap
    assert "gameswap" not in keys(m, week(4, wswap=lambda d: 72, swin=lambda d: int(d * 86400 * 196), **slow))  # not the game's
    burst = lambda d: int(d * 86400 * 5) + (500_000 if d > 3.995 else 0)                     # one burst, not steady
    assert "gameswap" not in keys(m, week(4, wswap=lambda d: 600, swin=burst, **slow))
    assert "load" in keys(m, week(4, load=lambda d: 0.05 if d < 3 else 0.8))
    assert "disk" in keys(m, week(5, disk=lambda d: 60 + 2 * d))
    assert "uptime" in keys(m, week(8.2))


def test_a_new_kind_of_error_is_a_note_once_the_first_day_is_learned():
    m = load()
    h = week(4, kinds=lambda d: {"[Thing]": 1} if d < 3.98 else {"[Thing]": 1, "NullPointerException": 3})
    assert "newerror" not in keys(m, h, known=None)
    f = keys(m, h, known={"[Thing]"})["newerror"]
    assert f["level"] == "note" and "NullPointerException" in f["text"]
    assert "newerror" not in keys(m, h, known={"[Thing]", "NullPointerException"})


def test_what_worked_in_this_history_and_stopped():
    m = load()
    assert "game" in keys(m, week(4, game=lambda d: d < 3.98))
    assert "feed" in keys(m, week(4, feed=lambda d: d < 3.98))
    assert "game" not in keys(m, week(4, game=lambda d: False))   # never answered from here: not a change


def test_normal_is_the_first_day_of_each_run_at_this_hour_of_the_day():
    m = load()
    # bots are 600 by night and 735 by day, every day: 600 at three in the night is normal, 600 at noon is not
    lt = time.localtime(NOW)
    three = NOW - (lt.tm_hour * 3600 + lt.tm_min * 60 + lt.tm_sec) + 3 * 3600
    h = []
    for back in (3, 2, 1, 0):
        h += week(0.99, now=three - back * 86400 + 6 * 3600)
    for s in h:
        if time.localtime(s["t"]).tm_hour < 6 and s["up"] >= 3600:
            s["bots"] = 600
    at_night = [s for s in h if s["t"] <= three]
    v = m.View(at_night, three)
    assert v.judged and len(v.ref) < len(v.normal) and v.norm("bots") == 600
    assert "bots" not in keys(m, at_night, now=three)
    noon = [dict(s, bots=600) if s["t"] > three + 3 * 3600 else s for s in h]
    assert "bots" in keys(m, noon, now=h[-1]["t"])


def test_the_log_is_counted_by_kind():
    m = load()
    text = ("12:00:01: [BotTrade] no partner\n12:00:02: [BotTrade] no partner\njava.lang.NullPointerException: x\n\tat core.Foo.bar(Foo.kt:1)\n"
            "Caused by: java.lang.IllegalStateException\nException in thread \"main\" kotlin.KotlinNullPointerException\nplain line\n")
    errs, excs, kinds = m.log_counts(text)
    assert (errs, excs) == (2, 3) and kinds["[BotTrade]"] == 2 and kinds["NullPointerException"] == 1 and kinds["IllegalStateException"] == 1


# ---- telling ----

def drive(m, tmp_path, history, send=None, restart=None, start=0):
    """The looks of a history through run_once, one by one from `start`; what was sent and whether a restart was started."""
    data = tmp_path / "data"
    (data / "watch").mkdir(parents=True, exist_ok=True)
    (data / "monitor.json").write_text(json.dumps({"name": "rooscape.example", "alerts": {"discord_webhook": HOOK}}))
    (data / "watch/history.jsonl").write_text("".join(json.dumps(s) + "\n" for s in history[:start]))
    sent, restarts = [], []
    for s in history[start:]:
        m.run_once(data, "express", now=s["t"], sample=s, send=send or (lambda hook, one: sent.append(one) or True), restart=restart or restarts.append)
    return sent, restarts, data


def test_a_finding_is_told_once_reminded_daily_and_called_over(tmp_path):
    m = load()
    h = week(4, bots=lambda d: 735 if d < 2 else 600 if d < 3.5 else 735)
    sent, restarts, data = drive(m, tmp_path, h, start=12 * 24)
    sent = [e for e in sent if "daily health" not in e["title"]]
    titles = [e["title"] for e in sent]
    assert titles == ["Health watch: Bots are going missing", "Health watch: Bots are going missing", "Health watch: back to normal"], titles
    assert "(still, 24 hours)" in sent[1]["fields"][0]["name"] and "Over: Bots are going missing" in sent[2]["fields"][0]["name"]
    first = json.dumps(sent[0])
    assert "nightly-restart.sh restart" in first and "paste this in the Rooscape project" in first and "bots 6" in first
    assert "Claude" not in first and "discord.com/api" not in first and not restarts
    assert json.loads((data / "watch/state.json").read_text())["open"] == {}


def test_a_message_discord_did_not_take_is_sent_again(tmp_path):
    m = load()
    took, tries = [], []

    def send(hook, one):
        if "daily health" in one["title"]:
            return True
        tries.append(one)
        if len(tries) < 3:
            return False
        took.append(one)
        return True

    h = week(2.2, bots=lambda d: 735 if d < 2 else 500)
    drive(m, tmp_path, h, send=send, start=12 * 24)
    assert len(tries) == 3 and len(took) == 1 and "Bots are going missing" in took[0]["title"]


def test_memory_about_to_run_out_restarts_the_world_once_with_the_countdown(tmp_path):
    m = load()
    h = week(1.5, heap=lambda d: 1000 if d < 1.45 else 5800)   # 94% of 6,144 MB
    sent, restarts, data = drive(m, tmp_path, h, start=12 * 30)
    assert len(restarts) == 1
    assert any("restarting the game now" in e["title"] and "10-minute countdown" in e["description"] for e in sent)
    script = (ROOT / "deploy/rooscape/nightly-restart.sh").read_text()
    assert "ROOSCAPE_WARN_S" in script and "restart|stop|start" in script and m.EMERGENCY_WARN_S == 600   # what restart_now runs


def test_no_emergency_restart_in_the_maintenance_hours_on_a_young_world_or_when_switched_off(tmp_path):
    m = load()
    full = lambda d: 5800
    for name, now, days, off in (("night", NOW, 1.5, False), ("young", NOW, 0.01, False), ("off", NOW, 1.5, True)):
        if name == "night":   # 03:00 local
            lt = time.localtime(NOW)
            now = NOW - (lt.tm_hour * 3600 + lt.tm_min * 60 + lt.tm_sec) + 3 * 3600
        h = week(days, now=now, heap=full)
        d = tmp_path / name
        if off:
            (d / "data/watch").mkdir(parents=True)
            (d / "data/watch/no-emergency-restart").write_text("")
        sent, restarts, _ = drive(m, d, h, start=max(0, len(h) - 4))
        assert restarts == [], name


def test_the_daily_health_goes_out_every_day_at_a_quarter_past_two_once(tmp_path):
    m = load()
    lt = time.localtime(NOW)
    midnight = NOW - (lt.tm_hour * 3600 + lt.tm_min * 60 + lt.tm_sec)
    h = week(3.5, now=midnight + 86400 + 3 * 3600)   # through two nights, to 03:00 of the second
    sent, _, data = drive(m, tmp_path, h, start=len(h) - 12 * 30)   # from 01:00 of the first night
    assert [e["title"] for e in sent] == ["Health watch: daily health"] * 2
    assert any(f["name"] == "Bots" and "735" in f["value"] for f in sent[0]["fields"])
    assert m.SUMMARY_AT == (2, 15)   # beside the recap, and on Mondays before the 02:30 restart
    stamps = [e["timestamp"] for e in sent]
    assert json.loads((data / "watch/state.json").read_text())["summary"] == time.strftime("%F", time.localtime(h[-1]["t"])) and len(stamps) == 2


def test_status_names_the_numbers_and_a_watch_that_stopped(tmp_path):
    m = load()
    h = week(2)
    _, _, data = drive(m, tmp_path, h, start=len(h) - 2)
    out = m.status(data, now=NOW)
    assert "tick mean 23.0 (normal 23.0) ms" in out and "open: nothing" in out and "NOT running" not in out
    assert "NOT running" in m.status(data, now=NOW + 3600)


def test_history_keeps_35_days_and_a_down_world_is_written_without_being_judged(tmp_path):
    m = load()
    h = week(2) + [{"t": NOW + 300}]
    sent, _, data = drive(m, tmp_path, h, start=len(h) - 1)
    assert sent == [] and len((data / "watch/history.jsonl").read_text().splitlines()) == len(h)
    assert m.read_history(data / "watch/history.jsonl", NOW + 36 * 86400) == []


# ---- what it leans on ----

def test_the_world_still_tells_the_numbers_the_watch_reads():
    kt = HEALTH.read_text() + (ROOT / "server/src/main/platform/live/TickTimes.kt").read_text()
    for name in ("tickLagTicks", "heapAfterGcMb", "heapUsedMb", "gameQueueOldestMs", "plannerQueue", "tickMeanMs", "tickWorstMs", '"bots"'):
        assert name in kt, name
    assert "rs_world_tick_part_mean_ms" in kt


def test_the_crontab_line_and_the_commands_in_the_messages():
    m = load()
    doc = SCRIPT.read_text()
    assert "flock -n <data>/watch/lock /usr/bin/python3 /home/rooscape/rooscape-src/deploy/rooscape/health_watch.py run" in doc
    assert LINE.count("health_watch.py run") == 1
    assert m.RESTART.startswith("ssh -t toddserver '") and m.RESTART.endswith("nightly-restart.sh restart'")
    assert (m.QUIET_FROM, m.QUIET_TO) == ((2, 0), (4, 30))   # the host's maintenance window (Home Servers was told)


def test_one_look_reads_the_world_docker_and_the_log(tmp_path, monkeypatch):
    import http.server
    import os
    import stat
    import threading
    m = load()
    world = {"tickMs": 600, "people": 1, "actors": {"rl": 16}, "fightsLive": 196, "tickMeanMs": 22.8, "tickWorstMs": 52, "bots": 735, "tick": 13018,
             "coins": {"lastHour": {"inBy": {"drops": 346, "ge_bots": 16808}}}, "tickLagTicks": 0, "gameQueue": 16, "gameQueueOldestMs": 208,
             "heapUsedMb": 1484, "heapAfterGcMb": 1001, "plannerQueue": 0, "planP95Ms": 6, "rlSeats": 12, "rlSeatSteps": 137099, "rlSeatLate": 1,
             "rlSeatUnanswered": 2, "updating": False}
    metrics = ('rs_world_tick_part_mean_ms{world="6",part="pulses"} 8.5\nrs_world_tick_part_mean_ms{world="6",part="gc_pause"} 0.2\n'
               'rs_world_tick_part_worst_ms{world="6",part="pulses"} 16.5\n')

    class H(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            body = (json.dumps(world) if self.path == "/api/world" else metrics).encode()
            self.send_response(200)
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *a):
            pass

    srv = http.server.HTTPServer(("127.0.0.1", 0), H)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    port = srv.server_address[1]
    bin_dir = tmp_path / "bin"
    bin_dir.mkdir()
    docker = bin_dir / "docker"
    docker.write_text("#!/bin/sh\ncase \"$1\" in\n"
                      f"inspect) printf 'true\\t2026-12-15T18:22:13.5Z\\t{os.getpid()}\\tacademy:d2257a608\\tWORLD_ID=6\\nAGENT_HTTP_PORT={port}\\nJAVA_TOOL_OPTIONS=-Xmx6g -Xms1g\\n\\n' ;;\n"
                      "logs) echo 'a normal line'; echo '12:00:01: [BotTrade] no partner' >&2; echo 'java.lang.NullPointerException' >&2; echo '\tat core.Foo.bar(Foo.kt:1)' >&2 ;;\n"
                      "esac\n")
    docker.chmod(docker.stat().st_mode | stat.S_IEXEC)
    monkeypatch.setenv("PATH", f"{bin_dir}:{os.environ['PATH']}")
    started = 1797358933  # 2026-12-15T18:22:13Z
    s = m.look(tmp_path, "express", started + 3300, started + 3600)
    assert (s["st"], s["up"], s["img"], s["max"]) == (started, 3600, "d2257a608", 6144)
    assert (s["bots"], s["rl"], s["fights"], s["heap"], s["mean"], s["ge"], s["late"], s["seats"]) == (735, 16, 196, 1001, 22.8, 16808, 3, 12)
    assert s["parts"] == {"pulses": 8.5, "gc_pause": 0.2} and (s["errs"], s["excs"]) == (1, 1) and s["kinds"] == {"[BotTrade]": 1, "NullPointerException": 1}
    assert s["rss"] > 0 and s["thr"] >= 1 and "mem" in s and "load" in s
    assert s["wswap"] >= 0 and s["swin"] >= 0   # the game's own swap and the machine's swap read back in
    srv.shutdown()
    docker.write_text("#!/bin/sh\nexit 1\n")
    assert m.look(tmp_path, "express", 0, started) == {"t": started}   # no such container: a look with nothing in it


def test_just_up_keeps_the_watchs_crontab_line():
    # stack.sh writes rooscape's crontab again at every `just up`: it takes out the lines its `grep -v` patterns name and
    # puts its own back. None of those patterns may name the watch's line, or an update would switch the watch off.
    import re
    stack = (ROOT / "deploy/stack.sh").read_text()
    patterns = [p for line in stack.splitlines() if "crontab" in line for p in re.findall(r"grep -v '([^']+)'", line)]
    assert len(patterns) >= 6, "stack.sh no longer filters the crontab the way this guard reads it: look again"
    for p in patterns:
        assert p.replace("$w", "express") not in LINE, p
    assert "| crontab -" in stack and "crontab -l" in stack   # it keeps what it does not name (never a bare new crontab)
