"""Rooscape: the website's world list says what Rooscape's world is (Toddwick, 2026-12-15: 1x XP and no quest done for
anyone; the list said Express's "About 30 hours to max, with every quest done." because the world keeps upstream's key
"express"). This fails when an upstream update drops the line or names the world's line another way
(packages/rooscape-sitefix)."""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import config  # noqa: E402


def test_the_worlds_line_is_rooscapes():
    assert config.WEB_ABOUT["express"] == config.ROOSCAPE_ABOUT == "2009's rates: 1x XP, and every quest is yours to do."
    for wrong in ("30 hours", "quest done", "hours to max"):
        assert wrong not in config.ROOSCAPE_ABOUT
    src = (HERE / "config.py").read_text()
    assert 'WEB_ABOUT["express"] = ROOSCAPE_ABOUT\n' in src
    # the list still takes a world's line by its key first
    assert '"about": WEB_ABOUT.get(n) or WEB_ABOUT.get(table(c, n).get("preset"), "")' in src
