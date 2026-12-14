"""Rooscape: the quest list shows no quest as completed that is not. 530's quest list (interface 274) has hidden holiday
rows and scripts that paint two of them green whatever the player has done (398 paints 274:7, 399 paints 274:10);
upstream's QuestList.kt puts The Tale of the Muspah and The Curse of Arrav on those rows. The cache tool's
editRooscapeQuestList (server/tools/cache/src/RooscapeQuestList.kt, one marked line in CacheEdit.kt) makes both scripts
a bare return. These tests fail when that line goes, when upstream puts a quest on a row some other script still
paints, and, where a built cache is at hand, when the built scripts are not bare returns."""
import bz2
import gzip
import re
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
TOOL = ROOT / "server/tools/cache/src"
BASE = ROOT / "server/tools/cache/base"
BUILT = ROOT / "server/data/cache"
QUEST_LIST = 274
SCRIPTS = 12
PUSH_INT, IF_SETCOLOUR, RETURN, CALL = 0, 2101, 21, 40
# what the list's scripts may do with a quest's row: 5 answers its state, 7 colours every row, 9 one row, 1411 orders them
LIST_SCRIPTS = {5, 7, 9, 1411}


def group(root: Path, archive: int, id: int):
    """A group's bytes out of a JS5 cache on disk, unpacked; None when the archive has no such group."""
    idx = (root / f"main_file_cache.idx{archive}").read_bytes()
    if (id + 1) * 6 > len(idx):
        return None
    size, sector = int.from_bytes(idx[id * 6:id * 6 + 3], "big"), int.from_bytes(idx[id * 6 + 3:id * 6 + 6], "big")
    if size == 0 or sector == 0:
        return None
    out = b""
    with open(root / "main_file_cache.dat2", "rb") as dat:
        while len(out) < size:
            dat.seek(sector * 520)
            head = dat.read(10 if id > 0xffff else 8)
            sector = int.from_bytes(head[-4:-1], "big")
            out += dat.read(min(520 - len(head), size - len(out)))
    kind, length = out[0], int.from_bytes(out[1:5], "big")
    if kind == 0:
        return out[5:5 + length]
    body = out[9:9 + length]
    return bz2.decompress(b"BZh1" + body) if kind == 1 else gzip.decompress(body)


def script(root: Path, id: int):
    """A clientscript's instructions as (opcode, operand), as the client's ClientScriptList.get reads them."""
    b = group(root, SCRIPTS, id)
    if b is None:
        return None
    end = len(b) - 2 - int.from_bytes(b[-2:], "big") - 12
    p, ops = b.index(0) + 1, []
    while p < end:
        op = int.from_bytes(b[p:p + 2], "big")
        p += 2
        if op == 3:
            e = b.index(0, p)
            ops.append((op, b[p:e].decode("cp1252")))
            p = e + 1
        elif op >= 100 or op in (21, 38, 39):
            ops.append((op, b[p]))
            p += 1
        else:
            ops.append((op, int.from_bytes(b[p:p + 4], "big", signed=True)))
            p += 4
    assert len(ops) == int.from_bytes(b[end:end + 4], "big"), f"clientscript {id}: instruction count"
    return ops


def has_cache(root: Path) -> bool:
    dat = root / "main_file_cache.dat2"
    return dat.is_file() and dat.stat().st_size > 1_000_000  # not a Git LFS pointer


def quest_rows() -> set:
    """The rows of 274 upstream's QuestList.kt gives to quests."""
    rows = {int(c) for c in re.findall(r"QuestRow\(\s*\d+,\s*(\d+),", (TOOL / "QuestList.kt").read_text())}
    assert rows, "QuestList.kt has no QuestRow any more: where did the added quests' rows go?"
    return rows


def emptied() -> dict:
    """script -> row, from RooscapeQuestList.kt's ROOSCAPE_HOLIDAY_GREEN."""
    m = re.search(r"val ROOSCAPE_HOLIDAY_GREEN = mapOf\(([^)]*)\)", (TOOL / "RooscapeQuestList.kt").read_text())
    assert m, "RooscapeQuestList.kt lost ROOSCAPE_HOLIDAY_GREEN"
    return {int(s): int(c) for s, c in re.findall(r"(\d+) to (\d+)", m.group(1))}


def test_the_cache_tool_runs_the_step_after_the_quest_list():
    lines = (TOOL / "CacheEdit.kt").read_text().splitlines()
    at = [i for i, l in enumerate(lines) if l.strip().startswith("editRooscapeQuestList(root, dryRun)")]
    assert len(at) == 1, "CacheEdit.kt's main no longer calls editRooscapeQuestList once"
    assert lines[at[0] - 1].strip() == "editQuestList(root, dryRun)", "editRooscapeQuestList must follow editQuestList"
    assert "fun editRooscapeQuestList(root: Path, dryRun: Boolean)" in (TOOL / "RooscapeQuestList.kt").read_text()


def test_the_step_names_the_two_holiday_scripts():
    assert emptied() == {398: 7, 399: 10}


@pytest.mark.skipif(not has_cache(BASE), reason="server/tools/cache/base is Git LFS pointers")
def test_the_first_cache_holds_the_scripts_the_step_expects():
    for id, row in emptied().items():
        assert script(BASE, id) == [(PUSH_INT, 65280), (PUSH_INT, (QUEST_LIST << 16) | row), (IF_SETCOLOUR, 0), (RETURN, 0), (RETURN, 0)], \
            f"clientscript {id} is not 530's green for 274:{row}: the step will stop the cache build"


@pytest.mark.skipif(not has_cache(BASE), reason="server/tools/cache/base is Git LFS pointers")
def test_no_other_script_names_a_quests_row():
    """Whatever names a quest's row by its number, other than the list's own scripts, is a holiday leftover: it must be
    one the step empties. A quest upstream puts on another holiday row is caught here."""
    rows = {(QUEST_LIST << 16) | c: c for c in quest_rows()}
    gone = emptied()
    count = (BASE / f"main_file_cache.idx{SCRIPTS}").stat().st_size // 6
    left = {}
    for id in range(count):
        if id in LIST_SCRIPTS or id in gone:
            continue
        ops = script(BASE, id)
        named = sorted({rows[v] for op, v in ops or [] if op == PUSH_INT and v in rows})
        if named:
            left[id] = named
    assert not left, f"clientscripts that still name a quest's row of 274 (script: rows): {left}"


@pytest.mark.skipif(not (has_cache(BUILT) and (BUILT / "build.key").is_file()), reason="no built cache (server/data/cache)")
def test_the_built_cache_paints_no_quests_row_green():
    rows = quest_rows()
    for id, row in emptied().items():
        if row in rows:
            assert script(BUILT, id) == [(RETURN, 0)], f"clientscript {id} still paints 274:{row} in the built cache"
    # the list's own colouring is untouched: script 7 still ends with its two calls and a return
    assert script(BUILT, 7)[-3:] == [(CALL, 398), (CALL, 399), (RETURN, 0)]
