"""Rooscape: the containers hold no more power than they use, the host agent stays off, no site names its server and no
build keeps a copy of secrets.env (packages/rooscape-container-harden; 2026-12-13 security audit with Home Servers).
Fails if an upstream change drops a hook in deploy/stack.sh, renames a service the overrides name, or moves a site."""
import re
import subprocess
from pathlib import Path

import pytest
import yaml

from test_config import config, conf

ROOT = Path(__file__).resolve().parents[1]
DOCKER = ROOT / "deploy/docker"
HOME = ("host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n"
        "web: {admin_networks: [192.168.20.0/26]}\n")
SERVICES = ("wiki", "web", "viewer", "tls", "rlseats", "rlfight", "rlarena")
HARD = {"cap_drop": ["ALL"], "security_opt": ["no-new-privileges:true"]}


class Tags(yaml.SafeLoader):
    """Compose's !reset and !override read as their plain values."""


Tags.add_constructor("!reset", lambda l, n: l.construct_sequence(n) if isinstance(n, yaml.SequenceNode) else None)
Tags.add_constructor("!override", lambda l, n: l.construct_sequence(n))


def load(name):
    return yaml.load((DOCKER / name).read_text(), Loader=Tags)


def test_every_service_is_hardened_and_still_upstreams():
    up, mine = load("services.yml")["services"], load("services.rooscape.yml")["services"]
    for s in SERVICES:
        assert s in up, f"upstream has no service {s} any more: services.rooscape.yml names it"
        for k, v in HARD.items():
            assert mine[s][k] == v, (s, k)
    assert mine["tls"]["cap_add"] == ["NET_BIND_SERVICE"]
    assert mine["viewer"]["user"] == "${HOST_UID:-65534}:${HOST_GID:-65534}"


def test_the_website_has_no_host_agent():
    up, web = load("services.yml")["services"]["web"], load("services.rooscape.yml")["services"]["web"]
    assert web["group_add"] == [] and web["environment"]["HOSTAGENT_TOKEN"] == ""
    assert not any("hostagent" in v for v in web["volumes"])
    # every other mount upstream gives the website is kept
    assert [v for v in up["volumes"] if "hostagent" not in v] == web["volumes"]


def test_the_world_is_hardened():
    w = load("world.rooscape.yml")["services"]
    assert all(s in load("world.yml")["services"] for s in w)
    for s in ("net", "server"):
        assert {k: w[s][k] for k in HARD} == HARD, s
    assert w["db"] == {"security_opt": ["no-new-privileges:true"]}
    assert load("world.rooscape.yml")["networks"]["default"]["driver_opts"]["com.docker.network.bridge.name"] == "br-rooscape"


def test_stack_hooks():
    src = (ROOT / "deploy/stack.sh").read_text()
    assert src.count('-f deploy/docker/services.rooscape.yml"') == 1
    assert src.count('echo "HOST_UID=$(on \'id -u\' < /dev/null)"') == 1
    assert src.count("cat deploy/docker/services.rooscape.yml 2>/dev/null || true; } | shasum") == 1, "an override change must restart the services"
    assert re.search(r"\n  on \"cd \$b && \$dc up -d --remove-orphans >/dev/null\".*\n  on \"rm -f \$b/\.env\.services\"", src), \
        "the copy of secrets.env must go right after the services start"
    assert src.count('if [ -n "${ROOSCAPE_HOSTAGENT:-}" ]; then hostagent; fi') == 1
    assert not re.search(r"(?m)^  hostagent$", src), "stack.sh installs the host agent again"
    assert "COMPOSE_FILE=world.yml:world.rooscape.yml" in src


def test_no_site_names_its_server(tmp_path):
    site = config.caddyfile(conf(tmp_path, HOME))
    opens = re.findall(r"(?m)^[^\s{#][^\n]* \{\n", site)
    assert len(opens) == 3  # the website, the wiki, the world's names
    for o in opens:
        assert site.count(o + "\theader -Server\n") == 1, o
    assert site.startswith("{\n\tadmin off\n}\n\n")


@pytest.mark.skipif(subprocess.run(["docker", "compose", "version"], capture_output=True).returncode != 0, reason="no docker compose")
def test_compose_reads_the_overrides(tmp_path):
    env = tmp_path / "e"
    env.write_text("DATA_DIR=/d\nHOST_GID=1002\nHOST_UID=1002\nBIND=127.0.0.1\nVIEWER_BIND=127.0.0.1\nSEATS_BIND=127.0.0.1\n"
                   "WIKI_PORT=7810\nRESEARCH_TOKEN=x\nCOMPOSE_PROFILES=site,tls,rl-seats,rl-fight,rl-arena\n")
    out = subprocess.run(["docker", "compose", "-p", "t", "-f", "deploy/docker/services.yml", "--project-directory", ".",
                          "--env-file", str(env), "-f", "deploy/docker/services.rooscape.yml", "config", "--format", "json"],
                         cwd=ROOT, capture_output=True, text=True, check=True).stdout
    import json
    s = json.loads(out)["services"]
    assert s["viewer"]["user"] == "1002:1002"
    assert "group_add" not in s["web"] or not s["web"]["group_add"]
    assert not any("hostagent" in v.get("source", "") for v in s["web"]["volumes"])
    assert len(s["web"]["volumes"]) == 3
    assert s["tls"]["cap_add"] == ["NET_BIND_SERVICE"] and s["tls"]["network_mode"] == "host"
    for n in SERVICES:
        assert s[n]["cap_drop"] == ["ALL"] and s[n]["security_opt"] == ["no-new-privileges:true"], n


def test_upstream_tests_follow():
    src = (ROOT / "deploy/test_stack.py").read_text()
    assert src.count('--env-file .env.services -f deploy/docker/services.rooscape.yml"  # Rooscape') == 1
    assert src.count('monkeypatch.setenv("ROOSCAPE_HOSTAGENT", "1")') == 1
