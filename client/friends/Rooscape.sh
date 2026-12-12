#!/bin/sh
# Rooscape (README.txt), Linux: run this to play (double-click and "Run", or ./Rooscape.sh in a terminal). Rooscape's
# own launcher, beside Rooscape.bat: the client finishes an update it downloaded itself and restarts (AcademyRelaunch).
cd "$(dirname "$0")" || exit 1
if [ ! -x runtime/bin/java ]; then
  echo "The game has to be unzipped first: unzip the downloaded file, then run Rooscape.sh in the new folder." >&2
  exit 1
fi
exec runtime/bin/java -jar client.jar --config config.json "$@"
