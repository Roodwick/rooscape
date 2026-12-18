#!/usr/bin/env python3
"""Rooscape: the health watch. The world restarts once a week, so something has to see what slowly goes wrong between
restarts, upward or downward: memory that fills, ticks that get longer, bots that go missing, errors that pile up.

Run on toddserver as rooscape every five minutes from its crontab, out of the source folder (live at a pull, no restart):

    */5 * * * * flock -n <data>/watch/lock /usr/bin/python3 /home/rooscape/rooscape-src/deploy/rooscape/health_watch.py run >> <data>/watch/watch.log 2>&1

    health_watch.py run               one look: write it down, judge, tell Discord what changed
    health_watch.py status            the numbers now against what is normal, and what is open (sends nothing)
    health_watch.py summary [--post]  the game's health in short (posted by `run` itself every day at 02:15)
    health_watch.py sample [--post]   a made-up warning, to see its look (marked as a sample)

Upstream's own check (deploy/host/monitor.py) tells when something IS broken: the world silent, a tick past half its
length, the disk or the machine's memory nearly full. This one tells when something is on its way there. Each look is
one line in <data>/watch/history.jsonl (35 days kept). "Normal" for a number is its middle value over the first day
after each restart (uptime 1 h to 24 h), at this hour of the day where there is enough of it; "now" is its middle value
over the last hour. Nothing is judged against a normal until three hours of it exist. A finding is told once it has
held for two looks, again when it gets worse, once a day while it lasts, and once more when it is over. Every message
names what to paste to restart the world safely and what to paste in the Rooscape project to have it looked at.

One thing it does by itself (Toddwick's card, claude/03-DECISIONS.md): when the game's memory is about to run out
(EMERGENCY_HEAP of the heap still in use after a collection, for three looks) it starts nightly-restart.sh restart with
the ten-minute countdown, so players are warned and saved instead of cut off by a crash. Never between 02:00 and 04:30
(the host's own maintenance), never twice within six hours, never on a world younger than 30 minutes, and never while
<data>/watch/no-emergency-restart exists.

It reads the world's /api/world and /metrics, docker inspect and docker logs of the world's server, /proc, and writes
only under <data>/watch. The webhook is the alerts one (monitor.json, else secrets.env; never printed). Python's own
library only.
"""

from __future__ import annotations

import argparse
import calendar
import importlib.util
import json
import os
import re
import socket
import statistics
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("alert_embeds", HERE / "alert_embeds.py")
embeds = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(embeds)  # Rooscape's Discord embeds (packages/rooscape-alert-embeds)

DATA = "/home/rooscape/osrs-academy"
WORLD = "express"
EVERY_S = 300
KEEP_DAYS = 35
WARM_S = 3600            # a world younger than this is still filling up: not judged, not part of normal
FIRST_DAY_S = 24 * 3600  # normal is taken from each run's uptime WARM_S .. FIRST_DAY_S
FRESH_S = 3 * 3600       # and never from the last three hours
NEED_NORMAL = 36         # looks (three hours) before anything is judged against normal
NEED_NOW = 6             # looks of the last hour needed for "now"
SAME_HOUR = 2            # hours either side that count as the same time of day
NEED_SAME_HOUR = 24
HOLD = 2                 # looks a finding must last before it is told
CLEAR = 3                # looks without it before it is called over
REMIND_S = 24 * 3600
HEAP_WARN, HEAP_ALERT, EMERGENCY_HEAP = 0.70, 0.85, 0.92
EMERGENCY_LOOKS = 3
EMERGENCY_APART_S = 6 * 3600
EMERGENCY_WARN_S = 600
QUIET_FROM, QUIET_TO = (2, 0), (4, 30)  # local time: the host's own maintenance, no emergency restart
SWAPIN_KB_S = 256        # swap read back in, kB/s over the last hour: programs are waiting on the disk for their memory
GAME_SWAP_MB = 256       # the game's own memory out in swap: its memory cleaning would have to read it back
GAME_SWAPIN_KB_S = 64    # "gameswap" also needs swap read back in at this rate through most of the last hour
SLOW = ("tick", "worst", "lag", "gc")  # and the game slowed: game memory parked in swap alone does not hurt
MAX_UP_DAYS = 8          # past this the Monday restart was missed
SUMMARY_AT = (2, 15)     # local, every day: the game's health in short, beside the recap (Mondays: before the restart)
RESTART = "ssh -t toddserver 'sudo -iu rooscape /home/rooscape/rooscape-src/deploy/rooscape/nightly-restart.sh restart'"
STATUS = "ssh -t toddserver 'sudo -iu rooscape python3 /home/rooscape/rooscape-src/deploy/rooscape/health_watch.py status'"
ERR_LINE = re.compile(r"^\d\d:\d\d:\d\d: \[(\w{1,60})\]")         # SystemLogger's ERR lines (stderr)
EXC_LINE = re.compile(r"^(?:Exception in thread \"[^\"]*\" |Caused by: )?((?:[a-z_]\w*\.)+[A-Z]\w*(?:Exception|Error))\b")
RANK = {"note": 0, "warn": 1, "alert": 2}


# ---- one look -------------------------------------------------------------------------------------------------------

def run(*cmd: str, timeout: int = 20) -> tuple[int, str, str]:
    env = {**os.environ, "PATH": os.environ.get("PATH", "") + ":/usr/local/bin:/usr/bin:/bin:/snap/bin"}
    try:
        p = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, env=env, errors="replace")
        return p.returncode, p.stdout, p.stderr
    except (OSError, subprocess.TimeoutExpired) as e:
        return 1, "", str(e)


def fetch(url: str, timeout: int = 8) -> bytes:
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "rs-monitor"}), timeout=timeout) as r:
            return r.read(4 << 20)
    except (OSError, ValueError):
        return b""


def num(v: object, default: float = 0.0) -> float:
    try:
        return float(v)  # type: ignore[arg-type]
    except (TypeError, ValueError):
        return default


def mib(size: str) -> int:
    """MiB of a heap size as the JVM takes it (6g, 512m)."""
    m = re.fullmatch(r"(\d+)([gGmMkK]?)", size or "")
    if not m:
        return 0
    n = int(m[1])
    return {"g": n * 1024, "m": n, "k": n // 1024, "": n >> 20}[m[2].lower()]


def log_counts(text: str) -> tuple[int, int, dict]:
    """The world's stderr since the last look: its ERR lines, its exceptions, and how many of each kind."""
    errs = excs = 0
    kinds: dict[str, int] = {}
    for line in text.splitlines():
        if m := ERR_LINE.match(line):
            errs += 1
            k = "[" + m[1] + "]"
        elif m := EXC_LINE.match(line.strip()) if not line.startswith(("\tat ", "    at ")) else None:
            excs += 1
            k = m[1].rsplit(".", 1)[-1]
        else:
            continue
        kinds[k] = kinds.get(k, 0) + 1
    top = dict(sorted(kinds.items(), key=lambda kv: -kv[1])[:8])
    return errs, excs, top


def parts_of(metrics: str) -> dict:
    """The tick's parts and their mean ms over the last minute (/metrics rs_world_tick_part_mean_ms), the largest twelve."""
    out = {}
    for m in re.finditer(r'^rs_world_tick_part_mean_ms\{[^}]*part="([^"]+)"\} ([0-9.]+)$', metrics, re.M):
        out[m[1]] = float(m[2])
    return dict(sorted(out.items(), key=lambda kv: -kv[1])[:12])


def proc_of(pid: int) -> dict:
    """The server process's resident memory (MB), threads and open files; what cannot be read is left out."""
    out: dict = {}
    try:
        for line in Path(f"/proc/{pid}/status").read_text().splitlines():
            if line.startswith("VmRSS:"):
                out["rss"] = int(line.split()[1]) // 1024
            elif line.startswith("Threads:"):
                out["thr"] = int(line.split()[1])
            elif line.startswith("VmSwap:"):
                out["wswap"] = int(line.split()[1]) // 1024
    except (OSError, ValueError, IndexError):
        pass
    try:
        out["fds"] = len(os.listdir(f"/proc/{pid}/fd"))
    except OSError:
        pass
    return out


def host(data: Path) -> dict:
    out: dict = {}
    try:
        mem = {l.split(":")[0]: int(l.split()[1]) for l in Path("/proc/meminfo").read_text().splitlines() if ":" in l}
        out["mem"] = round(100 * mem["MemAvailable"] / mem["MemTotal"], 1)
        if mem.get("SwapTotal"):
            out["swap"] = round(100 * (mem["SwapTotal"] - mem["SwapFree"]) / mem["SwapTotal"], 1)
    except (OSError, KeyError, ValueError, IndexError):
        pass
    try:  # swap read back in since the machine started (kB); the rules take its rise over the last hour
        m = re.search(r"^pswpin (\d+)$", Path("/proc/vmstat").read_text(), re.M)
        if m:
            out["swin"] = int(m[1]) * os.sysconf("SC_PAGE_SIZE") // 1024
    except (OSError, ValueError):
        pass
    try:
        out["load"] = round(os.getloadavg()[1] / (os.cpu_count() or 1), 3)
    except OSError:
        pass
    try:
        m = re.search(r"some .*avg300=([0-9.]+)", Path("/proc/pressure/memory").read_text())
        if m:
            out["psi"] = float(m[1])
    except OSError:
        pass
    try:
        s = os.statvfs(data if data.is_dir() else "/")
        out["disk"] = round(100 * (s.f_blocks - s.f_bfree) / max(1, s.f_blocks - s.f_bfree + s.f_bavail), 2)
    except OSError:
        pass
    return out


def port_open(port: int) -> bool:
    try:
        with socket.create_connection(("127.0.0.1", port), timeout=4):
            return True
    except OSError:
        return False


def look(data: Path, world: str, since: float, now: float) -> dict:
    """Everything of one look, as the line history.jsonl keeps. `up` is missing when the server is not running;
    `tick` is missing when the world does not answer."""
    server = f"academy-{world}-server-1"
    s: dict = {"t": int(now)}
    rc, out, _ = run("docker", "inspect", "-f", "{{.State.Running}}\t{{.State.StartedAt}}\t{{.State.Pid}}\t{{.Config.Image}}\t"
                                                "{{range .Config.Env}}{{println .}}{{end}}", server)
    head = out.split("\n", 1)[0].split("\t")
    if rc or len(head) < 5 or head[0] != "true":
        return s
    try:
        started = calendar.timegm(time.strptime(head[1][:19], "%Y-%m-%dT%H:%M:%S"))  # Docker tells it in UTC
    except ValueError:
        return s
    s.update(st=int(started), up=int(now - started), img=head[3].rsplit(":", 1)[-1])
    env = dict(l.split("=", 1) for l in (head[4] + "\n" + out.split("\n", 1)[-1]).splitlines() if "=" in l)
    port = int(num(env.get("AGENT_HTTP_PORT")))
    if m := re.search(r"-Xmx(\d+[gGmMkK]?)", env.get("JAVA_TOOL_OPTIONS", "")):
        s["max"] = mib(m[1])
    s.update(proc_of(int(num(head[2]))))
    s.update(host(data))
    try:
        w = json.loads(fetch(f"http://127.0.0.1:{port}/api/world") or b"{}") if port else {}
    except ValueError:
        w = {}
    if isinstance(w, dict) and "tick" in w:
        actors = w.get("actors") or {}
        coins = ((w.get("coins") or {}).get("lastHour") or {}).get("inBy") or {}
        s.update(tick=int(num(w["tick"])), len=num(w.get("tickMs"), 600), mean=num(w.get("tickMeanMs")), worst=num(w.get("tickWorstMs")),
                 lag=int(num(w.get("tickLagTicks"))), people=int(num(w.get("people"))), bots=int(num(w.get("bots"))),
                 rl=int(num(actors.get("rl"))), fights=int(num(w.get("fightsLive"))), heap=int(num(w.get("heapAfterGcMb"))),
                 used=int(num(w.get("heapUsedMb"))), q=int(num(w.get("gameQueue"))), qold=int(num(w.get("gameQueueOldestMs"))),
                 plan=int(num(w.get("plannerQueue"))), planms=num(w.get("planP95Ms")), seats=int(num(w.get("rlSeats"))),
                 steps=int(num(w.get("rlSeatSteps"))), late=int(num(w.get("rlSeatLate")) + num(w.get("rlSeatUnanswered"))),
                 ge=int(num(coins.get("ge_bots"))), upd=bool(w.get("updating")))
        s["parts"] = parts_of(fetch(f"http://127.0.0.1:{port}/metrics").decode(errors="replace"))
    game = int(num(env.get("PORT") or env.get("GAME_PORT"))) or 43594 + int(num(env.get("WORLD_ID"), 6))
    s["game"] = port_open(game)
    span = int(min(max(now - since, 60), 3600)) + 5
    rc, _, err = run("docker", "logs", "--since", f"{span}s", server, timeout=40)
    if not rc:
        s["errs"], s["excs"], s["kinds"] = log_counts(err)
    s["feed"] = run("pgrep", "-f", "gamefeed.py run")[0] == 0
    return s


# ---- the history ----------------------------------------------------------------------------------------------------

def read_history(path: Path, now: float) -> list[dict]:
    out = []
    try:
        with path.open(encoding="utf-8", errors="replace") as f:
            for line in f:
                try:
                    s = json.loads(line)
                except ValueError:
                    continue
                if isinstance(s, dict) and now - KEEP_DAYS * 86400 <= num(s.get("t")) <= now:
                    out.append(s)
    except OSError:
        pass
    return out


def write_history(path: Path, history: list[dict], state: dict, now: float) -> None:
    """The new look is added to the file; once a day the file is written again without what is too old."""
    path.parent.mkdir(parents=True, exist_ok=True)
    if now - num(state.get("trimmed")) > 86400 and len(history) > 1:
        tmp = path.with_suffix(".jsonl.new")
        tmp.write_text("".join(json.dumps(s, separators=(",", ":")) + "\n" for s in history))
        tmp.replace(path)
        state["trimmed"] = now
    else:
        with path.open("a", encoding="utf-8") as f:
            f.write(json.dumps(history[-1], separators=(",", ":")) + "\n")


def mid(values: list) -> float | None:
    values = [v for v in values if v is not None]
    return statistics.median(values) if values else None


class View:
    """The history as the rules read it: this run of the world, the last hour, and what is normal."""

    def __init__(self, history: list[dict], now: float):
        self.now = now
        self.all = history
        self.last = history[-1] if history else {}
        st = self.last.get("st")
        self.run = [s for s in history if st is not None and s.get("st") == st]
        self.hour = [s for s in self.run if now - s["t"] <= 3600 + EVERY_S // 2 and s.get("up", 0) >= WARM_S and "tick" in s]
        self.normal = [s for s in history if "tick" in s and WARM_S <= s.get("up", 0) <= FIRST_DAY_S and now - s["t"] >= FRESH_S]
        hod = time.localtime(now).tm_hour + time.localtime(now).tm_min / 60

        def near(s: dict) -> bool:
            lt = time.localtime(s["t"])
            d = abs(lt.tm_hour + lt.tm_min / 60 - hod)
            return min(d, 24 - d) <= SAME_HOUR

        same = [s for s in self.normal if near(s)]
        self.ref = same if len(same) >= NEED_SAME_HOUR else self.normal
        self.judged = len(self.hour) >= NEED_NOW and len(self.normal) >= NEED_NORMAL

    def cur(self, key: str) -> float | None:
        return mid([s.get(key) for s in self.hour])

    def norm(self, key: str) -> float | None:
        return mid([s.get(key) for s in self.ref])

    def pair(self, key: str) -> tuple[float, float] | None:
        """(now, normal) when both are known and the history is long enough to judge."""
        if not self.judged:
            return None
        c, n = self.cur(key), self.norm(key)
        return None if c is None or n is None else (c, n)

    def part(self) -> tuple[str, float, float] | None:
        """The part of the tick that grew most against normal: (name, now ms, normal ms)."""
        names = {k for s in self.hour for k in (s.get("parts") or {})}
        best = None
        for k in names:
            c = mid([(s.get("parts") or {}).get(k) for s in self.hour])
            n = mid([(s.get("parts") or {}).get(k, 0.0) for s in self.ref if s.get("parts")])
            if c is None or n is None:
                continue
            if best is None or c - n > best[1] - best[2]:
                best = (k, c, n)
        return best

    def slope(self, key: str, min_span_s: float = 12 * 3600) -> float | None:
        """The number's rise a day over this run (least squares), once the run's warm looks span half a day."""
        pts = [(s["t"], s[key]) for s in self.run if s.get("up", 0) >= WARM_S and s.get(key) is not None]
        if len(pts) < 24 or pts[-1][0] - pts[0][0] < min_span_s:
            return None
        mx, my = sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts)
        den = sum((p[0] - mx) ** 2 for p in pts)
        return 86400 * sum((p[0] - mx) * (p[1] - my) for p in pts) / den if den else None

    def per_s(self, key: str) -> float | None:
        """A counter's rise a second over the last hour; None when unknown or when it went back (the machine restarted)."""
        pts = [(s["t"], s[key]) for s in self.hour if s.get(key) is not None]
        if len(pts) < 2 or pts[-1][0] <= pts[0][0] or pts[-1][1] < pts[0][1]:
            return None
        return (pts[-1][1] - pts[0][1]) / (pts[-1][0] - pts[0][0])

    def steady(self, key: str, at_least: float) -> float | None:
        """A counter's rise a second over the last hour, when it rose at that rate or more between at least two in three
        of the hour's looks (not one burst); None otherwise, when the hour is short or the counter went back."""
        pts = [(s["t"], s[key]) for s in self.hour if s.get(key) is not None]
        if len(pts) < NEED_NOW or pts[-1][0] <= pts[0][0] or any(b[1] < a[1] for a, b in zip(pts, pts[1:])):
            return None
        steps = [(b[1] - a[1]) / (b[0] - a[0]) for a, b in zip(pts, pts[1:]) if b[0] > a[0]]
        if not steps or 3 * sum(x >= at_least for x in steps) < 2 * len(steps):
            return None
        return (pts[-1][1] - pts[0][1]) / (pts[-1][0] - pts[0][0])

    def rate(self, key: str, of: list[dict]) -> float | None:
        """The number's sum an hour over the looks given."""
        vals = [s[key] for s in of if s.get(key) is not None]
        return 3600 / EVERY_S * sum(vals) / len(vals) if vals else None


# ---- the rules ------------------------------------------------------------------------------------------------------

def finding(key: str, level: str, title: str, text: str) -> dict:
    return {"key": key, "level": level, "title": title, "text": text}


def pct(c: float, n: float) -> str:
    return f"{100 * (c - n) / n:+.0f}%" if n else "new"


def days(d: float) -> str:
    return f"{d * 24:.0f} hours" if d < 2 else f"{d:.0f} days"


def judge(v: View, known: set | None = None) -> list[dict]:
    """What is drifting, from the history alone."""
    out: list[dict] = []
    last, add = v.last, lambda *a: out.append(finding(*a))
    if "up" not in last or "tick" not in last:
        return out  # down or silent: upstream's check and health.sh tell and act on that

    # memory: the heap left after a collection is what the game really holds
    heap, top = v.cur("heap") or last.get("heap"), last.get("max") or 0
    if heap and top:
        share, rise = heap / top, v.slope("heap")
        ahead = (HEAP_ALERT * top - heap) / rise if rise and rise > 1 else None
        how = f"The game holds {heap:,.0f} MB of its {top:,} MB after cleaning up ({100 * share:.0f}%)"
        if rise is not None:
            how += f", {'rising' if rise > 0 else 'falling'} about {abs(rise):,.0f} MB a day"
        if share >= HEAP_ALERT:
            add("heap", "alert", "Game memory is nearly full", how + ". A restart is needed soon.")
        elif share >= HEAP_WARN:
            add("heap", "warn", "Game memory is filling up", how + (f"; at this rate it is nearly full in {days(ahead)}." if ahead and ahead < 30 else "."))
        elif ahead is not None and ahead < 4:
            add("heap", "warn", "Game memory is growing fast", how + f"; at this rate it is nearly full in {days(ahead)}, before a week is over.")
    rss = v.cur("rss")
    if rss and top and rss > top + 3072:
        add("rss", "warn", "The game process uses more memory than its heap explains",
            f"The whole process holds {rss:,.0f} MB; its heap can be {top:,} MB at most. Memory outside the heap is growing.")
    if (p := v.pair("thr")) and p[0] >= max(p[1] * 1.5, p[1] + 150):
        add("threads", "alert" if p[0] >= p[1] * 3 else "warn", "The game is piling up threads", f"{p[0]:.0f} threads now, normally {p[1]:.0f} ({pct(*p)}).")
    if (p := v.pair("fds")) and p[0] >= max(p[1] * 2, p[1] + 500):
        add("files", "warn", "The game keeps more and more files or connections open", f"{p[0]:.0f} open now, normally {p[1]:.0f} ({pct(*p)}).")

    # the game's speed
    length = last.get("len") or 600
    if p := v.pair("mean"):
        c, n = p
        if c >= max(n * 1.6, n + 15):
            part = v.part()
            where = f" Grown most: {part[0]} ({part[2]:.1f} to {part[1]:.1f} ms)." if part and part[1] - part[2] >= 2 else ""
            add("tick", "alert" if c >= max(n * 2.5, n + 60) else "warn", "The game is getting slower",
                f"A tick takes {c:.0f} ms of work now, normally {n:.0f} ms ({pct(c, n)}); players feel it once it nears {length:.0f} ms.{where}")
    if (p := v.pair("worst")) and p[0] >= max(p[1] * 2, 150):
        add("worst", "warn", "Single ticks are running long", f"The slowest tick of a minute is {p[0]:.0f} ms now, normally {p[1]:.0f} ms.")
    lagged = [s for s in v.hour if s.get("lag", 0) > 0]
    if v.hour and len(lagged) >= 3:
        add("lag", "warn", "The game is dropping ticks", f"Ticks were lost to slow ticks at {len(lagged)} of the last {len(v.hour)} looks (players see short freezes).")
    gc = mid([(s.get("parts") or {}).get("gc_pause") for s in v.hour])
    if gc is not None and gc >= 5:
        add("gc", "warn", "Memory cleaning is slowing the game", f"Cleaning pauses take {gc:.1f} ms of every tick on average.")
    if (c := v.cur("qold")) is not None and c >= 2000 and v.hour:
        add("queue", "warn", "Work is waiting for the game thread", f"The oldest waiting job has waited {c / 1000:.1f} s (middle value of the last hour).")
    if (p := v.pair("plan")) and p[0] >= max(p[1] * 3, 50):
        add("planner", "warn", "Bot route planning is backing up", f"{p[0]:.0f} routes waiting now, normally {p[1]:.0f}.")

    # bots: fewer is as much a sign as more
    if (p := v.pair("bots")) and p[1] >= 20:
        c, n = p
        if c <= n * 0.9:
            add("bots", "alert" if c <= n * 0.75 else "warn", "Bots are going missing", f"{c:.0f} bots online now, normally {n:.0f} at this point ({pct(c, n)}).")
        elif c >= n * 1.25:
            add("bots", "warn", "There are more bots than normal", f"{c:.0f} bots online now, normally {n:.0f} ({pct(c, n)}).")
    if (p := v.pair("rl")) and p[1] >= 4 and p[0] <= p[1] * 0.5:
        add("trained", "warn", "Trained bots are going missing", f"{p[0]:.0f} trained bots online now, normally {p[1]:.0f}.")
    if (p := v.pair("fights")) and p[1] >= 20 and p[0] <= p[1] * 0.4:
        add("fights", "warn", "Far fewer fights are going on", f"{p[0]:.0f} fights now, normally {p[1]:.0f}: bots may be standing idle.")
    # "ge" (coins the bots paid people for their sell offers) is shown, never judged: it is 0 whenever nobody sells to
    # the bots, so a quiet hour looked like bots that stopped trading (Toddwick, 2026-12-16: drop the warning)
    if (p := v.pair("seats")) and p[1] >= 2 and p[0] == 0:
        add("seats", "warn", "Trained bots have lost their seats", f"No bot is seated with the trained-bot server now, normally {p[1]:.0f}.")
    if len(v.hour) >= NEED_NOW and v.hour[-1].get("steps", 0) - v.hour[0].get("steps", 0) > 1000:
        late = v.hour[-1].get("late", 0) - v.hour[0].get("late", 0)
        share = late / (v.hour[-1]["steps"] - v.hour[0]["steps"])
        if share >= 0.02:
            add("seatlate", "warn", "Trained bots are getting their moves late", f"{100 * share:.0f}% of their moves in the last hour came late or not at all.")

    # the log
    if v.judged:
        c, n = v.rate("errs", v.hour), v.rate("errs", v.ref)
        ce, ne = v.rate("excs", v.hour), v.rate("excs", v.ref)
        if c is not None and n is not None:
            c, n = c + (ce or 0), n + (ne or 0)
            if c >= max(n * 3, n + 30):
                kinds: dict[str, int] = {}
                for s in v.hour:
                    for k, x in (s.get("kinds") or {}).items():
                        kinds[k] = kinds.get(k, 0) + x
                top3 = ", ".join(f"{k} {x}" for k, x in sorted(kinds.items(), key=lambda kv: -kv[1])[:3])
                add("errors", "alert" if c >= max(n * 10, n + 300) else "warn", "The game log is filling with errors",
                    f"About {c:.0f} errors an hour now, normally {n:.0f}." + (f" Most: {top3}." if top3 else ""))
    if known is not None and v.hour:
        fresh: dict[str, int] = {}
        for s in v.hour:
            for k, x in (s.get("kinds") or {}).items():
                if k not in known:
                    fresh[k] = fresh.get(k, 0) + x
        new = {k: x for k, x in fresh.items() if x >= 5}
        if new:
            add("newerror", "note", "A new kind of error is in the game log",
                "Not seen before: " + ", ".join(f"{k} ({x} in the last hour)" for k, x in sorted(new.items(), key=lambda kv: -kv[1])[:4]) + ".")

    # the machine
    if (c := v.cur("psi")) is not None and c >= 5:
        add("pressure", "warn", "The machine is short of memory", f"Programs waited for memory {c:.0f}% of the last five minutes.")
    # swap is judged by what hurts: memory read back in, and the game's own memory out in swap. How full the swap is
    # says little: it is the whole machine's (other games, builds) and idle pages stay there for days (Toddwick,
    # 2026-12-17: judge real swapping only)
    if (c := v.per_s("swin")) is not None and c >= SWAPIN_KB_S and len(v.hour) >= NEED_NOW:
        add("swap", "warn", "The machine is swapping", f"Memory is being read back in from swap at {c:,.0f} kB/s over the last hour"
            f" ({c * 3600 / 1024:,.0f} MB in all): programs are waiting on the disk for it.")
    # the game's memory in swap is told only when it hurts: swap read back in through most of the hour while the game
    # is slow (Toddwick, 2026-12-18: 308 MB in swap with ticks at 23 ms and no lost tick is no problem)
    slow = [f["key"] for f in out if f["key"] in SLOW]
    if slow and (c := v.cur("wswap")) is not None and c >= GAME_SWAP_MB and (r := v.steady("swin", GAME_SWAPIN_KB_S)) is not None:
        add("gameswap", "warn", "Swap is slowing the game", f"{c:,.0f} MB of the game server's memory is out in swap and the machine"
            f" read swap back in at {r:,.0f} kB/s through the last hour, while the game is slow ({', '.join(slow)}):"
            " the game is waiting on the disk for its own memory.")
    if (p := v.pair("load")) and p[0] >= max(p[1] * 3, 0.5):
        add("load", "warn", "The machine is busier than normal", f"Load is {100 * p[0]:.0f}% of the cores now, normally {100 * p[1]:.0f}%.")
    disk, rise = last.get("disk"), v.slope("disk", 3 * 86400)
    if disk is not None and rise and rise > 0 and (90 - disk) / rise < 30:
        add("disk", "warn", "The disk is filling", f"{disk:.0f}% used, rising {rise:.2f} points a day: 90% in about {days((90 - disk) / rise)}.")

    # what used to work in this run and stopped
    for key, title, text in (("game", "The game port stopped taking connections", "Port of the game on the server itself: no answer, while the world still ticks."),
                             ("feed", "The game feed poster is not running", "Nothing is posting to #game-feed (gamefeed.py is started every minute from the crontab).")):
        recent = [s.get(key) for s in v.run[-3:]]
        if len(recent) == 3 and not any(recent) and any(s.get(key) for s in v.all[:-3]):
            add(key, "warn", title, text)
    if last["up"] > MAX_UP_DAYS * 86400:
        add("uptime", "warn", "The weekly restart did not happen", f"The game has run {last['up'] / 86400:.1f} days without a restart; Monday's was missed.")
    return out


def emergency(v: View, state: dict, data: Path) -> str:
    """Why the world must be restarted now ("" when it need not): its memory about to run out, and nothing forbids it."""
    looks = v.run[-EMERGENCY_LOOKS:]
    if len(looks) < EMERGENCY_LOOKS or any(not s.get("max") or s.get("heap", 0) < EMERGENCY_HEAP * s["max"] for s in looks):
        return ""
    last, lt = v.last, time.localtime(v.now)
    if (data / "watch/no-emergency-restart").exists() or last.get("upd") or last.get("up", 0) < 1800:
        return ""
    if QUIET_FROM <= (lt.tm_hour, lt.tm_min) < QUIET_TO or v.now - num(state.get("emergency")) < EMERGENCY_APART_S:
        return ""
    return f"The game held {last['heap']:,} MB of its {last['max']:,} MB after cleaning up for {EMERGENCY_LOOKS} looks in a row"


# ---- telling --------------------------------------------------------------------------------------------------------

def fmt_rate(r: float | None) -> str:
    return "?" if r is None else f"{r:,.0f}"


def vitals(v: View) -> str:
    """The numbers in one block, for pasting in the Rooscape project."""
    s = v.last
    if "up" not in s:
        return "The game server is not running."
    if "tick" not in s:
        return f"The game server runs ({s['up'] / 3600:.1f} h) but does not answer."

    def both(key: str, fmt: str = "{:.0f}") -> str:
        c, n = v.cur(key), v.norm(key) if v.judged else None
        c = s.get(key) if c is None else c
        return ("?" if c is None else fmt.format(c)) + (f" (normal {fmt.format(n)})" if n is not None else "")

    rise = v.slope("heap")
    lines = [f"Rooscape health watch, {time.strftime('%a %d %b %H:%M', time.localtime(v.now))}; up {s['up'] / 86400:.1f} days on {s.get('img', '?')}",
             f"tick mean {both('mean', '{:.1f}')} ms of {s.get('len', 600):.0f}, worst {both('worst')}, lag looks {sum(1 for x in v.hour if x.get('lag'))}/{len(v.hour)}",
             f"heap after GC {both('heap')} of {s.get('max', 0)} MB" + (f", {rise:+.0f} MB/day" if rise is not None else "") + f"; process {both('rss')} MB, threads {both('thr')}, files {both('fds')}",
             f"bots {both('bots')}, trained {both('rl')}, fights {both('fights')}, people {s.get('people', 0)}, seats {both('seats')}, GE coins bots paid people/h {both('ge')}",
             f"errors/h {(v.rate('errs', v.hour) or 0) + (v.rate('excs', v.hour) or 0):.0f}" + (f" (normal {(v.rate('errs', v.ref) or 0) + (v.rate('excs', v.ref) or 0):.0f})" if v.judged else ""),
             f"machine: memory free {both('mem')}%, swap {both('swap')}%, swap in {fmt_rate(v.per_s('swin'))} kB/s, game in swap {both('wswap')} MB, load {both('load', '{:.2f}')}/core, pressure {both('psi', '{:.1f}')}, disk {both('disk')}%"]
    part = v.part() if v.judged else None
    if part and part[1] - part[2] >= 1:
        lines.append(f"tick part grown most: {part[0]} {part[2]:.1f} -> {part[1]:.1f} ms")
    if not v.judged:
        lines.append(f"normal not known yet ({len(v.normal)} of {NEED_NORMAL} looks)")
    return "\n".join(lines)


def changes(found: list[dict], state: dict, now: float) -> tuple[list[dict], list[dict]]:
    """What to tell now: (findings new, worse or due a reminder; findings that are over). Keeps the open ones in state."""
    seen, is_open = state.setdefault("seen", {}), state.setdefault("open", {})
    tell, over = [], []
    by_key = {f["key"]: f for f in found}
    for key, f in by_key.items():
        seen[key] = seen.get(key, 0) + 1
        o = is_open.get(key)
        if o is None:
            if seen[key] >= HOLD:
                is_open[key] = {"level": f["level"], "since": now, "told": now, "title": f["title"], "gone": 0}
                tell.append(f)
            continue
        o["gone"], o["title"] = 0, f["title"]
        if RANK[f["level"]] > RANK[o["level"]] or now - o["told"] >= REMIND_S:
            if RANK[f["level"]] <= RANK[o["level"]]:
                f = {**f, "again": now - o["since"]}
            o.update(level=max(f["level"], o["level"], key=RANK.get), told=now)
            tell.append(f)
        elif RANK[f["level"]] < RANK[o["level"]]:
            o["level"] = f["level"]
    for key in [k for k in seen if k not in by_key]:
        del seen[key]
    for key in [k for k in is_open if k not in by_key]:
        o = is_open[key]
        o["gone"] += 1
        if o["gone"] >= CLEAR or o["level"] == "note":  # a note is told once and not followed
            if o["level"] != "note":
                over.append({"key": key, "title": o["title"], "for": now - o["since"]})
            del is_open[key]
    return tell, over


def span(seconds: float) -> str:
    return f"{seconds / 60:.0f} minutes" if seconds < 5400 else f"{seconds / 3600:.0f} hours" if seconds < 172800 else f"{seconds / 86400:.0f} days"


DOT = {"note": "🔵", "warn": "🟠", "alert": "🔴"}


def code(text: str) -> str:
    return "```\n" + text.replace("```", "'''")[:980] + "\n```"


def card(tell: list[dict], over: list[dict], v: View, site: str, sample: bool = False) -> dict:
    """One embed: what drifts, what is over, and what to paste."""
    worst = max((f["level"] for f in tell), key=RANK.get, default="")
    fields = [(f"{DOT[f['level']]} {f['title']}" + (f" (still, {span(f['again'])})" if f.get("again") else ""), f["text"]) for f in tell[:10]]
    fields += [(f"✅ Over: {o['title']}", f"Back to normal after {span(o['for'])}.") for o in over[:6]]
    if tell:
        todo = {"alert": "Restart the game soon. This line warns players for 3 minutes, saves everyone and restarts:",
                "warn": "Nothing breaks yet. If it keeps growing, this line warns players for 3 minutes, saves everyone and restarts:",
                "note": "Nothing to do now. To restart safely if it turns into a problem:"}[worst]
        fields.append(("What you can do", todo + "\n" + code(RESTART)))
        fields.append(("To have it looked at, paste this in the Rooscape project", code(vitals(v) + "\nopen: " + ", ".join(f"{f['key']} ({f['level']})" for f in tell))))
    if not tell:
        title, colour, picture = "Health watch: back to normal", embeds.GREEN, "fixed"
    else:
        title = "Health watch: " + (tell[0]["title"] if len(tell) == 1 else f"{len(tell)} things are drifting")
        colour = {"alert": embeds.RED, "warn": embeds.ORANGE, "note": embeds.BLUE}[worst]
        picture = "problem"
    return embeds.embed(("SAMPLE: " if sample else "") + title, colour, site, fields=fields, picture=picture, footer="Rooscape health watch")


def emergency_card(why: str, v: View, site: str) -> dict:
    return embeds.embed("Health watch: restarting the game now, its memory is about to run out", embeds.RED, site,
                        description=f"{why}. Players get the 10-minute countdown and are saved; the game is back a few minutes after it ends. "
                                    "Without this it would crash with no warning.",
                        fields=[("To have it looked at, paste this in the Rooscape project", code(vitals(v) + "\nemergency restart started")),
                                ("To switch this off", "Create the file watch/no-emergency-restart in the data folder (ask in the Rooscape project).")],
                        picture="problem", footer="Rooscape health watch")


def summary_card(v: View, state: dict, site: str) -> dict:
    """The game's health in short, every day: this run's first warm day against its last hour."""
    first = [s for s in v.run if WARM_S <= s.get("up", 0) <= FIRST_DAY_S and "tick" in s]

    def row(name: str, key: str, fmt: str = "{:,.0f}", unit: str = "") -> tuple:
        a, b = mid([s.get(key) for s in first]), v.cur(key)
        if a is None or b is None:
            return (name, "not enough looks", True)
        return (name, f"{fmt.format(a)} → {fmt.format(b)}{unit}" + (f" ({pct(b, a)})" if a else ""), True)

    up = v.last.get("up", 0)
    is_open = state.get("open", {})
    fields = [row("Tick (work per tick)", "mean", "{:.1f}", " ms"), row("Game memory after cleaning", "heap", unit=" MB"),
              row("Process memory", "rss", unit=" MB"), row("Bots", "bots"), row("Trained bots", "rl"), row("Threads", "thr"),
              ("Errors an hour", f"{(v.rate('errs', first) or 0) + (v.rate('excs', first) or 0):.0f} → {(v.rate('errs', v.hour) or 0) + (v.rate('excs', v.hour) or 0):.0f}", True),
              ("Open now", ", ".join(o["title"] for o in is_open.values()) or "Nothing", False)]
    return embeds.embed("Health watch: daily health", embeds.GREEN if not is_open else embeds.ORANGE, site,
                        description=f"The game has run {up / 86400:.1f} days since its last restart. Its first day after the restart against the last hour:",
                        fields=fields, picture="daily", footer="Rooscape health watch")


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


def site_of(data: Path) -> str:
    try:
        return embeds.site_of(str(json.loads((data / "monitor.json").read_text()).get("name") or ""))
    except (OSError, ValueError):
        return ""


def post(hook: str, one: dict) -> bool:
    """True when Discord took it. Never says the address."""
    if not embeds.is_discord(hook):
        print("watch: no Discord webhook: nothing sent")
        return False
    req = urllib.request.Request(hook, embeds.payload(one), {"Content-Type": "application/json", "User-Agent": "rs-monitor"})
    try:
        with urllib.request.urlopen(req, timeout=15):
            return True
    except urllib.error.HTTPError as e:
        print(f"watch: Discord did not take it ({e.code})")
    except Exception as e:  # noqa: BLE001 - the address is a secret: the kind of failure only
        print(f"watch: Discord did not take it ({type(e).__name__})")
    return False


def restart_now(data: Path) -> None:
    """nightly-restart.sh restart with the ten-minute countdown, on its own (this run ends long before it does)."""
    env = {**os.environ, "ROOSCAPE_WARN_S": str(EMERGENCY_WARN_S), "ROOSCAPE_DATA": str(data),
           "ROOSCAPE_WARN_LINE": "emergency maintenance: the game needs a restart. Your progress is saved. Back in about 5 minutes."}
    with open(data / "watch/emergency.log", "a") as log:
        subprocess.Popen(["bash", str(HERE / "nightly-restart.sh"), "restart"], env=env, stdout=log, stderr=log, stdin=subprocess.DEVNULL, start_new_session=True)


# ---- the commands ---------------------------------------------------------------------------------------------------

def load_state(path: Path) -> dict:
    try:
        s = json.loads(path.read_text())
        return s if isinstance(s, dict) else {}
    except (OSError, ValueError):
        return {}


def save_state(path: Path, state: dict) -> None:
    tmp = path.with_suffix(".json.new")
    tmp.write_text(json.dumps(state) + "\n")
    tmp.replace(path)


def learn(state: dict, v: View) -> set | None:
    """The kinds of error seen so far. For the watch's first day every kind is learned quietly; after that a new kind
    is told once (judge) and then known. None while still learning."""
    known = set(state.setdefault("kinds", []))
    state.setdefault("learning", v.now)
    learning = v.now - state["learning"] < 86400
    if learning:
        state["kinds"] = sorted(known | set(v.last.get("kinds") or {}))[:500]
        return None
    return known


def run_once(data: Path, world: str, now: float | None = None, sample: dict | None = None, send=post, restart=restart_now) -> int:
    now = time.time() if now is None else now
    watch = data / "watch"
    watch.mkdir(parents=True, exist_ok=True)
    state = load_state(watch / "state.json")
    history = read_history(watch / "history.jsonl", now)
    history.append(sample if sample is not None else look(data, world, num(state.get("at"), now - EVERY_S), now))
    write_history(watch / "history.jsonl", history, state, now)
    state["at"] = now
    v = View(history, now)
    known = learn(state, v)
    found = judge(v, known)
    tell, over = changes(found, state, now)
    hook, site = webhook(data), site_of(data)
    if why := emergency(v, state, data):
        state["emergency"] = now
        print(f"{time.strftime('%F %T', time.localtime(now))} emergency restart: {why}")
        send(hook, emergency_card(why, v, site))
        restart(data)
    if tell or over:
        print(f"{time.strftime('%F %T', time.localtime(now))} " + "; ".join([f"{f['level']} {f['key']}: {f['text']}" for f in tell] + [f"over {o['key']}" for o in over]))
        if not send(hook, card(tell, over, v, site)):
            for f in tell:  # told again at the next look
                state["open"].get(f["key"], {})["told"] = 0
        elif any(f["key"] == "newerror" for f in tell):
            state["kinds"] = sorted(set(state.get("kinds", [])) | {k for s in v.hour for k in (s.get("kinds") or {})})[:500]
    lt = time.localtime(now)
    day = time.strftime("%F", lt)
    # until QUIET_TO if Discord does not take it; on Mondays the 02:15 look is before the restart, the run that is ending
    if SUMMARY_AT <= (lt.tm_hour, lt.tm_min) < QUIET_TO and state.get("summary") != day and v.last.get("up", 0) >= WARM_S and "tick" in v.last:
        if send(hook, summary_card(v, state, site)):
            state["summary"] = day
    save_state(watch / "state.json", state)
    return 0


def status(data: Path, now: float | None = None) -> str:
    now = time.time() if now is None else now
    state = load_state(data / "watch/state.json")
    v = View(read_history(data / "watch/history.jsonl", now), now)
    if not v.all:
        return "The watch has not looked yet."
    old = now - v.last["t"]
    lines = [vitals(v), "", f"last look {span(old)} ago" + ("  (the watch is NOT running: its crontab line?)" if old > 3 * EVERY_S else "")]
    is_open = state.get("open", {})
    lines += [f"open: {o['level']:<5} {k}: {o['title']} (for {span(now - o['since'])})" for k, o in is_open.items()] or ["open: nothing"]
    lines += [f"now:  {f['level']:<5} {f['key']}: {f['text']}" for f in judge(v, None)]
    return "\n".join(lines)


def sample_view(now: float) -> View:
    history = []
    for i in range(12 * 30):
        t = now - (12 * 30 - 1 - i) * EVERY_S
        up = 3 * 86400 + i * EVERY_S
        history.append({"t": int(t), "st": int(now - 4 * 86400), "up": up, "img": "sample", "max": 6144, "tick": i, "len": 600, "mean": 24 + i * 0.1,
                        "worst": 60, "lag": 0, "people": 3, "bots": 735 - i // 3, "rl": 16, "fights": 190, "heap": 1000 + i * 9, "used": 2000,
                        "rss": 5200, "thr": 341, "fds": 900, "seats": 12, "ge": 16000, "errs": 1, "excs": 0, "mem": 62, "swap": 40, "load": 0.05,
                        "psi": 0.0, "disk": 5.0, "parts": {"pulses": 8.5 + i * 0.05}})
    return View(history, now)


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Rooscape's health watch")
    ap.add_argument("mode", choices=["run", "status", "summary", "sample"])
    ap.add_argument("--post", action="store_true", help="summary, sample: send it to Discord (otherwise printed)")
    ap.add_argument("--data", default=os.environ.get("ROOSCAPE_DATA", DATA))
    ap.add_argument("--world", default=os.environ.get("ROOSCAPE_WORLD", WORLD))
    o = ap.parse_args(argv)
    data, now = Path(o.data), time.time()
    if o.mode == "run":
        return run_once(data, o.world)
    if o.mode == "status":
        print(status(data))
        return 0
    if o.mode == "summary":
        one = summary_card(View(read_history(data / "watch/history.jsonl", now), now), load_state(data / "watch/state.json"), site_of(data))
    else:
        tell = [finding("heap", "warn", "Game memory is growing fast", "The game holds 4,230 MB of its 6,144 MB after cleaning up (69%), rising about 2,592 MB a day; "
                        "at this rate it is nearly full in 9 hours, before a week is over."),
                finding("bots", "warn", "Bots are going missing", "615 bots online now, normally 735 at this point (-16%).")]
        one = card(tell, [], sample_view(now), site_of(data), sample=True)
    if o.post:
        return 0 if post(webhook(data), one) else 1
    print(json.dumps(one, indent=1, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
