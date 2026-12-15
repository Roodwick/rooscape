"""Rooscape: config.yaml's defaults.ai_play: false keeps AI play's routes out of the TLS proxy and its pages off the site."""
from test_config import config, conf

ONE = "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n"


def test_ai_play_off_takes_its_routes_out_of_the_proxy_and_its_pages_off_the_site(tmp_path):
    on = conf(tmp_path, ONE)
    assert config.ai_play(on) and config.public_paths(on) == config.PUBLIC_PATHS
    assert config.web_config(on)["ai_play"] is True and "/ai" not in config.web_config(on)["hide"]
    off = conf(tmp_path, ONE + "defaults: {ai_play: false}\nweb: {hide: [/research]}\n")
    paths = config.public_paths(off).split()
    assert not config.ai_play(off) and paths
    for p in paths:
        assert not any(p.startswith(a) for a in ("/mcp", "/connect", "/api/mcp-token", "/api/copilot", "/api/devices", "/api/agents",
                                                    "/.well-known", "/register", "/authorize", "/token", "/revoke", "/device")), p
    assert "/api/characters*" in paths and "/api/login-token*" in paths and "/api/world" in paths
    site = config.caddyfile(off)
    assert "@public path " + config.public_paths(off) in site
    web = config.web_config(off)
    assert web["ai_play"] is False and web["hide"] == ["/research", "/ai", "/connect", "/ladder", "/league", "/bench"]
    assert "ai_play = false" in config.render(off, "express")
