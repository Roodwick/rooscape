"""Rooscape: deploy/rooscape/nightly-restart.sh warns players with the engine's own update countdown, waits for them to be
saved, then restarts (or stops) the world; with nobody online it restarts at once; it never runs under the backup."""
import json
import os
import stat
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "deploy/rooscape/nightly-restart.sh"
UPDATE = ROOT / "server/src/main/platform/live/Update.kt"


def fake(bin_dir: Path, name: str, body: str) -> None:
    f = bin_dir / name
    f.write_text("#!/bin/sh\n" + body)
    f.chmod(f.stat().st_mode | stat.S_IEXEC)


def run(tmp_path: Path, countdown: int, *, backup_running: bool = False, mode: str = "restart", env_extra=None):
    # Given a fake docker (a running express server on agent port 7796), a fake curl answering the world's /api/update
    # and /api/world, and a fake pgrep
    bin_dir, data = tmp_path / "bin", tmp_path / "data"
    bin_dir.mkdir()
    (data / "express/data/academy").mkdir(parents=True)
    (data / "express/data/academy/update.token").write_text("tok\n")
    calls = tmp_path / "calls"
    fake(bin_dir, "docker", f'echo "docker $*" >> "{calls}"\n'
         'case "$*" in image*) [ -z "${FAKE_NO_IMAGE:-}" ]; exit $? ;; *State.Running*) echo "${FAKE_RUNNING:-false}" ;; inspect*) echo AGENT_HTTP_PORT=7796 ;; ps*) echo abc ;; esac\nexit 0\n')
    answer = json.dumps({"players": 1 if countdown else 0, "countdown": countdown})
    fake(bin_dir, "curl", f'echo "curl $*" >> "{calls}"\n'
         'case "$*" in *api/update*-X*POST*|*-X*POST*api/update*) cat >/dev/null; echo \'' + answer + '\' ;;\n'
         '  *api/update*) echo \'{"updating": false, "remaining": 0, "saved": true}\' ;;\n'
         f'  *api/world*) n=$(cat "{tmp_path}/tick" 2>/dev/null || echo 0); echo $((n+1)) > "{tmp_path}/tick"; echo "{{\\"tick\\":$n}}" ;;\nesac\n')
    fake(bin_dir, "pgrep", "exit 0\n" if backup_running else "exit 1\n")
    fake(bin_dir, "sleep", "exit 0\n")
    fake(bin_dir, "git", 'echo "${FAKE_HEAD:-54db2a8cb}"\n')
    env = {**os.environ, "PATH": f"{bin_dir}:{os.environ['PATH']}", "ROOSCAPE_DATA": str(data),
           "ROOSCAPE_BACKUP_WAIT_S": "30", **(env_extra or {})}
    r = subprocess.run(["bash", str(SCRIPT), mode], env=env, capture_output=True, text=True, timeout=60)
    return r, (calls.read_text() if calls.exists() else "")


def test_players_get_the_engines_countdown_and_are_saved_before_the_restart(tmp_path):
    r, calls = run(tmp_path, 180)
    assert r.returncode == 0, r.stdout + r.stderr
    post = next(l for l in calls.splitlines() if "-X POST" in l)
    assert "X-Update-Token: tok" in post and "127.0.0.1:7796/api/update" in post
    assert "countdown runs 180s" in r.stdout and "everyone saved" in r.stdout
    assert calls.index("-X POST") < calls.index("docker restart -t 90 academy-express-server-1")
    assert "up and ticking" in r.stdout
    assert "tok" not in (tmp_path / "data/nightly-restart.log").read_text()  # the token is never logged


def test_with_nobody_online_the_world_restarts_at_once(tmp_path):
    r, calls = run(tmp_path, 0)
    assert r.returncode == 0 and "no countdown" in r.stdout
    assert "docker restart -t 90 academy-express-server-1" in calls


def test_stop_leaves_the_world_stopped_for_the_nightly_run_and_start_brings_it_back(tmp_path):
    r, calls = run(tmp_path, 0, mode="stop")
    assert r.returncode == 0 and "docker stop -t 90 academy-express-server-1" in calls and "docker restart" not in calls
    (tmp_path / "again").mkdir()
    r2, calls2 = run(tmp_path / "again", 0, mode="start")
    assert r2.returncode == 0 and "docker start academy-express-server-1" in calls2 and "-X POST" not in calls2
    (tmp_path / "third").mkdir()
    r3, calls3 = run(tmp_path / "third", 0, mode="start", env_extra={"FAKE_RUNNING": "true"})
    assert r3.returncode == 0 and "docker start" not in calls3  # the 04:05 safety start leaves a running world alone


def test_the_default_warning_matches_toddscapes_three_minutes():
    src = SCRIPT.read_text()
    assert "warn=${ROOSCAPE_WARN_S:-180}" in src


def test_it_never_restarts_under_the_nightly_backup(tmp_path):
    r, calls = run(tmp_path, 600, backup_running=True)
    assert r.returncode == 1 and "backup still runs" in r.stdout
    assert "-X POST" not in calls and "docker restart" not in calls


def test_a_warning_the_engine_would_not_take_is_refused():
    for bad in ("5", "601", "ten"):
        r = subprocess.run(["bash", str(SCRIPT)], env={**os.environ, "ROOSCAPE_WARN_S": bad}, capture_output=True, text=True)
        assert r.returncode == 2, bad


def test_the_engine_still_has_the_update_countdown_this_relies_on():
    # an upstream change to platform.live.Update (its route, token file, answer or limits) breaks the nightly warning
    src = UPDATE.read_text()
    for needle in ('Mcp.context("/api/update")', 'academy/update.token', '"X-Update-Token"', '"countdown" to',
                   '"saved" to saved', "coerceIn(10, 600)"):
        assert needle in src, needle


def test_just_up_keeps_the_safety_start_in_the_crontab():
    # stack.sh rewrites rooscape's crontab at every `just up`, dropping only the lines it names (grep -v '...')
    import re
    line = "5 4 * * * /home/rooscape/rooscape-src/deploy/rooscape/nightly-restart.sh start >/dev/null 2>&1"
    stack = (ROOT / "deploy/stack.sh").read_text()
    for l in stack.splitlines():
        if "crontab" in l and not l.lstrip().startswith("#"):
            for dropped in re.findall(r"grep -v '([^']+)'", l):
                assert dropped.replace("$w", "express") not in line, dropped


def test_after_a_good_start_the_alerts_stay_quiet_a_while_and_a_running_world_is_left_alone(tmp_path):
    # the monitor would post "recovered" for a restart it was never allowed to alert about (02:47 AM, 2026-12-13)
    # Given a fake monitor.py that logs its arguments
    def with_monitor(d):
        m = d / "data/current-express/deploy/host"
        m.mkdir(parents=True)
        (m / "monitor.py").write_text(f"import sys\nopen({str(d / 'monitor')!r}, 'a').write(' '.join(sys.argv[2:]) + '\\n')\n")
        return d / "monitor"
    for mode in ("start", "restart"):
        d = tmp_path / mode
        d.mkdir()
        log = with_monitor(d)
        r, _ = run(d, 0, mode=mode)
        assert r.returncode == 0, r.stdout + r.stderr
        said = log.read_text().splitlines()
        assert "unsilence" not in "\n".join(said), said
        assert said[-1] == "silence load 0.34" and "silence world. 0.34" in said, said
    d = tmp_path / "running"
    d.mkdir()
    log = with_monitor(d)
    r, calls = run(d, 0, mode="start", env_extra={"FAKE_RUNNING": "true"})
    assert r.returncode == 0 and not log.exists() and "docker start" not in calls


def waiting(tmp_path: Path, marker: str = "54db2a8cb", stack_ok: bool = True, **env):
    # Rooscape: a build waiting for the night (<data>/nightly-up) and a fake source with a stack.sh that records its call
    src = tmp_path / "src"
    (src / "deploy").mkdir(parents=True)
    fake(src / "deploy", "stack.sh", f'echo "stack $* in $(pwd) home=$HOME" >> "{tmp_path}/calls"\n' + ("exit 0\n" if stack_ok else "exit 3\n"))
    (tmp_path / "data").mkdir()
    (tmp_path / "data/nightly-up").write_text(marker + "\n")
    r, calls = run(tmp_path, 0, mode="start", env_extra={"ROOSCAPE_SRC": str(src), **env})
    return r, calls, src


def test_start_brings_the_world_up_on_a_build_waiting_for_the_night(tmp_path):
    r, calls, src = waiting(tmp_path)
    assert r.returncode == 0, r.stdout + r.stderr
    assert f"stack up express in {src}" in calls and "docker start" not in calls
    assert "docker image inspect academy:54db2a8cb" in calls
    assert "on academy:54db2a8cb" in r.stdout and "up and ticking" in r.stdout
    assert not (tmp_path / "data/nightly-up").exists()  # taken once


def test_a_waiting_build_that_is_not_the_checked_out_commit_is_not_taken(tmp_path):
    r, calls, _ = waiting(tmp_path, marker="b9b93386f")
    assert r.returncode == 0 and "stack up" not in calls and "docker start academy-express-server-1" in calls
    assert "not taken" in r.stdout and not (tmp_path / "data/nightly-up").exists()


def test_a_waiting_build_without_its_image_is_not_built_at_night(tmp_path):
    r, calls, _ = waiting(tmp_path, FAKE_NO_IMAGE="1")
    assert r.returncode == 0 and "stack up" not in calls and "docker start academy-express-server-1" in calls
    assert "has no image" in r.stdout


def test_if_the_up_fails_the_old_server_is_started(tmp_path):
    r, calls, _ = waiting(tmp_path, stack_ok=False)
    assert "stack up express" in calls and "docker start academy-express-server-1" in calls
    assert "failed" in r.stdout


def test_a_running_world_leaves_a_waiting_build_for_the_next_stop(tmp_path):
    r, calls, _ = waiting(tmp_path, FAKE_RUNNING="true")
    assert r.returncode == 0 and "stack up" not in calls and (tmp_path / "data/nightly-up").exists()
