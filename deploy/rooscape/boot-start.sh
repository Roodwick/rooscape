#!/usr/bin/env bash
# Rooscape (local change, not upstream): after toddserver boots, every Rooscape container is running again.
# Run as rooscape from its crontab, once at boot:
#
#   @reboot /home/rooscape/rooscape-src/deploy/rooscape/boot-start.sh >/dev/null 2>&1
#
# Docker brings back by itself every container whose restart policy is unless-stopped (all of Rooscape's), except one
# that was stopped on purpose: the nightly restart's `stop` (deploy/rooscape/nightly-restart.sh) leaves the world's
# server stopped through a Docker update, and if the host reboots then, Docker would leave it stopped until the 04:05
# safety start. Docker also ignores compose's start order at boot (the server waits for a healthy database only under
# `docker compose up`). So, once Docker has had its own go: every container of the world's compose project and of the
# services' (web, wiki, viewer, Caddy, rlseats, rlfight, rlarena) that is not running is started, the world's own
# network holder and database first, then the services, then the server through nightly-restart.sh start (which waits
# until the world ticks and keeps the host's check quiet meanwhile). Toddscape's and every other project's containers
# are never looked at: only the two compose projects by their label. One-off containers (compose run) are left alone.
# Nothing here edits upstream's files.
#
# From the environment: ROOSCAPE_WORLD (express), ROOSCAPE_DATA (/home/rooscape/osrs-academy), ROOSCAPE_BOOT_WAIT_S
# (90: Docker's own restarts first), ROOSCAPE_DOCKER_WAIT_S (300: how long to wait for Docker to answer).
# Log: <data>/boot-start.log.
set -uo pipefail

world=${ROOSCAPE_WORLD:-express}
data=${ROOSCAPE_DATA:-/home/rooscape/osrs-academy}
here=$(cd "$(dirname "$0")" && pwd)
log=$data/boot-start.log
mkdir -p "$data"
say() { echo "$(date '+%F %T') boot: $*" | tee -a "$log"; }

t=0; max=${ROOSCAPE_DOCKER_WAIT_S:-300}
until docker info >/dev/null 2>&1; do
  [ "$t" -lt "$max" ] || { say "Docker did not answer in ${max}s: nothing started"; exit 1; }
  sleep 5; t=$((t + 5))
done
say "Docker answers; waiting ${ROOSCAPE_BOOT_WAIT_S:-90}s for its own restarts"
sleep "${ROOSCAPE_BOOT_WAIT_S:-90}"

stopped() {   # <compose project>: its containers (not one-off) that are not running, one name a line
  docker ps -a --filter "label=com.docker.compose.project=$1" --filter "label=com.docker.compose.oneoff=False" \
    --format '{{.Names}} {{.State}}' | awk '$2 != "running" {print $1}'
}
start() {   # <container>...
  local c
  for c in "$@"; do
    if docker start "$c" >/dev/null 2>&1; then say "started $c"; else say "could not start $c"; rc=1; fi
  done
}

rc=0
server=academy-$world-server-1
mapfile -t w < <(stopped "academy-$world")
first=(); later=()
for c in "${w[@]}"; do
  case $c in
    "$server") ;;
    "academy-$world-net-"*|"academy-$world-db-"*) first+=("$c") ;;
    *) later+=("$c") ;;
  esac
done
start "${first[@]}"
[ "${#first[@]}" -eq 0 ] || sleep 20   # the database's health check before the server asks it
start "${later[@]}"
mapfile -t s < <(stopped academy-services)
start "${s[@]}"
"$here/nightly-restart.sh" start || rc=1   # the server: started if stopped, then waited on until it ticks
[ "$rc" -eq 0 ] && say "every Rooscape container is running" || say "something did not start: health.sh (every 5 minutes) and the monitor's alerts take over"
exit "$rc"
