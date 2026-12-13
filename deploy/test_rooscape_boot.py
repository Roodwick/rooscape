"""Rooscape: deploy/rooscape/boot-start.sh brings every Rooscape container back after toddserver boots: what Docker left
stopped is started (network and database first, the server last through nightly-restart.sh start), nothing of another
project is touched, and `just up` keeps its @reboot line in the crontab."""
import os
import re
import stat
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "deploy/rooscape/boot-start.sh"
LINE = "@reboot /home/rooscape/rooscape-src/deploy/rooscape/boot-start.sh >/dev/null 2>&1"


def fake(bin_dir: Path, name: str, body: str) -> None:
    f = bin_dir / name
    f.write_text("#!/bin/sh\n" + body)
    f.chmod(f.stat().st_mode | stat.S_IEXEC)


def run(tmp_path: Path, world: str, services: str, *, docker_up: bool = True, server_running: str = "true"):
    # Given a fake docker whose `ps -a` per compose project answers "<name> <state>" lines, and a copy of the script
    # beside a fake nightly-restart.sh that records its call
    bin_dir, data, here = tmp_path / "bin", tmp_path / "data", tmp_path / "rooscape"
    for d in (bin_dir, data, here):
        d.mkdir()
    calls = tmp_path / "calls"
    (tmp_path / "world").write_text(world)
    (tmp_path / "services").write_text(services)
    fake(bin_dir, "docker", f'echo "docker $*" >> "{calls}"\n'
         f'case "$*" in info*) {"exit 0" if docker_up else "exit 1"} ;;\n'
         f'  *project=academy-express*) cat "{tmp_path}/world" ;;\n'
         f'  *project=academy-services*) cat "{tmp_path}/services" ;;\n'
         '  *project=*) echo "toddscape-game-1 exited" ;;\nesac\nexit 0\n')
    fake(bin_dir, "sleep", "exit 0\n")
    (here / "boot-start.sh").write_text(SCRIPT.read_text())
    fake(here, "nightly-restart.sh", f'echo "nightly $*" >> "{calls}"\nexit 0\n')
    env = {**os.environ, "PATH": f"{bin_dir}:{os.environ['PATH']}", "ROOSCAPE_DATA": str(data),
           "ROOSCAPE_DOCKER_WAIT_S": "10"}
    r = subprocess.run(["bash", str(here / "boot-start.sh")], env=env, capture_output=True, text=True, timeout=60)
    return r, (calls.read_text() if calls.exists() else "")


def test_what_docker_left_stopped_is_started_in_order_and_the_server_last(tmp_path):
    world = "academy-express-server-1 exited\nacademy-express-db-1 exited\nacademy-express-net-1 running\n"
    services = "academy-services-web-1 running\nrlseats exited\nacademy-services-tls-1 created\n"
    r, calls = run(tmp_path, world, services)
    assert r.returncode == 0, r.stdout + r.stderr
    lines = calls.splitlines()
    started = [l.split()[-1] for l in lines if l.startswith("docker start")]
    assert started == ["academy-express-db-1", "rlseats", "academy-services-tls-1"]
    assert "docker start academy-express-server-1" not in calls  # the server goes through nightly-restart.sh
    assert lines[-1] == "nightly start"
    assert "every Rooscape container is running" in r.stdout


def test_only_rooscapes_two_compose_projects_are_looked_at(tmp_path):
    r, calls = run(tmp_path, "", "")
    ps = [l for l in calls.splitlines() if l.startswith("docker ps")]
    assert len(ps) == 2
    assert all("label=com.docker.compose.oneoff=False" in l for l in ps)
    assert "project=academy-express " in ps[0] + " " and "project=academy-services " in ps[1] + " "
    assert "toddscape" not in calls and "docker start" not in calls
    assert "nightly start" in calls  # a running world: nightly-restart.sh start does nothing itself


def test_without_docker_nothing_is_started(tmp_path):
    r, calls = run(tmp_path, "academy-express-db-1 exited\n", "", docker_up=False)
    assert r.returncode == 1 and "Docker did not answer" in r.stdout
    assert "docker start" not in calls and "nightly" not in calls


def test_the_script_is_executable_and_strict():
    assert os.access(SCRIPT, os.X_OK)
    assert "set -uo pipefail" in SCRIPT.read_text()


def test_just_up_keeps_the_reboot_line_in_the_crontab():
    # stack.sh rewrites the crontab at every `just up` and drops only the lines it names: none may match this one
    stack = (ROOT / "deploy/stack.sh").read_text()
    writes = [l for l in stack.splitlines() if "crontab" in l and not l.lstrip().startswith("#")]
    assert writes
    for l in writes:
        for dropped in re.findall(r"grep -v '([^']+)'", l):
            assert dropped.replace("$w", "express") not in LINE, dropped
    assert not re.search(r"(backup\.sh|health\.sh|reports\.sh|bugs\.py)", LINE)
