#!/usr/bin/env bash
# Rooscape (local change, not upstream): the nightly restart of the Rooscape world, with the game's own warning.
# Run as rooscape on toddserver, by the Home Servers nightly run (claude/03-DECISIONS.md has when):
#
#   /home/rooscape/rooscape-src/deploy/rooscape/nightly-restart.sh [restart|stop|start]
#
#   restart (default)  warn, save everyone, restart the world's server, wait until it ticks again
#   stop               warn, save everyone, stop the world's server (for a nightly run that restarts Docker next)
#   start              start a server `stop` left stopped, wait until it ticks again (a running one: nothing done, its
#                      alerts' silence left as it is;
#                      rooscape's crontab runs it at 04:05 too, in case the nightly run never did)
#                      Rooscape: with a build waiting for the night (<data>/nightly-up holds the commit, written after
#                      `deploy/stack.sh build`), start brings the world up on it (`deploy/stack.sh up <world>`) instead,
#                      so an install goes live with the nightly restart and no restart of its own. Only when that file's
#                      commit is the source's checked-out one and its image academy:<sha> is built (nothing is built at
#                      night); otherwise, or if the up fails, the old server is started as before. Output: <data>/nightly-up.log.
#
# The warning is the engine's own system update (platform.live.Update, POST /api/update, the one `just ship` uses):
# every client shows "System update in" above the chat box (Rooscape: no chat line with it, RooscapeChatLines), no new boss fight,
# dungeon floor or minigame round starts, a fight or round under way can hold it to five minutes from its start, and at
# zero everyone is saved and the world stops. 3 minutes, as Toddscape's nightly countdown (03-DECISIONS.md). With no real player online (bots don't count) there is no countdown and the restart is at once.
# The nightly backup (01:45) is waited for first, up to 30 minutes. The host's check (monitor.py) keeps quiet for the
# restart, so no Discord alert for it. Nothing here edits upstream's files.
#
# From the environment: ROOSCAPE_WORLD (express), ROOSCAPE_DATA (/home/rooscape/osrs-academy), ROOSCAPE_WARN_S (180;
# the engine takes 10 to 600), ROOSCAPE_WARN_LINE (the line the update API takes; players no longer see it), ROOSCAPE_BACKUP_WAIT_S (1800),
# ROOSCAPE_UP_WAIT_S (600). Log: <data>/nightly-restart.log (each line also on stdout).
set -uo pipefail

mode=${1:-restart}
world=${ROOSCAPE_WORLD:-express}
data=${ROOSCAPE_DATA:-/home/rooscape/osrs-academy}
warn=${ROOSCAPE_WARN_S:-180}
line=${ROOSCAPE_WARN_LINE:-"nightly maintenance: backup and updates. Your progress is saved. Back in about 5 minutes."}
server=academy-$world-server-1
log=$data/nightly-restart.log
QUIET="world. up. tick. load"

say() { echo "$(date '+%F %T') $world $mode: $*" | tee -a "$log"; }
case $mode in restart|stop|start) ;; *) echo "usage: $0 [restart|stop|start]"; exit 2 ;; esac
[[ $warn =~ ^[0-9]+$ ]] && [ "$warn" -ge 10 ] && [ "$warn" -le 600 ] || { echo "ROOSCAPE_WARN_S: 10 to 600 seconds, not $warn"; exit 2; }
mkdir -p "$data"

monitor() {   # silence|unsilence <check> [hours]: the host's check, as its cron line runs it
  python3 "$data/current-$world/deploy/host/monitor.py" "$data/monitor.json" "$@" >/dev/null 2>&1 || true
}
quiet() { for c in $QUIET; do monitor silence "$c" 1; done; }
loud() { for c in $QUIET; do monitor unsilence "$c"; done; }
# back up: the checks stay quiet 20 minutes more, so the monitor (every 5 minutes, a change held up to 2 runs) sees the
# world ok before it speaks again, and no "recovered" message follows a restart that was never alerted
settle() { for c in $QUIET; do monitor silence "$c" 0.34; done; }

port=$(docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$server" 2>/dev/null | sed -n 's/^AGENT_HTTP_PORT=//p' | head -1)
token() { cat "$data/$world/data/academy/update.token" 2>/dev/null; }
update() {   # [curl args]: the world's /api/update with its token (the token is read from the world's data, never printed)
  curl -s -m 10 "$@" -H "X-Update-Token: $(token)" "http://127.0.0.1:$port/api/update"
}
ticking() {   # the world answers /api/world and its tick moves
  local a b
  a=$(curl -s -m 5 "http://127.0.0.1:$port/api/world" | grep -o '"tick":[0-9]*' | head -1)
  [ -n "$a" ] || return 1
  sleep 2
  b=$(curl -s -m 5 "http://127.0.0.1:$port/api/world" | grep -o '"tick":[0-9]*' | head -1)
  [ -n "$b" ] && [ "$a" != "$b" ]
}
wait_up() {
  local t=0 max=${ROOSCAPE_UP_WAIT_S:-600}
  port=$(docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$server" 2>/dev/null | sed -n 's/^AGENT_HTTP_PORT=//p' | head -1)
  while [ "$t" -lt "$max" ]; do
    if [ -n "$port" ] && ticking; then say "the world is up and ticking (${t}s)"; return 0; fi
    sleep 5; t=$((t + 5))
  done
  say "the world was not ticking after ${max}s: health.sh (every 5 minutes) takes over"; return 1
}

# Rooscape: a build waiting for the night (see start above); true once the world was brought up on it
take_waiting_build() {
  local f=$data/nightly-up want src head
  [ -f "$f" ] || return 1
  want=$(tr -dc '0-9a-f' < "$f")
  rm -f "$f"
  src=${ROOSCAPE_SRC:-$(cd "$(dirname "$0")/../.." && pwd)}
  head=$(git -C "$src" rev-parse --short HEAD 2>/dev/null)
  if [ -z "$want" ] || [ "$want" != "$head" ]; then say "waiting build ${want:-?} is not the source's commit ${head:-?}: not taken"; return 1; fi
  docker image inspect "academy:$head" >/dev/null 2>&1 || { say "waiting build $head has no image academy:$head: not taken"; return 1; }
  say "bringing the world up on the waiting build $head"
  local home; home=$(getent passwd "$(id -un)" | cut -d: -f6)   # the nightly run's start unit may set no HOME or PATH
  if (cd "$src" && export HOME=${home:-${HOME:-/tmp}} && export PATH="$HOME/.local/bin:/usr/local/bin:/usr/bin:/bin:$PATH" \
      && deploy/stack.sh up "$world") >> "$data/nightly-up.log" 2>&1; then
    say "the world is on academy:$head"; return 0
  fi
  say "deploy/stack.sh up $world failed (nightly-up.log): starting the server as it was"; return 1
}

if [ "$mode" = start ]; then
  [ "$(docker inspect -f '{{.State.Running}}' "$server" 2>/dev/null)" != true ] || exit 0   # running: nothing to do
  take_waiting_build || { docker start "$server" >/dev/null && say "server started"; }
  if wait_up; then settle; exit 0; fi
  loud; exit 1
fi

[ -n "$(docker ps -q --filter "name=^$server\$")" ] || { say "$server is not running: nothing to restart"; exit 1; }
[ -n "$port" ] || { say "$server has no AGENT_HTTP_PORT: not restarted"; exit 1; }

# the nightly backup first: a restart under it would cut its database dump short
t=0
while pgrep -f "backup.sh $world" >/dev/null 2>&1; do
  [ "$t" -lt "${ROOSCAPE_BACKUP_WAIT_S:-1800}" ] || { say "the nightly backup still runs after ${t}s: not restarted tonight"; exit 1; }
  [ "$t" -gt 0 ] || say "waiting for the nightly backup to finish"
  sleep 10; t=$((t + 10))
done

quiet
trap loud EXIT
body=$(LINE="$line" SECS="$warn" python3 -c 'import json, os; print(json.dumps({"seconds": int(os.environ["SECS"]), "message": os.environ["LINE"]}))')
answer=$(printf '%s' "$body" | update -X POST -H 'Content-Type: application/json' --data-binary @-)
n=$(printf '%s' "$answer" | python3 -c 'import json, sys; print(int(json.load(sys.stdin).get("countdown", 0)))' 2>/dev/null || echo 0)
players=$(printf '%s' "$answer" | python3 -c 'import json, sys; print(int(json.load(sys.stdin).get("players", 0)))' 2>/dev/null || echo "?")
if [ "$n" -gt 0 ]; then
  say "$players player(s) online: the in-game countdown runs ${n}s"
  # asked every 5 s until the world has saved everyone and stopped; the engine holds it at most 5 minutes past its
  # start for fights and rounds under way, so this waits the countdown plus 6 minutes at most
  started=$SECONDS saved=""
  while [ $((SECONDS - started)) -lt $((n + 360)) ]; do
    s=$(update | python3 -c 'import json, sys; d = json.load(sys.stdin); print("saved" if d.get("saved") else "counting")' 2>/dev/null || echo gone)
    if [ "$s" = saved ]; then saved=1; break; fi
    if [ "$s" = gone ] && [ $((SECONDS - started)) -ge "$n" ]; then break; fi
    sleep 5
  done
  [ -n "$saved" ] && say "everyone saved and the world stopped" || say "the world did not report saved; its shutdown saves everyone on stop"
else
  say "no players online (${answer:+answer: $(printf '%s' "$answer" | head -c 120)}): no countdown"
fi

# the stop gives the server 90 s to shut down (world.yml stop_grace_period), whose shutdown saves whoever is left
if [ "$mode" = stop ]; then
  docker stop -t 90 "$server" >/dev/null && say "server stopped; start it with: $0 start"
  trap - EXIT   # stays quiet (an hour at most) until start
  exit 0
fi
docker restart -t 90 "$server" >/dev/null && say "server restarted"
wait_up || exit 1   # not ticking: the alerts speak again (the EXIT trap)
trap - EXIT
settle
