"""Rooscape: the wiki's tile links (a page's "Tile (map)" pins) open the website's live map at that tile
(https://<domain>/map?tile=x,y,plane), not the orb's page on w<id>.play.<domain>, which the TLS proxy never serves
there (only PUBLIC_PATHS: the link was a 404, Toddwick 2026-12-13). Five small edits carry it: deploy/config.py
puts MAP_URL (a domain and AI play off) in the services' environment and wiki_args, services.yml passes it to the
host's wiki build (Rooscape has no registry: 0041 alone missed this), the Dockerfile's wikidb stage passes it on, the wiki's
render.py writes it into each tile link, and the live map (LiveMap.ts) looks over a ?tile= link's tile. This fails
when an upstream update rewrites any of them: put the edit back before installing (packages/rooscape-maptile).
The live map still hides everyone in the Wilderness (RooscapeMapHide, the world's own feed): a tile there shows the
ground only."""
import os
import re
import subprocess
import sys
from pathlib import Path

from test_config import config, conf

ROOT = Path(__file__).resolve().parent.parent
ONE = "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n"


def test_the_wiki_is_built_with_the_website_map_where_ai_play_is_off(tmp_path):
    off = config.wiki_args(conf(tmp_path, ONE + "defaults: {ai_play: false}\n"))
    assert off["MAP_URL"] == "https://example.org/map"
    assert "MAP_URL" not in config.wiki_args(conf(tmp_path, ONE)), "upstream's own config is unchanged"
    no_domain = "host: rs\naddress: 10.0.0.2\nworlds:\n  express: {id: 6}\ndefaults: {ai_play: false}\n"
    assert "MAP_URL" not in config.wiki_args(conf(tmp_path, no_domain))
    # the host's own build (no registry, Rooscape's) reads the services' environment through services.yml
    assert config.services_env(conf(tmp_path, ONE + "defaults: {ai_play: false}\n"))["MAP_URL"] == "https://example.org/map"
    assert "MAP_URL" not in config.services_env(conf(tmp_path, ONE))


def test_services_yml_passes_map_url_to_the_wiki_build():
    yml = (ROOT / "deploy/docker/services.yml").read_text()
    build = next(l for l in yml.split("\n  wiki:\n", 1)[1].splitlines() if l.strip().startswith("build:"))
    assert "target: wiki" in build and 'MAP_URL: "${MAP_URL:-}"' in build, build


def test_the_dockerfile_passes_map_url_to_the_wiki_build():
    s = (ROOT / "deploy/docker/Dockerfile").read_text()
    wikidb = s.split(" AS wikidb", 1)[1].split("\nFROM ", 1)[0]
    assert "\nARG MAP_URL=" in wikidb
    assert re.search(r"RUN .*MAP_URL=\$MAP_URL .*python site/build\.py", wikidb), "the build no longer reads MAP_URL"


def tile_link(env: dict) -> str:
    code = "import sys; sys.path.insert(0, 'wiki/site'); from render import tile_link; print(tile_link(2996, 3368, 0))"
    e = {k: v for k, v in os.environ.items() if k not in ("AGENT_URL", "MAP_URL")} | env
    return subprocess.run([sys.executable, "-c", code], cwd=ROOT, env=e, capture_output=True, text=True, check=True).stdout


def test_tile_links_go_to_the_website_map():
    h = tile_link({"AGENT_URL": "https://w6.play.example.org", "MAP_URL": "https://example.org/map"})
    assert 'href="https://example.org/map?tile=2996,3368,0"' in h and "<code>2996, 3368, 0</code>" in h
    assert "w6.play" not in h
    assert "href=" not in tile_link({"AGENT_URL": "https://w6.play.example.org"})  # without MAP_URL a tile is plain text, as upstream's


def test_the_live_map_reads_a_tile_link():
    s = (ROOT / "web/map/renderer/src/academy/LiveMap.ts").read_text()
    assert 'rooscapeTile(params.get("tile"))' in s
    assert "this.tile ? this.rooscapeGoToTile(this.tile) : this.poll()" in s
    assert "this.lookOver(x + 0.5, z + 0.5)" in s
    assert "export function rooscapeTile(" in s
