"""Rooscape: deploy/rooscape/report-ping.py posts one Discord message per new player bug report or feature request
(waiting or already handled), remembers what it told, says nothing on its first run, never prints the webhook, tries
a failed post again, and `just up` keeps its cron line (packages/rooscape-reports)."""
import importlib.util
import json
import re
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "deploy/rooscape/report-ping.py"
LINE = "*/5 * * * * /usr/bin/python3 /home/rooscape/rooscape-src/deploy/rooscape/report-ping.py >> /home/rooscape/osrs-academy/report-ping.log 2>&1"
HOOK = "https://discord.example/api/webhooks/1/secret-part"


def load():
    spec = importlib.util.spec_from_file_location("report_ping", SCRIPT)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    m.time.sleep = lambda s: None
    return m


def report(d: Path, id: str, kind: str, player: str, text: str) -> None:
    d.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(d / f"{id}.zip", "w") as z:
        z.writestr("report.json", json.dumps({"id": id, "kind": kind, "player": player, "text": text}))


def run(m, data: Path, monkeypatch, sent: list, fail: bool = False) -> int:
    def send(hook, text, card=None):
        assert hook == HOOK and card and card["title"]
        if fail:
            raise OSError("down")
        sent.append(text)
    monkeypatch.setattr(m, "send", send)
    monkeypatch.setattr("sys.argv", ["report-ping.py", "--data", str(data)])
    return m.main()


def test_each_new_report_is_posted_once(tmp_path, monkeypatch, capsys):
    m = load()
    data = tmp_path / "osrs-academy"
    reports = data / "express/data/reports"
    (data / "express/data").mkdir(parents=True)
    (data / "monitor.json").write_text(json.dumps({"alerts": {"discord_webhook": HOOK}}))
    report(reports, "20261212-100000-old", "bug", "old", "there before")
    sent = []
    # the first run only remembers
    assert run(m, data, monkeypatch, sent) == 0 and sent == []
    report(reports, "20261213-010203-toddwick", "feature", "toddwick", "more `bank` @everyone space " + "x" * 400)
    report(data / "express/data/reports-handled", "20261213-020000-title", "bug", "", "from the login screen")
    (reports / ".20261213-030000-x.zip.part").write_text("half")
    report(reports, "test-12-abc", "bug", "dev", "a Beta result")
    assert run(m, data, monkeypatch, sent) == 0
    assert len(sent) == 2
    assert sent[0].startswith("**Feature request** from toddwick:") and "\\`bank\\`" in sent[0] and "\\@everyone" in sent[0] and sent[0].endswith("/admin (Player reports)")
    assert len(sent[0]) < 500
    assert "**Bug report** from the login screen:" in sent[1]
    # nothing new: nothing posted
    assert run(m, data, monkeypatch, sent) == 0 and len(sent) == 2
    assert HOOK not in capsys.readouterr().out


def test_a_failed_post_is_tried_again(tmp_path, monkeypatch, capsys):
    m = load()
    data = tmp_path / "osrs-academy"
    (data / "express/data/reports").mkdir(parents=True)
    (data / "secrets.env").write_text(f"ALERT_DISCORD_WEBHOOK={HOOK}\n")
    sent = []
    run(m, data, monkeypatch, sent)
    report(data / "express/data/reports", "20261213-010203-a", "bug", "a", "broken")
    assert run(m, data, monkeypatch, sent, fail=True) == 1 and sent == []
    assert run(m, data, monkeypatch, sent) == 0 and len(sent) == 1
    assert HOOK not in capsys.readouterr().out


def test_many_at_once_are_summed_up(tmp_path, monkeypatch):
    m = load()
    data = tmp_path / "osrs-academy"
    (data / "express/data/reports").mkdir(parents=True)
    (data / "monitor.json").write_text(json.dumps({"alerts": {"discord_webhook": HOOK}}))
    sent = []
    run(m, data, monkeypatch, sent)
    for i in range(8):
        report(data / "express/data/reports", f"20261213-01020{i}-p", "bug", "p", f"bug {i}")
    assert run(m, data, monkeypatch, sent) == 0
    assert len(sent) == m.PER_RUN + 1 and "3 more" in sent[-1]


def test_just_up_keeps_the_cron_line():
    # stack.sh rewrites the crontab at every `just up` and drops only the lines it names: none may match this one
    stack = (ROOT / "deploy/stack.sh").read_text()
    writes = [l for l in stack.splitlines() if "crontab" in l and not l.lstrip().startswith("#")]
    assert writes
    for l in writes:
        for dropped in re.findall(r"grep -v '([^']+)'", l):
            assert dropped.replace("$w", "express") not in LINE, dropped
    assert not re.search(r"deploy/([a-z]+/)?(backup\.sh|health\.sh|reports\.sh|bugs\.py)", LINE)


def test_a_players_words_are_shown_never_acted_on(tmp_path, monkeypatch):
    m = load()
    d = tmp_path / "r"
    report(d, "20261213-010203-x", "bug", "x", "see [here](https://evil.example) <@123> **loud**\n> fake quote\u202eexe\x07")
    report(d, "20261213-010204-y", "bug", "<@1> [a](b)", "hi")
    s = m.summary(d / "20261213-010203-x.zip", "https://site")
    body = s.split("\n")[1]
    assert body.startswith("> ") and "\n" not in body
    assert "\\> fake" in body
    for raw in ("[here](", "<@123>", "**loud**", "\u202e", "\x07"):
        assert raw not in body, raw
    assert "\\[here\\]\\(https\\://evil.example\\)" in body
    assert "from a player:" in m.summary(d / "20261213-010204-y.zip", "https://site"), "a name the world would never keep is not shown"
    sent = []
    monkeypatch.setattr(m.urllib.request, "urlopen", lambda req, timeout: sent.append(json.loads(req.data)))
    m.send("https://hook", s)
    assert sent[0]["allowed_mentions"] == {"parse": []} and sent[0]["flags"] == 4
