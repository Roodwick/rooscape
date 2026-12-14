"""Rooscape: the website's mail sender (deploy/rooscape/mail-config.py, mail-secret.sh; the caps are
web/test_rooscape_mailcaps.py's). This fails when an upstream update changes how config.yaml's `mail:` is read, stops
handing the website MAIL_USER and MAIL_PASSWORD, or lets a secret into the config: read packages/rooscape-mailcaps."""
import os
import stat
import subprocess
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "deploy"))
import config  # noqa: E402

CONFIG = "domain: rooscape.example\nowners: []\nworlds:\n  express: {id: 6, preset: express}\ndefaults: {ai_play: false}"
KEY = "re_" + "Ab3dEf6hIj9kLmN0pQrS"


def run(*args, **kw):
    return subprocess.run(args, capture_output=True, text=True, **kw)


def test_the_config_line_is_read_as_the_service_over_starttls(tmp_path):
    f = tmp_path / "config.yaml"
    f.write_text(CONFIG)
    script = str(ROOT / "deploy/rooscape/mail-config.py")
    assert run(sys.executable, script, str(f)).returncode == 0
    assert f.read_text().startswith(CONFIG + "\n"), "what was there is untouched"
    c = yaml.safe_load(f.read_text())
    assert c["mail"] == {"backend": "smtp", "host": "smtp.resend.com", "port": 587}
    c.setdefault("domain", "")
    assert config.mail_config(c) == {"backend": "smtp", "from": "no-reply@rooscape.example", "host": "smtp.resend.com", "port": 587, "starttls": True}
    assert run(sys.executable, script, str(f)).returncode != 0, "never a second sender"
    assert run(sys.executable, script, str(f), "--remove").returncode == 0 and f.read_text() == CONFIG + "\n"
    f.write_text("owners: []\n")
    assert run(sys.executable, script, str(f)).returncode != 0, "no domain: no sender address"


def test_the_key_goes_to_secrets_env_only_and_is_never_shown(tmp_path):
    f = tmp_path / "secrets.env"
    f.write_text("DB_PASSWORD=x\nMAIL_PASSWORD=old\nSIGNUP_TOKEN=y\n")
    f.chmod(0o600)
    script, env = str(ROOT / "deploy/rooscape/mail-secret.sh"), {**os.environ, "ROOSCAPE_SECRETS": str(f)}
    r = run("bash", script, input=KEY + "\n", env=env)
    assert r.returncode == 0 and KEY not in r.stdout + r.stderr and KEY[-6:] not in r.stdout + r.stderr
    assert f.read_text() == f"DB_PASSWORD=x\nSIGNUP_TOKEN=y\nMAIL_USER=resend\nMAIL_PASSWORD={KEY}\n"
    assert stat.S_IMODE(f.stat().st_mode) == 0o600 and stat.S_IMODE((tmp_path / "secrets.env.bak-mail").stat().st_mode) == 0o600
    assert (tmp_path / "secrets.env.bak-mail").read_text() == "DB_PASSWORD=x\nMAIL_PASSWORD=old\nSIGNUP_TOKEN=y\n"
    for bad in ("not a key", "re_short", KEY + " x", ""):
        before = f.read_text()
        assert run("bash", script, input=bad + "\n", env=env).returncode != 0 and f.read_text() == before, bad
    assert run("bash", script, KEY, env=env).returncode != 0, "never as an argument: arguments show in ps"
    assert run("bash", script, "--remove", env=env).returncode == 0 and f.read_text() == "DB_PASSWORD=x\nSIGNUP_TOKEN=y\n"


def test_the_website_is_handed_the_two_secrets_and_the_tree_holds_none():
    services = (ROOT / "deploy/docker/services.yml").read_text()
    assert 'MAIL_USER: "${MAIL_USER:-}"' in services and 'MAIL_PASSWORD: "${MAIL_PASSWORD:-}"' in services
    stack = (ROOT / "deploy/stack.sh").read_text()
    assert "cat services.env $data/secrets.env > .env.services" in stack and 'rm -f $b/.env.services' in stack
    for f in ("deploy/rooscape/mail-config.py", "deploy/rooscape/mail-secret.sh", "web/rooscape_mailcaps.py"):
        assert "re_" + "A" not in (ROOT / f).read_text() and "MAIL_PASSWORD=re_" not in (ROOT / f).read_text(), f
