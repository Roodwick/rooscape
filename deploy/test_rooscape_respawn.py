"""Rooscape: the client's Woodcutting and Mining respawn timers run the world's own sum for the number it counts as
online (bots included), not upstream's "least respawn" (right on an empty world only).

The sum's two ends live apart: the least in upstream's client tables (Tree.java, Rock.java), the most in Rooscape's
RooscapeRespawn.java, both copied from the server's WoodcuttingNode, MiningNode and SkillingResource. This holds them
together, and holds the world to the one sum the client copies, so an upstream change to a respawn, a new tree or
rock, or a new way of counting fails here instead of drifting in the game."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SERVER = ROOT / "server/src/main"
PLUGINS = ROOT / "client/src/main/java/net/runelite/client/plugins"
OURS = (PLUGINS / "woodcutting/RooscapeRespawn.java").read_text()
PAIR = r"(\d+) \| (\d+) << 16"


def pairs(text: str) -> dict[int, set[int]]:
    out: dict[int, set[int]] = {}
    for least, most in re.findall(PAIR, text):
        out.setdefault(int(least), set()).add(int(most))
    return out


def merged(*found: dict[int, set[int]]) -> dict[int, set[int]]:
    out: dict[int, set[int]] = {}
    for f in found:
        for least, most in f.items():
            out.setdefault(least, set()).update(most)
    return out


def server(node: str, skill: str) -> dict[int, set[int]]:
    """Every least: most respawn the server gives a tree (or rock), from its node file and the older resource list."""
    resource = (SERVER / "content/skill/gather/SkillingResource.java").read_text()
    lines = "\n".join(l for l in resource.splitlines() if f"Skills.{skill})" in l)
    return merged(pairs((SERVER / node).read_text()), pairs(lines))


def ours(table: str) -> dict[int, int]:
    return {int(a): int(b) for a, b in re.findall(rf"{table}\.put\((\d+), (\d+)\);", OURS)}


def leasts(path: str) -> set[int]:
    """The least respawns upstream's client table hands the plugin: the first number of each add(...)."""
    return {int(n) for n in re.findall(r"^\t\tadd\((\d+),", (PLUGINS / path).read_text(), re.M)}


def check(table: str, node: str, skill: str, client: str):
    world, mine = server(node, skill), ours(table)
    assert mine, f"no {table} table in RooscapeRespawn.java"
    for least, most in world.items():
        assert len(most) == 1, f"{skill}: least {least} now has more than one longest {sorted(most)}: a table by least no longer works"
    for least in leasts(client):
        assert least in world, f"{client} times a respawn of {least} ticks the server no longer has"
        assert mine.get(least) == next(iter(world[least])), f"{table}: least {least} should have longest {sorted(world[least])}, has {mine.get(least)}"


def test_every_tree_has_the_servers_longest_respawn():
    check("TREES", "content/skill/woodcutting/WoodcuttingNode.java", "WOODCUTTING", "woodcutting/Tree.java")


def test_every_rock_has_the_servers_longest_respawn():
    check("ROCKS", "content/skill/mining/MiningNode.java", "MINING", "mining/Rock.java")


def test_the_world_still_uses_the_sum_the_client_copies():
    sum_ = "(int) (minimum + ((maximum - minimum) / playerRatio))"
    ratio = "Math.max(1.0, (double) ServerConstants.RESPAWN_FULL_WORLD / Repository.getPlayers().size())"
    for f in ["content/skill/woodcutting/WoodcuttingNode.java", "content/skill/mining/MiningNode.java",
              "content/skill/gather/SkillingResource.java"]:
        s = (SERVER / f).read_text()
        assert sum_ in s and ratio in s, f"{f}: the respawn sum changed; RooscapeRespawn.ticks must follow it"
    assert "const val RESPAWN_FULL_WORLD = 2000" in (SERVER / "core/ServerConstants.kt").read_text()
    assert "FULL_WORLD = 2000;" in OURS
    assert "(int) (least + ((most - least) / playerRatio))" in OURS


def test_both_plugins_ask_rooscape_and_the_world_sends_the_count():
    wc = (PLUGINS / "woodcutting/WoodcuttingPlugin.java").read_text()
    mining = (PLUGINS / "mining/MiningPlugin.java").read_text()
    assert "ticks = RooscapeRespawn.tree(ticks, client);" in wc
    assert "RooscapeRespawn.rock(ticks, client);" in mining
    sender = (SERVER / "platform/scaling/RooscapeRespawnCount.kt").read_text()
    assert "const val VARP = 3459" in sender and "COUNT_VARP = 3459;" in OURS
    assert "fun counted(): Int = Repository.players.size" in sender
    # no other academy varp took the number
    taken = [p for p in (SERVER / "platform").rglob("*.kt") if re.search(r"VARP\w* = 3459\b", p.read_text())]
    assert [p.name for p in taken] == ["RooscapeRespawnCount.kt"]
