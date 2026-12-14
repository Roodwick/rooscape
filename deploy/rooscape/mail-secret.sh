#!/usr/bin/env bash
# Rooscape: the mail service's key goes into the host's secrets.env, typed here and nowhere else.
#
#   deploy/rooscape/mail-secret.sh            asks for the key (not shown as it is typed or pasted) and stores it
#   deploy/rooscape/mail-secret.sh --remove   takes the mail sender's two lines out again
#
# Run as rooscape. The website's sender reads MAIL_USER and MAIL_PASSWORD (deploy/docker/services.yml); the service
# Rooscape uses takes the user `resend` and the key as the password. The key is never printed, never an argument
# (arguments show in `ps`) and never in the tree. The file as it was is kept beside it (secrets.env.bak-mail, 600);
# `just up services` then hands the website its new environment.
set -euo pipefail
f="${ROOSCAPE_SECRETS:-/home/rooscape/osrs-academy/secrets.env}"
[ -f "$f" ] || { echo "mail-secret: no $f" >&2; exit 1; }
umask 077
if [ "${1:-}" = "--remove" ]; then
  cp -p "$f" "$f.bak-mail"
  grep -v -e '^MAIL_USER=' -e '^MAIL_PASSWORD=' "$f.bak-mail" > "$f.new" || true
  chmod 600 "$f.new"; mv "$f.new" "$f"
  echo "mail-secret: the mail sender's lines are out of secrets.env (the file before: $f.bak-mail)"
  exit 0
fi
[ $# -eq 0 ] || { echo "mail-secret: the key is typed when asked, never given as an argument" >&2; exit 1; }
printf 'Paste the mail key and press Enter (it is not shown): ' >&2
IFS= read -rs key
printf '\n' >&2
case "$key" in
  re_*) ;;
  *) echo "mail-secret: that does not start with re_ as the service's keys do: nothing changed" >&2; exit 1 ;;
esac
if ! printf '%s' "$key" | grep -Eq '^re_[A-Za-z0-9_]{16,100}$'; then
  echo "mail-secret: the key has a space or an odd character, or is cut short: nothing changed" >&2; exit 1
fi
cp -p "$f" "$f.bak-mail"
{ grep -v -e '^MAIL_USER=' -e '^MAIL_PASSWORD=' "$f.bak-mail" || true; printf 'MAIL_USER=resend\nMAIL_PASSWORD=%s\n' "$key"; } > "$f.new"
chmod 600 "$f.new"; mv "$f.new" "$f"
echo "mail-secret: stored (${#key} characters) in secrets.env, mode $(stat -c %a "$f"); the file before: $f.bak-mail"
