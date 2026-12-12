#!/usr/bin/env python3
"""Rooscape: no AI play (03-DECISIONS.md). config.yaml gains defaults.ai_play: false, as a text edit so every comment and
the secrets already in it stay as they are. Run as rooscape in ~/rooscape-src, after a backup:

    python3 deploy/rooscape/noai-config.py config.yaml

  defaults.ai_play: false   the worlds refuse players' AIs (server RooscapeNoAi), Caddy passes none of their routes
                            (deploy/config.py public_paths), the website hides the AI and Ladder pages and has no word of
                            it (web/rooscape_noai.py). The world's own bots stay.

Refuses to run twice (an `ai_play:` already there) and prints what it changed."""
import re
import sys
from pathlib import Path

p = Path(sys.argv[1])
s = p.read_text()
if re.search(r"(?m)^\s+ai_play:", s):
    sys.exit("noai-config: config.yaml already says ai_play: nothing changed")
s, n = re.subn(r"(?m)^(  owner_networks: .*)$", "\\1\n  ai_play: false   # Rooscape: no AI play anywhere (RooscapeNoAi; 03-DECISIONS)", s, count=1)
if n != 1:
    sys.exit("noai-config: no owner_networks line under defaults: nothing changed")
p.write_text(s)
print("noai-config: config.yaml now has defaults.ai_play: false")
