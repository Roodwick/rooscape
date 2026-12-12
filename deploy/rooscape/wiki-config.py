#!/usr/bin/env python3
"""Rooscape: the worlds read the wiki (the quest guides Quest Helper shows) over Docker's own network. config.yaml gains
wiki.world_url, as a text edit so every comment and the secrets already in it stay as they are. Run as rooscape in
~/rooscape-src, after a backup:

    python3 deploy/rooscape/wiki-config.py config.yaml

  wiki.world_url: http://academy-services-wiki-1:7810   the wiki's container by name, on the world's network (stack.sh
                            joins it there). Players' clients and browsers keep https://wiki.<domain> (wiki_public_url).

Refuses to run twice (a `world_url:` already there) and prints what it changed."""
import re
import sys
from pathlib import Path

URL = "http://academy-services-wiki-1:7810"
NOTE = "# Rooscape: the worlds reach the wiki inside Docker (443 on the host is for home devices only)"


def edit(s: str) -> str:
    """config.yaml's text with wiki.world_url added: under a `wiki:` block, inside a `wiki: {...}`, or as a new block."""
    if re.search(r"world_url:", s):
        raise ValueError("config.yaml already says world_url: nothing changed")
    if re.search(r"(?m)^wiki:[ \t]*(#.*)?$", s):
        return re.sub(r"(?m)^(wiki:[ \t]*(#.*)?)$", f"\\1\n  world_url: {URL}   {NOTE}", s, count=1)
    m = re.search(r"(?m)^wiki:[ \t]*\{(.*)\}(.*)$", s)
    if m:
        inner = m.group(1).strip()
        line = "wiki: {" + (inner + ", " if inner else "") + f'world_url: "{URL}"' + "}" + m.group(2)
        return s[:m.start()] + line + s[m.end():]
    if re.search(r"(?m)^wiki:", s):
        raise ValueError("a wiki: line this script does not know: nothing changed")
    return s.rstrip("\n") + f"\n\n{NOTE}\nwiki:\n  world_url: {URL}\n"


if __name__ == "__main__":
    p = Path(sys.argv[1])
    try:
        out = edit(p.read_text())
    except ValueError as e:
        sys.exit(f"wiki-config: {e}")
    p.write_text(out)
    print(f"wiki-config: config.yaml now has wiki.world_url: {URL}")
