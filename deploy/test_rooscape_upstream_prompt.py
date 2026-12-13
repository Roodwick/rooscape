"""Rooscape: the daily upstream report ends with a block to paste into the Rooscape Claude project, so Claude manages
the update by the project's rules. The block is one Discord message, keeps its fence, and names the heads and states."""
import importlib.util
import json
from pathlib import Path

spec = importlib.util.spec_from_file_location("upstream_check", Path(__file__).parent / "rooscape" / "upstream-check.py")
uc = importlib.util.module_from_spec(spec)
spec.loader.exec_module(uc)


def step(commit, state):
    return {"commit": commit, "subject": "upstream ``` text", "date": "2026-12-12", "state": state, "touches": []}


def result(steps, conflicts=(), tests=None, first_bad=None, tested_at="aaaaaaab2"):
    return {"local": "e13fc9a58", "base": "d7c50cb38", "tip": steps[-1]["commit"] if steps else "d7c50cb38", "patches": 28,
            "steps": steps, "tests": tests or {}, "tested_at": tested_at, "conflicts": list(conflicts), "first_bad": first_bad, "unnamed": []}


def test_nothing_new_gives_no_block():
    assert uc.prompt(result([])) == "" and uc.prompt(None) == ""


def test_the_block_names_heads_ready_and_managed_merge_with_the_conflict_and_the_rules():
    steps = [step("aaaaaaaa1", "ready"), step("aaaaaaab2", "ready"), step("bbbbbbbb3", "merge"), step("cccccccc4", "after")]
    conflicts = [{"change": "the name Rooscape (client, zips, website)", "commit": "f2ef10e48", "files": ["web/serve.py"]}]
    b = uc.prompt(result(steps, conflicts, {"deploy": "pass", "web": "pass"}, first_bad="bbbbbbbb3"))
    assert b.startswith("```text\n") and b.endswith("\n```") and b.count("```") == 2, b
    for want in ("d7c50cb38..cccccccc4 (4 commits)", "rooscape at e13fc9a58", "28 own changes",
                 "Checked compatible (rebase clean, guard tests pass at aaaaaaab2): 2, aaaaaaaa1..aaaaaaab2",
                 "Need a managed merge: 2, bbbbbbbb3..cccccccc4 (conflict from bbbbbbbb3 on)",
                 '"the name Rooscape (client, zips, website)" (f2ef10e48) in web/serve.py',
                 "00-START-HERE.md", "AI-play", "guard suites", "checksums", "only after I approve"):
        assert want in b, want
    assert "upstream ``` text" not in b  # upstream's own words never go in


def test_failed_suites_are_named():
    b = uc.prompt(result([step("aaaaaaaa1", "red")], tests={"deploy": "pass", "web": "FAIL: x"}))
    assert "guard suites fail at aaaaaaab2: web)" in b, b


def test_a_long_block_stays_one_message_and_keeps_its_fence():
    steps = [step(f"{i:09x}", "merge" if i == 0 else "after") for i in range(300)]
    conflicts = [{"change": "x`" * 200, "commit": f"{i:09x}", "files": ["a" * 300] * 5} for i in range(9)]
    b = uc.prompt(result(steps, conflicts, first_bad="000000000"))
    assert len(b) < 1900 and b.count("```") == 2 and b.endswith("\n```"), len(b)
    assert "and 5 more changes" in b


def test_post_sends_the_block_as_its_own_last_message(monkeypatch):
    sent = []
    monkeypatch.setattr(uc.urllib.request, "urlopen", lambda req, timeout: sent.append(json.loads(req.data)["content"]))
    monkeypatch.setattr(uc.time, "sleep", lambda s: None)
    block = uc.prompt(result([step("aaaaaaaa1", "ready")], tests={"deploy": "pass"}))
    assert uc.post("https://example.invalid/hook", ["line"] * 400, block) == len(sent) >= 3
    assert all(len(c) <= 2000 for c in sent)
    assert sent[-1].endswith(block) and sent[-1].count("```") == 2 and "```" not in "".join(sent[:-1])
    assert uc.post("https://example.invalid/hook", ["nothing new"]) == 1
