#!/bin/sh
# Rooscape (README.txt), Linux: run this to play (double-click and "Run", or ./Rooscape.sh in a terminal). Rooscape's
# own launcher, beside Rooscape.bat: the client finishes an update it downloaded itself and restarts (AcademyRelaunch).
cd "$(dirname "$0")" || exit 1
if [ ! -x runtime/bin/java ]; then
  echo "The game has to be unzipped first: unzip the downloaded file, then run Rooscape.sh in the new folder." >&2
  exit 1
fi
# Installed like other games: run from the downloaded folder, this copies the game to ~/.local/share/rooscape and
# starts it from there, so the download can be deleted. What the installed game keeps (the jar it updated itself to,
# saved logins, settings) stays; the download's jar replaces it only when the download is a newer build (its stamp).
here=$(pwd)
share="${XDG_DATA_HOME:-$HOME/.local/share}"
home="$share/rooscape"
if [ "$here" != "$home" ] && [ -z "${ROOSCAPE_HERE:-}" ]; then
  stamp() { python3 -c 'import sys,zipfile; print(zipfile.ZipFile(sys.argv[1]).read("academy-stamp.txt").decode().strip())' "$1" 2>/dev/null || echo 0; }
  mkdir -p "$home" || exit 1
  newer=yes
  if [ -f "$home/client.jar" ] && [ "$(stamp client.jar)" -le "$(stamp "$home/client.jar")" ] 2>/dev/null; then newer=no; fi
  for f in * ; do
    [ "$f" = client.jar ] && continue
    rm -rf "${home:?}/$f.rooscape-new" && cp -R "$f" "$home/$f.rooscape-new" && rm -rf "${home:?}/$f" && mv "$home/$f.rooscape-new" "$home/$f" || exit 1
  done
  if [ "$newer" = yes ]; then cp client.jar "$home/client.jar" && rm -f "$home/client.jar.sig" "$home/client.jar.new" "$home/client.jar.new.sig"; fi
  echo "Rooscape is installed in $home and in your app menu: you can delete this downloaded folder."
  exec "$home/Rooscape.sh" "$@"
fi
# Rooscape's entry in the desktop's app menu (KDE, GNOME and others read ~/.local/share/applications), written each
# start; StartupWMClass is the window's class (GameShell.rooscapeWindowClass)
apps="$share/applications"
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
