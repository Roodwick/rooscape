#!/usr/bin/env bash
# Rooscape: sign the client toddserver built and put it on the website, from Toddwick's desktop:
#   deploy/rooscape/release-client.sh
# Upstream signs and places the client in `just ship`, run from the machine that holds the signing key against a
# remote host. Rooscape builds on toddserver itself (`just up`, host: local) and keeps the key on the desktop only
# (~/.config/osrs-academy/client-signing.pem; 03-DECISIONS.md), so this does the signing part alone:
#   1. toddserver (as rooscape) reports the built jar's sha256, build stamp and the public key inside it;
#   2. the desktop checks that key is its own and signs, as ship.sh does: client.jar.sig over the jar (signed from its
#      sha256, so the jar never leaves the server and the key never goes there) and client.jar.stamp.sig over
#      "<stamp>:<sha256>";
#   3. toddserver checks the jar is still the one signed, writes both signatures beside it (the world's
#      /api/client/version serves them) and lays out <data_dir>/web/client with deploy/client_files.py, where Caddy
#      serves the downloads and version.json (https://<domain>/client/).
# Each ssh asks for the sudo password on toddserver (the prompt may not show: type it and press Enter).
set -euo pipefail
key=${ROOSCAPE_SIGNING_KEY:-$HOME/.config/osrs-academy/client-signing.pem}
host=${ROOSCAPE_HOST:-toddserver}
[ -f "$key" ] || { echo "release-client: no signing key at $key"; exit 1; }
remote() { # remote <script> [args]: the script run as rooscape on toddserver; its args are hex and base64 only
  local s; s=$(printf '%s' "$1" | base64 -w0); shift
  # sudo keeps the terminal as its input (its password prompt); the script reaches bash through a pipe inside rooscape's shell
  ssh -t "$host" "sudo -iu rooscape bash -c 'echo $s | base64 -d | bash -s -- $*'"
}
read_jar='set -euo pipefail
cd /home/rooscape/osrs-academy/express/data/academy/client
sha=$(sha256sum client.jar | cut -d" " -f1)
python3 -c "import sys,zipfile; z=zipfile.ZipFile(\"client.jar\"); r=lambda n: z.read(n).decode().strip() if n in z.namelist() else \"-\"; print(\"ROOSCAPE-JAR\", sys.argv[1], r(\"academy-build.txt\"), r(\"academy-stamp.txt\"), r(\"academy-update-key.txt\"))" "$sha"'
echo "Asking toddserver for the built client (sudo password for toddserver):"
answer=$(remote "$read_jar" | tr -d '\r') || true
line=$(printf '%s\n' "$answer" | grep -o 'ROOSCAPE-JAR .*' | tail -1) || true
[ -n "$line" ] || { printf '%s\n' "$answer"; echo "release-client: toddserver did not answer with the jar"; exit 1; }
read -r _ sha build stamp pub <<<"$line"
[[ $sha =~ ^[0-9a-f]{64}$ && $stamp =~ ^[0-9]+$ && $build =~ ^[0-9a-z-]+$ ]] || { echo "release-client: unexpected answer: $line"; exit 1; }
mine=$(openssl pkey -in "$key" -pubout -outform DER | openssl base64 -A)
[ "$pub" = "$mine" ] || { echo "release-client: the jar on toddserver (build $build) carries another public key, not $key's: build and place the client from the rooscape branch first (just client place)"; exit 1; }
sig=$(python3 -c 'import sys; sys.stdout.buffer.write(bytes.fromhex(sys.argv[1]))' "$sha" | openssl pkeyutl -sign -inkey "$key" -pkeyopt digest:sha256 | openssl base64 -A)
stampsig=$(printf '%s:%s' "$stamp" "$sha" | openssl dgst -sha256 -sign "$key" | openssl base64 -A)
echo "Signed build $build ($sha). Placing it (sudo password for toddserver again):"
place='set -euo pipefail
cd /home/rooscape/osrs-academy/express/data/academy/client
[ "$(sha256sum client.jar | cut -d" " -f1)" = "$1" ] || { echo "release-client: client.jar changed since it was signed: run this again"; exit 1; }
printf "%s" "$2" > client.jar.sig && printf "%s" "$3" > client.jar.stamp.sig
build=$(python3 /home/rooscape/rooscape-src/deploy/client_files.py client.jar client.jar.sig client.jar.stamp.sig "Rooscape update" /home/rooscape/osrs-academy/web/client $(ls rooscape-*.zip 2>/dev/null))
echo "ROOSCAPE-PLACED $build"; ls -l /home/rooscape/osrs-academy/web/client/version.json "/home/rooscape/osrs-academy/web/client/$build"'
out=$(remote "$place" "$sha" "$sig" "$stampsig" | tr -d '\r')
echo "$out" | grep -v '^\[sudo\]'
echo "$out" | grep -q "ROOSCAPE-PLACED $build" || { echo "release-client: not placed"; exit 1; }
echo "release-client: build $build is signed and on the website's downloads"
