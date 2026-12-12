#!/usr/bin/env python3
"""Rooscape phase 2: config.yaml from phase 1's to the public names (03-DECISIONS.md), as text edits so every comment and
the secrets already in it (login_modulus, alerts) stay as they are. Run as rooscape in ~/rooscape-src, after a backup:

    python3 deploy/rooscape/phase2-config.py config.yaml

  address           192.168.84.9 -> play.rooscape.toddhub.net (home devices reach it by router DNS)
  domain            rooscape.toddhub.net (Caddy: the website, wiki., w6.play. and play.)
  defaults.trusted_proxies  10.43.60.1: Caddy, on the host's network, reaches the world through br-rooscape's gateway
  web.admin_networks        the staff page answers only from home (patch 0005)
  web.hide                  the AI, Research and iPhone pages are not on the site (patch 0008)

Refuses to run twice (a `domain:` already there) and prints what it changed."""
import re
import sys
from pathlib import Path

p = Path(sys.argv[1])
s = p.read_text()
if re.search(r"(?m)^domain:", s):
    sys.exit("phase2-config: config.yaml already names a domain: nothing changed")
edits = [
    (r"(?m)^address: 192\.168\.84\.9\b.*$",
     "address: play.rooscape.toddhub.net   # phase 2: the public name; home devices resolve it to 192.168.84.9 (router DNS)\n"
     "domain: rooscape.toddhub.net         # phase 2: Caddy's names (website, www, wiki, w6.play, play)"),
    (r"(?m)^(  owner_networks: .*)$",
     "\\1\n  trusted_proxies: \"10.43.60.1\"   # Rooscape: Caddy reaches the world through br-rooscape's gateway; nobody else is believed"),
    (r"(?m)^web:[ \t]*$",
     "web:\n  admin_networks: [\"192.168.20.0/26\"]   # Rooscape patch 0005: the staff page only from home\n"
     "  hide: [/ai, /research, /iphone]        # Rooscape patch 0008: pages not on this site"),
]
for pattern, new in edits:
    s, n = re.subn(pattern, new, s, count=1)
    if n != 1:
        sys.exit(f"phase2-config: no line matching {pattern!r}: nothing changed")
p.write_text(s)
print("phase2-config: config.yaml now has address play.rooscape.toddhub.net, domain rooscape.toddhub.net, "
      "trusted_proxies 10.43.60.1, web.admin_networks and web.hide")
