#!/usr/bin/env python3
"""Rooscape: what upstream has that Rooscape has not, and whether Rooscape's own changes still go on top of it.

Run on toddserver as rooscape, once a day from its crontab (claude/05-UPSTREAM-UPDATES.md):

    python3 deploy/rooscape/upstream-check.py --post

It never touches the checkout it is run from, the worlds or their data. It keeps a clone of its own in --work
(~/upstream-check), fetches upstream's main there, and for the commit this checkout is at (Rooscape's changes on an
upstream base):

  1. lists upstream's commits past that base;
  2. rebases Rooscape's changes onto upstream's newest commit in a scratch worktree. Where that conflicts it finds the
     first upstream commit the conflict comes with, and which of Rooscape's changes and files it is in;
  3. runs the guard tests on the rebased tree (the furthest one that rebases cleanly), each suite in a container that
     sees only a copy of that tree: upstream's new code is not trusted before it is read;
  4. writes report.txt and report.json in --work and, with --post, sends the report to the Discord webhook the host's
     monitor uses (<data_dir>/monitor.json alerts.discord_webhook, else secrets.env ALERT_DISCORD_WEBHOOK). The webhook
     is read there and nowhere printed. When upstream has something new, the last message is a fenced block to paste
     into the Rooscape Claude project, so Claude manages the update by the project's rules.

A commit is "ready" when Rooscape's changes rebase onto it cleanly and the guard tests pass there; "needs a managed
merge" when a change of Rooscape's conflicts with it or a guard test fails. Nothing is installed by this script.

    --inventory    Rooscape's own changes as a table (markdown), and stop
    --tests LIST   suites to run: all (default), none, or some of deploy,web,wiki,client,server
    --sandbox      docker (default) or none (the suites run on this machine itself: a throwaway machine only)
"""
import argparse
import fcntl
import importlib.util
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

UPSTREAM = "https://github.com/DJuboor/osrs-academy.git"
HERE = Path(__file__).resolve().parents[2]

# The guard tests: every suite a change of Rooscape's has a test in. {name: (image, shell command run in the tree)}
# Every test_rooscape_*.py in deploy/, web/ and wiki/tests/ is run: a new change's test is picked up by its name alone
PY = "ghcr.io/astral-sh/uv:python3.12-bookworm-slim"
SUITES = {
    "deploy": (PY, "uv run -q --with pyyaml --with pytest pytest -q -p no:cacheprovider deploy/test_config.py deploy/test_client_files.py"
                   " deploy/test_rooscape_*.py"),
    "web": (PY, "cd web && uv run -q pytest -q -p no:cacheprovider test_serve.py test_rooscape_*.py"),
    "wiki": (PY, "cd wiki && uv run -q pytest -q -p no:cacheprovider tests/test_rooscape_*.py"),
    "client": ("maven:3-eclipse-temurin-17", "cd client && mvn -q -B -Dmaven.repo.local=/cache/m2 package"),
    "server": ("maven:3-eclipse-temurin-11", "cd server && MAVEN_OPTS=-Xmx5g mvn -q -B -Dmaven.repo.local=/cache/m2 test"
                                             " -Dtest='Rooscape*Test' -Dsurefire.failIfNoSpecifiedTests=false"),
}


def run(*cmd, cwd=None, check=True, timeout=None, env=None):
    p = subprocess.run([str(c) for c in cmd], cwd=cwd, text=True, capture_output=True, timeout=timeout, env=env)
    if check and p.returncode:
        raise RuntimeError(f"{' '.join(str(c) for c in cmd[:4])}...: {(p.stderr or p.stdout).strip()[-400:]}")
    return p


class Check:
    def __init__(self, work: Path, src: Path, upstream: str):
        self.work, self.src, self.upstream = work, src, upstream
        self.repo = work / "repo"

    def git(self, *a, cwd=None, check=True):
        p = run("git", "-c", "user.name=upstream-check", "-c", "user.email=upstream-check@rooscape.invalid", "-c", "advice.detachedHead=false",
                "-c", "core.hooksPath=/dev/null", *a, cwd=cwd or self.repo, check=check, env={**os.environ, "GIT_EDITOR": "true", "LC_ALL": "C"})
        return p.stdout.strip() if check else p

    def fetch(self):
        if not (self.repo / "HEAD").is_file() and not (self.repo / ".git").exists():
            self.work.mkdir(parents=True, exist_ok=True)
            run("git", "clone", "-q", "--bare", "--no-hardlinks", self.src, self.repo)
        self.git("fetch", "-q", "--no-tags", self.src, "+HEAD:refs/check/local")
        self.git("fetch", "-q", "--no-tags", self.upstream, "+refs/heads/main:refs/check/upstream")
        self.local, self.tip = self.git("rev-parse", "refs/check/local"), self.git("rev-parse", "refs/check/upstream")
        self.base = self.git("merge-base", self.local, self.tip)
        self.patches = self.git("rev-list", "--reverse", "--no-merges", f"{self.base}..{self.local}").split()

    def short(self, c):
        return self.git("rev-parse", "--short=9", c)

    def subject(self, c):
        return self.git("log", "-1", "--format=%s", c)

    def files(self, c):
        return [f for f in self.git("show", "--format=", "--name-only", "-M", c).splitlines() if f]

    def incoming(self):
        """Upstream's commits past the base, oldest first, in steps: each step is a commit of upstream's main line (what
        an update can stop at) with the commits a merge brought in. [(step, [commits])]"""
        line = self.git("rev-list", "--reverse", "--first-parent", f"{self.base}..{self.tip}").split()
        steps, prev = [], self.base
        for s in line:
            inside = self.git("rev-list", "--reverse", "--no-merges", f"{prev}..{s}").split()
            steps.append((s, inside or [s]))
            prev = s
        return steps

    def trial(self, onto: str, through: bool = False):
        """Rooscape's changes rebased onto `onto` in a scratch worktree. -> (tree or None, [(change, [files])] in conflict).
        through: after a conflict, take Rooscape's side of the files and go on, to name every change that conflicts (the
        tree is then not one to test)."""
        wt = self.work / "trial"
        self.git("worktree", "remove", "--force", wt, check=False)
        shutil.rmtree(wt, ignore_errors=True)
        self.git("worktree", "prune")
        self.git("worktree", "add", "-q", "--detach", wt, self.local)
        conflicts = []
        try:
            p = self.git("rebase", "-q", "--onto", onto, self.base, cwd=wt, check=False)
            while p.returncode:
                stopped = self.git("rev-parse", "-q", "--verify", "REBASE_HEAD", cwd=wt, check=False).stdout.strip()
                if not stopped:
                    raise RuntimeError(f"rebase onto {onto[:9]}: {(p.stderr or p.stdout).strip()[-300:]}")
                bad = [f for f in self.git("diff", "--name-only", "--diff-filter=U", cwd=wt).splitlines() if f]
                conflicts.append((stopped, bad))
                if not through:
                    return None, conflicts
                for f in bad:
                    if self.git("checkout", "--theirs", "--", f, cwd=wt, check=False).returncode:
                        self.git("rm", "-q", "--cached", "--", f, cwd=wt, check=False)
                self.git("add", "-A", cwd=wt)
                p = self.git("rebase", "--continue", cwd=wt, check=False)
                if p.returncode and "nothing to commit" in (p.stdout + p.stderr):
                    p = self.git("rebase", "--skip", cwd=wt, check=False)
            if conflicts:
                return None, conflicts
            self.git("update-ref", "refs/check/result", self.git("rev-parse", "HEAD", cwd=wt))
            return self.git("rev-parse", "HEAD^{tree}", cwd=wt), []
        finally:
            self.git("rebase", "--abort", cwd=wt, check=False)
            self.git("worktree", "remove", "--force", wt, check=False)
            shutil.rmtree(wt, ignore_errors=True)

    def test(self, suites, sandbox: str):
        """The guard suites on refs/check/result, in a copy of the tree. -> {suite: "pass" | "FAIL: ..."}; results are
        kept by tree, so one tree is tested once."""
        tree = self.git("rev-parse", "refs/check/result^{tree}")
        memo_file = self.work / "tests.json"
        memo = json.loads(memo_file.read_text()) if memo_file.is_file() else {}
        done = memo.get(tree, {})
        todo = [s for s in suites if not done.get(s, "").startswith("pass")]
        if todo:
            copy = self.work / "tree"
            shutil.rmtree(copy, ignore_errors=True)
            run("git", "clone", "-q", "--no-hardlinks", self.repo, copy)
            self.git("fetch", "-q", self.repo, "refs/check/result", cwd=copy)
            self.git("checkout", "-q", "--detach", "FETCH_HEAD", cwd=copy)
            cache = self.work / "cache"
            cache.mkdir(exist_ok=True)
            for s in todo:
                image, cmd = SUITES[s]
                t = time.time()
                if sandbox == "docker":
                    full = ["nice", "docker", "run", "--rm", "--cap-drop", "ALL", "--security-opt", "no-new-privileges", "--memory", "8g", "--cpus", "4",
                            "--pids-limit", "4096", "-u", f"{os.getuid()}:{os.getgid()}", "-e", "HOME=/tmp", "-e", "UV_CACHE_DIR=/cache/uv",
                            "-e", "UV_PROJECT_ENVIRONMENT=/tmp/venv", "-v", f"{copy}:/app", "-v", f"{cache}:/cache", "-w", "/app", "--entrypoint", "sh", image, "-c", "unset MAVEN_CONFIG; " + cmd]
                else:
                    full = ["sh", "-c", cmd.replace("/cache/", f"{cache}/")]
                try:
                    p = run(*full, cwd=copy, check=False, timeout=3600)
                    out = (p.stdout + p.stderr).strip()
                    done[s] = "pass" if p.returncode == 0 else "FAIL: " + failed_names(out)
                    (self.work / f"test-{s}.log").write_text(out[-200000:] + "\n")
                except subprocess.TimeoutExpired:
                    done[s] = "FAIL: no answer in an hour"
                print(f"upstream-check: {s}: {done[s][:80]} ({int(time.time() - t)} s)", flush=True)
            shutil.rmtree(copy, ignore_errors=True)
            memo = {tree: done, **{k: v for k, v in list(memo.items())[:20] if k != tree}}
            memo_file.write_text(json.dumps(memo, indent=1))
        return {s: done[s] for s in suites}


def failed_names(out: str) -> str:
    """The tests a failed run names (pytest's FAILED lines, surefire's ERROR lines), else its last line."""
    names = []
    for l in out.splitlines():
        l = l.strip()
        if l.startswith("FAILED ") or l.startswith("ERROR "):
            names.append(l.split(" - ")[0].split(" ", 1)[1][:110])
        elif l.startswith("[ERROR]") and ("Test." in l or "Tests run:" in l and "FAIL" in l):
            names.append(l[7:].strip()[:110])
    names = list(dict.fromkeys(names))
    return "; ".join(names[:6]) + (f" (+{len(names) - 6} more)" if len(names) > 6 else "") if names else (out.splitlines() or ["no output"])[-1][:200]


def inventory(k: Check) -> str:
    rows = ["| # | Commit | Change | Files | + / - |", "|---|---|---|---|---|"]
    for i, c in enumerate(k.patches, 1):
        stat = k.git("show", "--format=", "--numstat", "-M", c).splitlines()
        add = sum(int(l.split("\t")[0]) for l in stat if l.split("\t")[0].isdigit())
        rem = sum(int(l.split("\t")[1]) for l in stat if l.split("\t")[1].isdigit())
        rows.append(f"| {i:04d} | {k.short(c)} | {k.subject(c).removeprefix('Rooscape: ')} | {len(stat)} | +{add} / -{rem} |")
    return (f"Rooscape's changes: {len(k.patches)} commits on upstream {k.short(k.base)} (branch at {k.short(k.local)}).\n\n" + "\n".join(rows) + "\n")


def examine(k: Check, suites, sandbox: str) -> dict:
    steps = k.incoming()
    r = {"local": k.short(k.local), "base": k.short(k.base), "tip": k.short(k.tip), "patches": len(k.patches), "steps": [],
         "tests": {}, "tested_at": None, "conflicts": [], "first_bad": None}
    odd = [k.short(c) for c in k.patches if not k.subject(c).startswith("Rooscape: ")]
    r["unnamed"] = odd
    if not steps:
        return r
    ours = {f for c in k.patches for f in k.files(c)}
    tree, conflicts = k.trial(k.tip)
    good_until = len(steps)
    if conflicts:
        # the first step of upstream's main line the conflict comes with
        good_until = 0
        for i, (s, _) in enumerate(steps[:-1]):
            if k.trial(s)[0] is None:
                break
            good_until = i + 1
        _, conflicts = k.trial(steps[good_until][0], through=True)
        r["first_bad"] = k.short(steps[good_until][0])
        r["conflicts"] = [{"change": k.subject(c).removeprefix("Rooscape: "), "commit": k.short(c), "files": f} for c, f in conflicts]
        tree = k.trial(steps[good_until - 1][0])[0] if good_until else None
    if tree and suites:
        r["tested_at"] = k.short(steps[good_until - 1][0])
        r["tests"] = k.test(suites, sandbox)
    red = any(not v.startswith("pass") for v in r["tests"].values())
    for i, (s, inside) in enumerate(steps):
        state = "after" if i > good_until else "merge" if i == good_until else "red" if red else "ready" if r["tests"] else "clean"
        for c in inside:
            r["steps"].append({"commit": k.short(c), "subject": k.subject(c), "date": k.git("log", "-1", "--format=%ad", "--date=short", c),
                               "state": state, "touches": sorted(ours & set(k.files(c)))[:6]})
    return r


def report(r: dict) -> list:
    """The report as lines of text (Discord's markdown)."""
    if not r["steps"]:
        return [f"**Rooscape upstream check: nothing new.** Upstream is at `{r['tip']}`, which Rooscape (`{r['local']}`, {r['patches']} own changes) is built on."]
    n = len(r["steps"])
    by = {s: [x for x in r["steps"] if x["state"] == s] for s in ("ready", "clean", "red", "merge", "after")}
    out = [f"**Rooscape upstream check: {n} upstream change{'s' if n != 1 else ''} waiting** (upstream `{r['tip']}`; Rooscape `{r['local']}`, "
           f"{r['patches']} own changes on `{r['base']}`). Nothing is installed until Toddwick approves."]
    tests = ", ".join(f"{s} {'ok' if v.startswith('pass') else 'FAILED'}" for s, v in r["tests"].items())

    def rows(items, note=lambda x: ""):
        return [f"`{x['commit']}` {x['date']} {x['subject'][:120]}{note(x)}" for x in items]
    touch = lambda x: f" _(touches {', '.join(x['touches'][:3])})_" if x["touches"] else ""  # noqa: E731
    if by["ready"]:
        out += ["", f"✅ **Checked compatible: {len(by['ready'])}** (Rooscape's changes rebase cleanly onto `{r['tested_at']}` and the guard tests pass there: {tests})"]
        out += rows(by["ready"], touch)
    if by["clean"]:
        out += ["", f"🟡 **Rebase cleanly, tests not run: {len(by['clean'])}**"] + rows(by["clean"], touch)
    if by["red"]:
        out += ["", f"⚠️ **Need a managed merge: {len(by['red'])}** (they rebase cleanly, but a guard test fails at `{r['tested_at']}`: {tests})"]
        out += [f"- {s}: {v[6:]}" for s, v in r["tests"].items() if not v.startswith("pass")] + rows(by["red"], touch)
    if by["merge"]:
        out += ["", f"⚠️ **Need a managed merge: {len(by['merge'])}** (a change of Rooscape's conflicts from `{r['first_bad']}` on)"]
        out += [f"- Rooscape's \"{c['change'][:90]}\" (`{c['commit']}`) in {', '.join(c['files'][:4])}" for c in r["conflicts"]]
        out += rows(by["merge"], touch)
    if by["after"]:
        out += ["", f"⏳ **Come after that merge, checked once it is done: {len(by['after'])}**"] + rows(by["after"], touch)
    if r.get("unnamed"):
        out += ["", "Note: commits on Rooscape's branch that are not named \"Rooscape: ...\": " + ", ".join(r["unnamed"])]
    return out


RULES = ("Manage this update under the Rooscape project rules: read claude/00-START-HERE.md, 01-STATE.md and 05-UPSTREAM-UPDATES.md; "
         "pull the live code; summarize what upstream changed and every conflict with my changes; strip any AI-play additions "
         "(players' AI stays out); run all guard suites on the rebased branch; package with checksums, a backup and a way back; "
         "install only after I approve, one step at a time.")


def prompt(r: dict) -> str:
    """A fenced block to paste into the Rooscape Claude project, so Claude manages the update: heads, which commits are
    checked compatible and which need a managed merge, and the rules. One Discord message (under 1900 characters),
    short commit names and Rooscape's own change names only: no upstream text, no secret. "" when nothing is new."""
    if not r or not r.get("steps"):
        return ""
    clean = lambda t: str(t).replace("`", "'")  # noqa: E731 - a backtick would end the fence
    n = len(r["steps"])
    by = {s: [x for x in r["steps"] if x["state"] == s] for s in ("ready", "clean", "red", "merge", "after")}
    span = lambda xs: f"{xs[0]['commit']}..{xs[-1]['commit']}"  # noqa: E731
    out = [f"Rooscape upstream update (daily check {time.strftime('%Y-%m-%d')}).",
           f"Upstream DJuboor/osrs-academy main: {r['base']}..{r['tip']} ({n} commit{'s' if n != 1 else ''}). "
           f"Rooscape branch rooscape at {r['local']}, {r['patches']} own changes on {r['base']}."]
    if by["ready"]:
        out.append(f"Checked compatible (rebase clean, guard tests pass at {r['tested_at']}): {len(by['ready'])}, {span(by['ready'])}.")
    if by["clean"]:
        out.append(f"Rebase cleanly, tests not run: {len(by['clean'])}, {span(by['clean'])}.")
    if by["red"]:
        bad = ", ".join(s for s, v in r["tests"].items() if not v.startswith("pass"))
        out.append(f"Need a managed merge: {len(by['red'])}, {span(by['red'])} (rebase clean, guard suites fail at {r['tested_at']}: {bad}).")
    if by["merge"] or by["after"]:
        rest = by["merge"] + by["after"]
        out.append(f"Need a managed merge: {len(rest)}, {span(rest)} (conflict from {r['first_bad']} on).")
        for c in r["conflicts"][:4]:
            out.append(f"- Rooscape change \"{clean(c['change'])[:80]}\" ({c['commit']}) in {clean(', '.join(c['files'][:3]))[:120]}")
        if len(r["conflicts"]) > 4:
            out.append(f"- and {len(r['conflicts']) - 4} more changes")
    body = "\n".join(out)[:1800 - len(RULES)] + "\n" + RULES  # the rules are never cut
    return "```text\n" + body + "\n```"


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


_spec = importlib.util.spec_from_file_location("alert_embeds", Path(__file__).resolve().parent / "alert_embeds.py")
embeds = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(embeds)  # Rooscape's Discord embeds (packages/rooscape-alert-embeds)


def cards(lines: list) -> list:
    """The report as embeds (a Discord webhook): a plain title and colour, the report's lines, and what to do; one
    embed of at most about 4000 characters each, so every message stays under Discord's 6000."""
    head = lines[0] if lines else ""
    n = re.search(r"(\d+) upstream changes? waiting", head)
    if "could not finish" in head:
        title, colour, todo = "🐟 Upstream check could not finish", embeds.RED, "Ask in the Rooscape project to look at ~/upstream-check/check.log on toddserver."
    elif n:
        merge = any("managed merge" in l for l in lines[1:])
        title = f"🐟 Upstream check: {n_of(n[1])} from OSRS Academy"
        colour = embeds.ORANGE if merge else embeds.BLUE
        todo = ("When you want them, paste the block in the next message into the Rooscape Claude project. "
                + ("Some need a merge by hand. " if merge else "All of them fit Rooscape's changes. ")
                + "Nothing is installed until you approve.")
    else:
        title, colour, todo = "🐟 Upstream check: nothing new", embeds.GREY, "Nothing to do."
    head = re.sub(r"^\*\*Rooscape upstream check: \d+ upstream changes? waiting\*\* \((.*)\)\. ", r"Upstream is at \1. ", head)
    parts, cur = [], head.replace("**", "") + "\n"
    for l in lines[1:]:
        if len(cur) + len(l) + 1 > 3900:
            parts.append(cur)
            cur = ""
        cur += l[:3890] + "\n"
    parts.append(cur)
    out = []
    for i, d in enumerate(parts):
        last = i + 1 == len(parts)
        out.append(embeds.embed(title if i == 0 else f"{title} (continued)", colour, "https://rooscape.toddhub.net", d.strip(),
                                [("What to do", todo)] if last else None, "upstream" if i == 0 else "",
                                "Rooscape upstream check · once a day"))
    return out


def n_of(n: str) -> str:
    return f"{n} new change{'' if n == '1' else 's'}"


def post(hook: str, lines: list, block: str = "") -> int:
    """The lines in messages of at most 1900 characters (a Discord webhook: as embeds, one a message), then the
    copy-paste block as a plain message of its own (a fence split over two messages would not copy as one); how many
    were sent."""
    if embeds.is_discord(hook):
        bodies = [embeds.payload(c) for c in cards(lines)]
        if block:
            bodies.append(json.dumps({"content": "To take the update, paste this into the Rooscape project:\n" + block[:1830],
                                      "allowed_mentions": {"parse": []}}).encode())
        for i, body in enumerate(bodies):
            urllib.request.urlopen(urllib.request.Request(hook, body, {"Content-Type": "application/json", "User-Agent": "rs-monitor"}), timeout=15)
            if i + 1 < len(bodies):
                time.sleep(1.2)
        return len(bodies)
    chunks, cur = [], ""
    for l in lines:
        if len(cur) + len(l) + 1 > 1900:
            chunks.append(cur)
            cur = ""
        cur += l[:1890] + "\n"
    chunks.append(cur)
    if block:
        chunks.append("To have Claude manage it, paste this into the Rooscape project:\n" + block[:1830])
    for i, c in enumerate(chunks):
        body = json.dumps({"content": c if c.strip() else "​", "allowed_mentions": {"parse": []}}).encode()
        req = urllib.request.Request(hook, body, {"Content-Type": "application/json", "User-Agent": "rs-monitor"})  # Discord refuses urllib's own
        urllib.request.urlopen(req, timeout=15)
        if i + 1 < len(chunks):
            time.sleep(1.2)
    return len(chunks)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--work", default="~/upstream-check")
    ap.add_argument("--src", default=str(HERE), help="the checkout whose commit is Rooscape's (never changed)")
    ap.add_argument("--upstream", default=UPSTREAM)
    ap.add_argument("--data", default="~/osrs-academy", help="the data_dir (monitor.json, secrets.env), for --post")
    ap.add_argument("--tests", default="all")
    ap.add_argument("--sandbox", default="docker", choices=("docker", "none"))
    ap.add_argument("--post", action="store_true")
    ap.add_argument("--inventory", action="store_true")
    a = ap.parse_args()
    work, data = Path(a.work).expanduser(), Path(a.data).expanduser()
    suites = [] if a.tests == "none" else list(SUITES) if a.tests == "all" else a.tests.split(",")
    if [s for s in suites if s not in SUITES]:
        sys.exit(f"upstream-check: suites are {', '.join(SUITES)}")
    work.mkdir(parents=True, exist_ok=True)
    lock = open(work / "lock", "w")
    try:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError:
        sys.exit("upstream-check: another check is running")
    k = Check(work, Path(a.src).expanduser(), a.upstream)
    try:
        k.fetch()
        if a.inventory:
            print(inventory(k))
            return 0
        r = examine(k, suites, a.sandbox)
        lines, block = report(r), prompt(r)
        (work / "report.json").write_text(json.dumps(r, indent=1) + "\n")
    except Exception as e:  # the report says so: a check that died silently would read as "nothing new"
        lines = [f"**Rooscape upstream check could not finish:** {type(e).__name__}: {str(e)[:500]}", "See ~/upstream-check/check.log on toddserver."]
        r, block = None, ""
    (work / "report.txt").write_text("\n".join(lines + ([block] if block else [])) + "\n")
    print("\n".join(lines + ([block] if block else [])))
    if a.post:
        hook = webhook(data)
        if not hook:
            print("upstream-check: no Discord webhook in monitor.json or secrets.env: not posted")
            return 1
        try:
            print(f"upstream-check: posted in {post(hook, lines, block)} message(s)")
        except (OSError, ValueError) as e:
            print(f"upstream-check: the webhook did not take it: {type(e).__name__}")  # never the address
            return 1
    return 0 if r is not None else 1


if __name__ == "__main__":
    sys.exit(main())
