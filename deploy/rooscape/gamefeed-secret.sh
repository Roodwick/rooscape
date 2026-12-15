#!/usr/bin/env bash
# Rooscape: the #game-feed channel's webhook address is kept on the host in its own file, pasted here and nowhere else.
#
#   deploy/rooscape/gamefeed-secret.sh            asks for the address (not shown as it is pasted) and stores it
#   deploy/rooscape/gamefeed-secret.sh --remove   deletes the stored address
#
# Run as rooscape. deploy/rooscape/gamefeed.py reads the file (<data_dir>/gamefeed-webhook, mode 600). The address
# is never printed, never an argument (arguments show in `ps`) and never in the tree. The minute's job reads the file
# each time it posts: nothing needs a restart. It is not the alerts channel's webhook (monitor.json) nor #updates' own
# (updates-webhook): #game-feed has its own.
set -euo pipefail
data="${ROOSCAPE_DATA:-/home/rooscape/osrs-academy}"
f="$data/gamefeed-webhook"
[ -d "$data" ] || { echo "gamefeed-secret: no $data" >&2; exit 1; }
umask 077
if [ "${1:-}" = "--remove" ]; then
  rm -f "$f"
  echo "gamefeed-secret: the #game-feed webhook address is deleted from this host"
  exit 0
fi
[ $# -eq 0 ] || { echo "gamefeed-secret: the address is pasted when asked, never given as an argument" >&2; exit 1; }
printf 'Paste the #game-feed webhook address and press Enter (it is not shown): ' >&2
IFS= read -rs hook
printf '\n' >&2
if ! printf '%s' "$hook" | grep -Eq '^https://(discord|discordapp)\.com/api/webhooks/[0-9]{15,25}/[A-Za-z0-9_-]{40,100}$'; then
  echo "gamefeed-secret: that is not a Discord webhook address (https://discord.com/api/webhooks/<numbers>/<letters>), or it has a space or is cut short: nothing changed" >&2; exit 1
fi
for other in "$data/monitor.json" "$data/secrets.env" "$data/updates-webhook"; do
  if [ -f "$other" ] && grep -q -F -- "$hook" "$other"; then
    echo "gamefeed-secret: that is the alerts or the #updates channel's webhook: #game-feed needs its own: nothing changed" >&2; exit 1
  fi
done
printf '%s\n' "$hook" > "$f.new"
chmod 600 "$f.new"; mv "$f.new" "$f"
echo "gamefeed-secret: stored (${#hook} characters) in $f, mode $(stat -c %a "$f")"
