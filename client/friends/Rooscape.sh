#!/bin/sh
# Rooscape (README.txt), Linux: run this to play (double-click and "Run", or ./Rooscape.sh in a terminal). Rooscape's
# own launcher, beside Rooscape.bat: the client finishes an update it downloaded itself and restarts (AcademyRelaunch).
cd "$(dirname "$0")" || exit 1
if [ ! -x runtime/bin/java ]; then
  echo "The game has to be unzipped first: unzip the downloaded file, then run Rooscape.sh in the new folder." >&2
  exit 1
fi
# Rooscape's entry in the desktop's app menu (KDE, GNOME and others read ~/.local/share/applications), written each
# start so it follows the folder if it moves; StartupWMClass is the window's class (GameShell.rooscapeWindowClass)
here=$(pwd)
apps="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
if mkdir -p "$apps" 2>/dev/null; then
  cat > "$apps/rooscape.desktop.tmp" <<DESKTOP
[Desktop Entry]
Type=Application
Name=Rooscape
Comment=Play Rooscape
Exec="$here/Rooscape.sh"
Path=$here
Icon=$here/rooscape.png
Terminal=false
Categories=Game;
StartupWMClass=Rooscape
DESKTOP
  mv -f "$apps/rooscape.desktop.tmp" "$apps/rooscape.desktop"
fi
exec runtime/bin/java --add-opens java.desktop/sun.awt.X11=ALL-UNNAMED -jar client.jar --config config.json "$@"
