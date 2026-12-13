"""Rooscape: the fork's GitHub front page is .github/README.md (GitHub shows it before the top-level README.md, which
stays upstream's so updates merge cleanly). It is called Rooscape, says nothing of AI play, the iPhone app or OSRS
Academy outside its Credits, credits OSRS Academy and 2009scape there, names every licence file at the top of the
tree, and holds no address."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
README = ROOT / ".github/README.md"
REPO = "https://github.com/Roodwick/rooscape/blob/rooscape/"

# words that may not appear anywhere on the page
NEVER = [r"\bAI\b", r"\bA\.I\.", r"artificial intelligence", r"iphone", r"\bios\b", r"testflight", r"co-?pilot",
         r"\bagents?\b", r"\bMCP\b", r"\bLLMs?\b", r"\bmodels?\b", r"osrs-academy\.org"]
# words that may appear only in the Credits section
CREDITS_ONLY = [r"osrs[ -]?academy", r"djuboor"]


def page() -> str:
    return README.read_text()


def split() -> tuple[str, str]:
    s = page()
    i = s.index("\n## Credits\n")
    return s[:i], s[i:]


def test_the_page_is_called_rooscape():
    assert re.search(r"^# Rooscape$", page(), re.M)
    assert "https://rooscape.toddhub.net" in page()


def test_no_word_of_ai_play_or_the_iphone():
    for pat in NEVER:
        flags = 0 if pat in (r"\bAI\b", r"\bMCP\b", r"\bLLMs?\b") else re.I
        hit = re.search(pat, page(), flags)
        assert not hit, f"{pat!r} found: {hit.group(0)!r}"


def test_osrs_academy_is_named_only_in_the_credits():
    before, credits = split()
    for pat in CREDITS_ONLY:
        assert not re.search(pat, before, re.I), f"{pat!r} found before the Credits"
    assert "https://github.com/DJuboor/osrs-academy" in credits
    assert "https://gitlab.com/2009scape/2009scape" in credits


def test_every_licence_file_at_the_top_is_named_and_exists():
    # upstream's next update brings LICENSE-MIT: this fails until the Licence section says what it covers
    tops = sorted(p.name for p in ROOT.iterdir() if p.is_file() and p.name.upper().startswith("LICENSE"))
    assert tops, "no licence file at the top of the tree"
    for name in tops:
        assert REPO + name + ")" in page(), f"{name} is not linked in .github/README.md"
    for path in re.findall(re.escape(REPO) + r"([^)\s]+)\)", page()):
        assert (ROOT / path).exists(), f"{path} is linked but missing"
    assert REPO + "NOTICE.md)" in page()


def test_the_icon_it_shows_is_in_the_tree():
    for path in re.findall(r"raw\.githubusercontent\.com/Roodwick/rooscape/rooscape/([^\"\s)]+)", page()):
        assert (ROOT / path).exists(), path


def test_no_address_on_the_page():
    assert not re.search(r"\b\d{1,3}(\.\d{1,3}){3}\b", page())
