"""Rooscape: the TLS proxy has no admin API and the wiki sends its safety headers (deploy/config.py rooscape_caddy_harden,
packages/rooscape-caddy-harden). Fails if an upstream change to caddyfile() drops the hook or moves the wiki's site."""
from pathlib import Path

from test_config import config, conf

ROOT = Path(__file__).resolve().parents[1]
HOME = ("host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n"
        "web: {admin_networks: [192.168.20.0/26]}\n")


def test_the_proxy_has_no_admin_api(tmp_path):
    site = config.caddyfile(conf(tmp_path, HOME))
    assert site.startswith("{\n\tadmin off\n}\n\n"), site[:80]
    assert site.count("admin off") == 1 and site.count("{\n\tadmin") == 1


def test_the_wiki_sends_its_safety_headers(tmp_path):
    site = config.caddyfile(conf(tmp_path, HOME))
    wiki = site.split("wiki.example.org {\n", 1)[1].split("\n}\n", 1)[0]
    for h in ("header X-Content-Type-Options nosniff", "header X-Frame-Options DENY", "header Referrer-Policy same-origin"):
        assert f"\t{h}\n" in wiki, h
    assert wiki.endswith("\treverse_proxy 127.0.0.1:7810")
    # the website's and the worlds' sites are as before: their headers are their own
    assert site.count("X-Frame-Options") == 1


def test_upstream_sites_stay_as_they_are(tmp_path):
    plain = config.caddyfile(conf(tmp_path, HOME.replace("web: {admin_networks: [192.168.20.0/26]}\n", "")))
    assert plain.startswith("example.org, www.example.org {\n") and "admin off" not in plain and "X-Frame-Options" not in plain
    assert config.caddyfile(conf(tmp_path, "host: rs\naddress: 10.0.0.2\nworlds:\n  express: {id: 6}\n")) == ""


def test_the_hook_is_in_caddyfile():
    src = (ROOT / "deploy/config.py").read_text()
    assert src.count("return rooscape_caddy_harden(c, out)") == 1
    assert "docker restart academy-services-tls-1" in (ROOT / "deploy/stack.sh").read_text(), \
        "the proxy is no longer restarted to read its sites: with admin off a reload cannot work"
