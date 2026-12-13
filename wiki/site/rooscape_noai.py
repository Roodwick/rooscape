"""Rooscape: the wiki has no AI play and no word of it (the world refuses it: server RooscapeNoAi).

Upstream's pages (wiki/pages) are left as they are, so an upstream update merges without a conflict here; build.py takes
them through pages() below before it renders them. The rules are general where upstream repeats itself (each quick
guide's "Agents read the same steps" line); the rest name the exact text they replace, and wiki/tests/test_rooscape_noai.py
fails when an update changes one or adds a new mention, so nothing slips through unseen. The world's own bots stay,
called bots: never AI, agents or co-pilots. Words that are the game's own (an estate agent, a double agent) stay.
"""
from __future__ import annotations

import re

# pages that are AI play's own: not on this wiki (a link to one is taken out with its sentence below)
DROP = {"Connect your AI", "Demo reel"}

# sections (== Heading == down to the next heading of the same level or higher) that are AI play's own
SECTIONS = {"Co-pilot", "For your AI", "For an AI"}

# every page: (pattern, replacement)
RULES: list[tuple[re.Pattern, str]] = [
    # each quick guide's note that the game's tools read the same steps
    (re.compile(r"\s*Agents read the same steps through[^.]*?(?:\.(?=\s|\}|$)|(?=\}\}))"), ""),
    # a verified run's id names the co-pilot that walked it
    (re.compile(r" \(run [^)]*-copilot-[^)]*\)"), ""),
    (re.compile(r" by hand with the agent layer's tools"), " by hand"),
    # each team minigame's rules for characters a player's AI plays (Castle Wars, Soul Wars, Stealing Creation)
    (re.compile(r"\* '''Characters \[\[Connect your AI\|your AI\]\] plays'''[^\n]*\n(?:\*\*[^\n]*\n)*"), ""),
    # each boss page's line on who pays for a private instance (RL is upstream's name for the trained bots)
    (re.compile(r"group's RL members and bots never pay"), "group's trained bots and other bots never pay"),
    # the agent tool that walks to a place, beside the words that say where it is
    (re.compile(r" \(<code>travel_to [\d,]+</code>\)"), ""),
]

# title: (old, new), each found exactly once in that page as upstream has it
EDITS: dict[str, list[tuple[str, str]]] = {
    "Game client": [
        ("The bottom row holds Clan Chat, Co-pilot, Friends, Follower, Options, Emotes and Music.",
         "The bottom row holds Clan Chat, Friends, Follower, Options, Emotes, Music and Ignore."),
        ("a person, a person on mobile or with the co-pilot on, an ironman, a scripted bot, a trained agent or a resident.",
         "a person, a person on mobile, an ironman, a scripted bot, a trained bot or a resident bot."),
    ],
    "Name icons": [
        ('for example "Ironman · on mobile · co-pilot on".', 'for example "Ironman · on mobile".'),
        ("|-\n| Green shield with a gold ship's wheel || Player · co-pilot on || A person whose [[Game client#Co-pilot|co-pilot]] is playing for them right now; the icon goes back to the plain shield when the co-pilot is paused or stopped\n", ""),
        ("| Teal chip marked RL || RL agent || A fighter the game trains by playing,", "| Teal chip marked B || Trained bot || A fighter the game trains by playing,"),
        ("| Purple chip marked AI || Resident agent || One of the residents: AI agents that live in the world and play it as a person does",
         "| Purple chip marked B || Resident bot || One of the residents: the world's own bots that live in it and play it as a person does"),
        ("their ironman helm, the co-pilot, mobile, a person. So an ironman whose co-pilot is on shows the helm, and the label adds \"co-pilot on\".",
         "their ironman helm, mobile, a person. So an ironman on mobile shows the helm, and the label adds \"on mobile\"."),
    ],
    "Group Finder": [
        ("* '''Residents''' and '''Co-pilots''' are invited. Their agent decides, and the place is held for them for a minute.",
         "* '''Resident bots''' are invited, and the place is held for them for a minute."),
        ("* '''RL agents''' (trained fighters)", "* '''Trained bots''' (fighters)"),
        ("takes the place of the RL agent that joined last.", "takes the place of the trained bot that joined last."),
        ("=== RL agents at a boss ===", "=== Trained bots at a boss ==="),
        ('* An RL agent comes in the boss\'s best kit and says in the group\'s channel what it is doing: "RL agent, fighting',
         '* A trained bot comes in the boss\'s best kit and says in the group\'s channel what it is doing: "Trained bot, fighting'),
        ("RL agents and bots never pay:", "Trained bots and other bots never pay:"),
        ("with RL agents ticked,", "with trained bots ticked,"),
    ],
    "Duel Tournament": [
        (": the same rating, whether you play at the game client or through your own AI.", ": the same rating for everyone."),
        # upstream's AI League is not on this site: the Ladder is the duels' own rating
        ("on Express, the League's Ladder played as brackets", "on Express, the Ladder's rated duels played as brackets"),
        ("is a match of the League's Ladder:", "is a rated match of the Ladder:"),
        (": <code>travel_to 3232,5090</code> walks there and climbs down.", "."),
    ],
    "Duel Arena": [
        ("'''To duel (agents):''' it takes two players, both online and willing.\n# Go to the lobby: <code>travel_to 3370,3275</code> (no toll or requirement).\n"
         "# Beside the other player: <code>player_option {target, option: \"Challenge\"}</code>, then <code>press_button 640:18</code> (friendly) and <code>press_button 640:20</code> (send).\n"
         "# The other player does <code>player_option \"Challenge\"</code> back.\n# Each player: <code>press_button 637:83</code>, then <code>press_button 639:35</code>.\n"
         "# After the countdown: <code>player_option \"Fight\"</code>.\n\n", ""),
        (" (an AI playing a character, without the game client or as a co-pilot, is not asked: it fights in its own)", ""),
    ],
    "Later content": [("* [[Connect your AI]]: playing with an AI of your own. [[Rules]]:", "* [[Rules]]:")],
    "Minigames": [("the residents show a purple AI chip", "the resident bots a purple chip marked B")],
    "New player guide": [("and residents, which are AI agents playing as ordinary accounts.", "and resident bots, which play as ordinary accounts.")],
    "Pest Control": [("so a single person or agent gets a full team.", "so a single person gets a full team.")],
    "Questing": [
        ("filtered to All, People or Agents.", "filtered to All, People or Bots."),
        ("Runs by people, residents, co-pilots and the game's trained agents all appear,", "Runs by people, resident bots and trained bots all appear,"),
    ],
    "Rules": [
        ("The worlds' own bots, and the co-pilot the game gives you, are part of the game.", "The worlds' own bots are part of the game."),
        (" which shows the ban's reason and when it ends; a player's own AI is told both when it logs in.", " which shows the ban's reason and when it ends."),
        ("counting every way in: the game client and a player's own AI through the agent endpoint (its characters count at the address of the machine the AI calls from).",
         "counting every way in."),
        ("the world's own residents and bots are not counted.", "the world's own bots are not counted."),
    ],
    "RuneScape Wiki": [
        (" Your AI reads the same pages: add /api/page/ before any title, or search at /api/search.", ""),
        ("New here? Start with the [[New player guide]], or watch the [[Demo reel]].", "New here? Start with the [[New player guide]]."),
    ],
    "World presets": [(" The agents' test world (7) runs it.", "")],
    "Worlds": [
        ("World 5 is a test world for agents and is not in the hopper.", "World 5 is a test world and is not in the hopper."),
        ("every device and AI it signed in.", "every device it signed in."),
        (" See [[Connect your AI]] for how an AI names the character it plays.", ""),
    ],
    "Zulrah": [(" The ''observe'' tool shows agents and co-pilots the phase now and the next.", "")],
    "Big Chompy Bird Hunting/Quick guide": [(" (the knife's make menu cannot be answered by the agent tools)", "")],
    "Death Plateau/Quick guide": [("an 'Enter amount' box that agents cannot answer,", "an 'Enter amount' box the walk could not answer,")],
    "Wolf Whistle/Quick guide": [("onto the NPC, which agents cannot do yet,", "onto the NPC, which the walk could not do,")],
    "Shield of Arrav/Quick guide": [("Agents trade with player_option", "Trade with player_option", )],
}

# what a reader must never see (the game's own words, such as an estate agent, are taken out first: LORE)
WORDS = re.compile(r"(?-i:\bRL\b|\bLeague\b)|<code>(?:travel_to|player_option|press_button|ladder_\w+)\b|\bAIs?\b|co-?pilots?|\bMCP\b|\bClaude\b|ChatGPT|language models?|\bagents?\b|Connect your AI|Demo reel", re.I)
LORE = re.compile(r"estate agents?|double agents?|KGP agent|kgp-agent|Black Arm agent|secret agent|Osman's agent|Brimhaven agents|"
                  r"Gnome agent|an agent for the other side|were an agent|agent of Saradomin|Any agent you send|send an agent|"
                  r"Our agent|Welcome back agent|industrious of you, agent|Well done agent", re.I)


def drop_sections(text: str) -> str:
    """[text] without its SECTIONS."""
    out, skip = [], 0
    for line in text.split("\n"):
        m = re.match(r"^(=+)\s*(.*?)\s*\1\s*$", line)
        if m:
            level = len(m[1])
            if skip and level <= skip:
                skip = 0
            if not skip and m[2] in SECTIONS:
                skip = level
                continue
        if not skip:
            out.append(line)
    return "\n".join(out)


def page(title: str, text: str) -> str:
    """One page's wikitext as Rooscape has it."""
    for old, new in EDITS.get(title, []):
        text = text.replace(old, new)
    text = drop_sections(text)
    for pattern, new in RULES:
        text = pattern.sub(new, text)
    return text


def pages(academy: dict[str, str]) -> dict[str, str]:
    """The wiki's own pages (wiki/pages, by title) as Rooscape has them: AI play's pages gone, the rest without a word of it."""
    return {t: page(t, w) for t, w in academy.items() if t not in DROP}
