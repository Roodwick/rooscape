<p align="center"><img src="https://raw.githubusercontent.com/Roodwick/rooscape/rooscape/client/src/main/resources/rooscape.png" width="96" alt="Rooscape"></p>

# Rooscape

**RuneScape as it was in 2009, on a server of our own for friends to play together.** Rooscape aims for the feel of the
real game at its real pace, with a few quality-of-life extras on top.

- **Play:** <https://rooscape.toddhub.net> (download the game for Windows, Mac or Linux)
- **Wiki:** <https://wiki.rooscape.toddhub.net> (the 2009 wiki, with quest guides)

---

## What it is like

- **2009 as it was:** game build 530, a 600 ms tick, normal experience, drop and clue rates, and random events.
- **A living world:** bots keep the Grand Exchange trading and fill sides in Castle Wars, Stealing Creation and Fist of
  Guthix, so the world feels busy even with a few friends online.
- **Quality of life in the game itself:** a RuneLite-style plugin panel (ground items, XP tracker, loot tracker, Quest
  Helper with step guides, Grand Exchange prices, hiscores and more), Stretched Mode, and a window that reopens where
  you left it.
- **Our own server:** self-hosted, with nightly maintenance and backups. The game updates itself when it starts.

## This repository

The complete source of what runs on Rooscape, as the licence asks. Rooscape's changes sit on the `rooscape` branch as
small separate commits on top of the base project (each one starts with "Rooscape:"), so updates from the base project
can be taken in cleanly. The `main` branch mirrors the base project as it is.

---

## Credits

Rooscape is built on **[OSRS Academy](https://github.com/DJuboor/osrs-academy)** by DJuboor: the server, client, wiki
and website all come from it, and nearly all of the work here is theirs and that of the projects below. Thank you.

OSRS Academy is in turn built on:

- **[2009scape](https://gitlab.com/2009scape/2009scape)**: the game server, and its
  [rt4-client](https://gitlab.com/2009scape/rt4-client), a fork of Pazaz's
  [RT4-Client](https://github.com/Pazaz/RT4-Client)
- **[RuneLite](https://github.com/runelite/runelite)**: the plugin layer and the plugins ported onto the client
- **[rs-map-viewer](https://github.com/dennisdev/rs-map-viewer)** by dennisdev: the map renderer

The base project's own documentation, including the top-level `README.md` and the READMEs in each folder, is kept as
it was written there, so that updates merge cleanly.

## Licence

- The game server, the client and the combat kernel are licensed under the **GNU Affero General Public License v3.0**
  ([LICENSE](https://github.com/Roodwick/rooscape/blob/rooscape/LICENSE)). Anyone who plays on a server run from it
  is entitled to its source: this repository.
- The base project's original work (the website, the wiki's site and tools, deploy and the research tools) is under
  the **MIT License** ([LICENSE-MIT](https://github.com/Roodwick/rooscape/blob/rooscape/LICENSE-MIT)), which says
  exactly what it covers.
- [NOTICE.md](https://github.com/Roodwick/rooscape/blob/rooscape/NOTICE.md) lists every part this is built from,
  its licence (some parts are BSD 2-Clause, kept with their own headers), and what was changed.
- RuneScape and its game data and art are Jagex Ltd's; no licence to them is granted here. The 2009 wiki text is from
  the RuneScape Wiki under CC BY-NC-SA 3.0. Rooscape is a fan project, not affiliated with or endorsed by Jagex.
