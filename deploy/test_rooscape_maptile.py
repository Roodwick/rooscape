"""Rooscape: the wiki's tile links open the website's live map. Upstream took the link itself (2026-12-17: render.py
MAP_URL, wiki_args, the Dockerfile, LiveMap.ts ?tile=), but only for a registry's build host (wiki_args). Rooscape has
no registry: the host builds the wiki through services.yml with the services' environment, so services_env carries
MAP_URL and services.yml passes it to the wiki build. This fails when an upstream update rewrites either line: put it
back before installing."""
from pathlib import Path

from test_config import config, conf

ROOT = Path(__file__).resolve().parent.parent
ONE = "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n"


def test_the_hosts_own_wiki_build_gets_the_map_url(tmp_path):
    assert config.services_env(conf(tmp_path, ONE))["MAP_URL"] == "https://example.org/map"
    assert config.wiki_args(conf(tmp_path, ONE))["MAP_URL"] == "https://example.org/map"
    no_domain = "host: rs\naddress: 10.0.0.2\nworlds:\n  express: {id: 6}\n"
    assert "MAP_URL" not in config.services_env(conf(tmp_path, no_domain))


def test_services_yml_passes_map_url_to_the_wiki_build():
    yml = (ROOT / "deploy/docker/services.yml").read_text()
    build = next(l for l in yml.split("\n  wiki:\n", 1)[1].splitlines() if l.strip().startswith("build:"))
    assert "target: wiki" in build and 'MAP_URL: "${MAP_URL:-}"' in build, build
