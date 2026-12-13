"""Rooscape: the website's live map (/map, research/orb/renderer/src/academy/LiveMapApp.tsx) has no "OSRS Academy"
button under the minimap, names Rooscape as the site in its help box, and has no AI count or AI tag (Toddwick,
2026-12-13: no OSRS Academy, AI or iPhone wording anywhere but the credits). The map is built from this source when
the website's image is built (deploy/docker/Dockerfile, mapbuild). This fails when an upstream update puts any of it
back or rewrites these lines: edit them out again before installing (packages/rooscape-map-button)."""
import re
from pathlib import Path

APP = Path(__file__).resolve().parent.parent / "research" / "orb" / "renderer" / "src" / "academy" / "LiveMapApp.tsx"


def code() -> str:
    """The app's source without its comments (a comment may say iPhone or AI; only what is drawn counts)."""
    s = re.sub(r"/\*.*?\*/", "", APP.read_text(), flags=re.S)
    return "\n".join(re.sub(r"(^|\s)//.*$", "", line) for line in s.splitlines())


def test_no_osrs_academy_button_or_wording():
    s = code()
    assert "OSRS Academy" not in s
    assert "live-home" not in s, "the button under the minimap is back"


def test_the_help_box_names_rooscape():
    assert '<span className="info-label">Site</span> Rooscape' in code()


def test_no_ai_count_or_tag():
    s = code()
    assert not re.search(r'\["ai",\s*"AI"\]', s), "the online count's AI entry is back"
    assert not re.search(r'>\s*AI\s*<', s), "a character's AI tag is back"
    assert not re.search(r'"(?:AI|RL)"', s), "an AI or RL label is back (the trained bots are Trained bots)"
    assert "iPhone" not in s
