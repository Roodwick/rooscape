"""Rooscape: wiki.world_url is where the worlds read the wiki; players' links keep the public name."""
import importlib.util
from pathlib import Path

import yaml

from test_config import config, conf

ONE = "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n"
URL = "http://academy-services-wiki-1:7810"

spec = importlib.util.spec_from_file_location("wiki_config", Path(__file__).parent / "rooscape" / "wiki-config.py")
wiki_config = importlib.util.module_from_spec(spec)
spec.loader.exec_module(wiki_config)


def test_the_worlds_read_the_wiki_at_world_url_and_players_keep_the_public_name(tmp_path):
    c = conf(tmp_path, ONE)
    assert config.wiki_url(c) == "https://wiki.example.org"  # upstream's, unset
    c = conf(tmp_path, ONE + f"wiki: {{world_url: '{URL}'}}\n")
    assert config.wiki_url(c) == URL and config.services_env(c)["WIKI_URL"] == URL
    assert config.wiki_public_url(c) == "https://wiki.example.org"
    assert config.client(c, "express")["wiki_url"] == "https://wiki.example.org"


def test_the_config_script_adds_world_url_to_every_shape_of_wiki_and_only_once():
    for text in (ONE, ONE + "wiki:\n  port: 7810\n", ONE + "wiki: {port: 7810}   # the wiki\n", ONE + "wiki: {}\n"):
        out = wiki_config.edit(text)
        assert yaml.safe_load(out)["wiki"]["world_url"] == URL, out
        assert yaml.safe_load(out)["worlds"] == {"express": {"id": 6}}
        try:
            wiki_config.edit(out)
            assert False, "ran twice"
        except ValueError:
            pass
