"""Rooscape: no AI play, and no word of it, on the website (config.yaml defaults.ai_play: false, the web config's ai_play).

Upstream's pages and site.js are left as they are, so an upstream update merges without a conflict here; the site sends
them with these edits made as it serves them. Each edit names the exact text it replaces, and test_rooscape_noai.py fails
when an update changes one (the edit no longer finds its text) or adds a new mention of AI play to a page, so nothing
slips through unseen. The world's own bots stay, called bots: never AI, agents or co-pilots.
"""

# pages/<name>.html: (old, new), each found exactly once in that page as upstream has it
PAGES: dict[str, list[tuple[str, str]]] = {
    "home": [
        # upstream 2026-12-14 (b33bb1975) put AI players in the lead; here the world's bots are bots
        ("Bots and AI players keep the worlds busy around the clock.", "Bots keep the world busy around the clock."),
    ],
    "worlds": [
        # Toddwick 2026-12-13: one Trained bots row (the agent-run characters here are all trained fighters)
        ("<dt>AI</dt><dd>characters an AI or a player's own bot plays through MCP</dd>\n    ", ""),
        ("<dt>RL agents</dt><dd>our RL model, wherever it plays</dd>", "<dt>Trained bots</dt><dd>trained fighters, wherever they play</dd>"),
    ],
    "hiscores": [
        ('<button data-who="resident">AI</button>', '<button data-who="resident">Resident bots</button>'),
        ("<th>Time</th><th>% AI / Bot</th>", "<th>Time</th>"),
    ],
    "player": [
        ('Time</abbr></th><th><abbr title="The share of this XP gained with a model at the controls / with the player\'s own script">% AI / Bot</abbr></th>', "Time</abbr></th>"),
        ("<th>Kills</th><th>With an AI</th>", "<th>Kills</th>"),
    ],
    "account": [
        # the Agents section (players' own AIs), down to the ids site.js fills, which nobody sees
        ('    <details class="sec" id="sec-agents" name="account">\n      <summary><h2>Agents</h2><span class="state" id="agents-state"></span></summary>\n      <p class="hint">Agents are programs you run on your own machines. Each plays the characters it made and those you hand it here; Take back returns one to you.</p>\n      <ul class="agents" id="agents"></ul>\n      <form id="account-give" class="account-form" novalidate>\n        <label for="give-character">Let an agent play one of your characters</label>\n        <select id="give-character" name="character"></select>\n        <label for="give-agent">The agent</label>\n        <select id="give-agent" name="agent"></select>\n        <p class="row"><button class="btn primary" type="submit">Hand it over</button></p>\n        <p class="msg" id="agents-msg" role="status" aria-live="polite"></p>\n      </form>\n    </details>\n',
         '    <details class="sec" id="sec-agents" name="account" hidden><span id="agents-state"></span><ul id="agents"></ul>\n      <form id="account-give" hidden><select id="give-character" name="character"></select><select id="give-agent" name="agent"></select><p id="agents-msg"></p></form>\n    </details>\n'),
        ("every device and AI it signed in", "every device it signed in"),
        ('<abbr title="Who plays it now: you at the game client, your AI, or nobody">Driving</abbr>',
         '<abbr title="Who plays it now: you at the game client, or nobody">Driving</abbr>'),
    ],
    "admin": [("every device and AI it signed in", "every device it signed in")],
    "reset": [("Every remembered device and connected AI was signed out.", "Every remembered device was signed out.")],
    "credits": [("the game's Report button or your AI's report_bug;", "the game's Report button;")],
}

# static files that are AI play's own (the /connect page's bot script): not served
STATIC = {"/static/bot.py"}

# static/site.js: (old, new), each found exactly once
SITE_JS: list[tuple[str, str]] = [
    # Toddwick 2026-12-13: no "Resident bots" row. The agent-run characters (actors residents/own/copilots) are all trained
    # fighters here (Group Finder members, duel fighters between fights; no LLM residents), so they count as Trained bots;
    # the GE and bank resident bots are scripted and stay in Bots.
    (" ['ai', 'AI', 'Characters an AI or a player\\'s own bot plays through MCP'],\n    ['rl', 'RL agents', 'Our RL model, wherever it plays']",
     "\n    ['rl', 'Trained bots', 'Trained fighters, wherever they play']"),
    ("    const list = d.worlds || [];\n",
     "    const list = d.worlds || [];\n    for (const w of list) if (w.kinds) { w.kinds.rl = (w.kinds.rl || 0) + (w.kinds.ai || 0); w.kinds.ai = 0; }\n"),
    ("Every remembered device, connected AI and website sign-in was signed out", "Every remembered device and website sign-in was signed out"),
    ("const DRIVER = { you: 'You', ai: 'Your AI', nobody: 'Nobody' };", "const DRIVER = { you: 'You', ai: 'A bot', nobody: 'Nobody' };"),
    ("const RUNNER = { rl: 'RL', resident: 'AI', copilot: 'AI' };", "const RUNNER = { rl: 'trained bot', resident: 'resident bot', copilot: '' };"),
    # the "% AI / Bot" column (a model's play and a player's own script: neither exists here) leaves both boards
    ("const SHARE = '<abbr title=\"The share of this XP gained with a model at the controls / with the player\\'s own script\">% AI / Bot</abbr>';", "const SHARE = '';"),
    ("['Rank', 'Name', 'Wealth', 'Most valuable', SHARE]", "['Rank', 'Name', 'Wealth', 'Most valuable']"),
    (">Time</abbr>`, SHARE]);", ">Time</abbr>`]);"),
    ("</td><td>${share(r.ai, r.bot)}</td>` : `", "</td>` : `"),
    ("<td class=\"t\">${spent(r.time)}</td><td>${share(r.ai, r.bot)}</td>`", "<td class=\"t\">${spent(r.time)}</td>`"),
    ("const who = { resident: 'AI', bot: 'Game bot' }[d.who];", "const who = { resident: 'Resident bot', bot: 'Game bot' }[d.who];"),
    ("<td>${spent(s.time)}</td><td>${s.ai == null ? '-' : `${pct(s.ai, s.aiXp)} / ${s.bot ?? 0}%`}</td></tr>`", "<td>${spent(s.time)}</td></tr>`"),
    ("<td>${fmt(k.count)}</td><td>${k.ai ? fmt(k.ai) : '-'}</td></tr>`", "<td>${fmt(k.count)}</td></tr>`"),
    # the player page's counts of what an AI did (none here)
    ("d.questPoints != null ? fmt(d.questPoints) + ' quest points' : '',\n        d.aiXp && !who ? `${short(d.aiXp)} XP (${pct(d.ai, d.aiXp)}) with an AI at the controls, counted since ${day(d.aiSince)}`\n            : d.ai ? d.ai + '% of XP with an AI at the controls' : ''",
     "d.questPoints != null ? fmt(d.questPoints) + ' quest points' : ''"),
    ("$('#pl-kills-since').textContent = d.aiKillsSince ? `with an AI counted since ${day(d.aiKillsSince)}` : '';",
     "$('#pl-kills-since').textContent = '';"),
    ("`${fmt(d.log.have)} / ${fmt(d.log.of)}`\n        + (d.log.ai ? ` · ${fmt(d.log.ai)} (${pct(Math.floor(100 * d.log.ai / d.log.have), d.log.ai)}) obtained with an AI, counted since ${day(d.log.aiSince)}` : '');",
     '`${fmt(d.log.have)} / ${fmt(d.log.of)}`;'),
    ('const logged = i => i.ai ? item({ ...i, name: `${i.name} (${fmt(i.ai)} with an AI)` }).replace(\'class="item"\', \'class="item ai"\') : item(i);',
     'const logged = i => item(i);'),
    ("${c.ai ? ` · ${c.ai} with an AI` : ''}",
     ''),
]


def edit(text: str, edits: list[tuple[str, str]]) -> str:
    """[text] with each edit made; an edit whose text is not there is skipped (the test says so)."""
    for old, new in edits:
        text = text.replace(old, new)
    return text


def page(name: str, text: str) -> str:
    """A page's body (pages/<name>.html) as Rooscape serves it."""
    return edit(text, PAGES.get(name, []))


def site_js(text: str) -> str:
    """static/site.js as Rooscape serves it."""
    return edit(text, SITE_JS)
