#!/bin/sh
# PiCommand: Übertragung des laufenden Desktops starten (WayVNC).
# Lauscht nur auf einer Socket-Datei, die allein dieser Benutzer öffnen darf – es wird kein Netzwerk-Port geöffnet.
# Läuft, solange die SSH-Verbindung steht, und räumt danach selbst auf. Am System wird nichts verändert.
fail() { echo "ERR|$1|$2"; exit 1; }
U=$(id -u)
XDG_RUNTIME_DIR=${XDG_RUNTIME_DIR:-/run/user/$U}; export XDG_RUNTIME_DIR
P=
for c in labwc wayfire sway; do P=$(pgrep -u "$U" -x "$c" | head -n 1); [ -n "$P" ] && break; done
if [ -z "$P" ]; then
  O=$(ps -eo user:32=,comm= 2>/dev/null | awk '$2=="labwc"||$2=="wayfire"||$2=="sway"{print $1; exit}')
  [ "$O" = lightdm ] && fail LOGIN
  [ -n "$O" ] && fail USER "$O"
  pgrep -x Xorg >/dev/null && fail X11
  command -v labwc >/dev/null || command -v wayfire >/dev/null && fail STOPPED
  fail NODESKTOP
fi
command -v wayvnc >/dev/null || fail NOVNC
WAYLAND_DISPLAY=
for s in "$XDG_RUNTIME_DIR"/wayland-*; do
  [ -S "$s" ] && { WAYLAND_DISPLAY=${s##*/}; break; }
done
[ -n "$WAYLAND_DISPLAY" ] || fail STOPPED
export WAYLAND_DISPLAY
D=$(mktemp -d "$XDG_RUNTIME_DIR/picommand.XXXXXX") || fail START "mktemp"
V=
# Auflösung eines Pi ohne Monitor merken: Die App kann sie ändern, am Ende kommt immer die alte zurück
mode() { wlr-randr 2>/dev/null | awk '/^[^ ]/{n=$1} /current/&&n~/^(HEADLESS|NOOP)-/{print n, $1; exit}'; }
R=$(mode)
cleanup() {
  if [ -n "$R" ] && [ "$(mode)" != "$R" ]; then wlr-randr --output "${R%% *}" --custom-mode "${R#* }" 2>/dev/null; fi
  [ -n "$V" ] && kill "$V" 2>/dev/null
  rm -rf "$D"
}
trap cleanup EXIT
trap 'exit 0' HUP INT TERM PIPE
: > "$D/config"
# Tastaturbelegung des Pi, damit Umlaute und Sonderzeichen stimmen
k() { sed -n "s/^$1=\"\{0,1\}\([A-Za-z0-9_-]*\).*/\1/p" /etc/default/keyboard 2>/dev/null | head -n 1; }
KL=$(k XKBLAYOUT); KV=$(k XKBVARIANT); KL=${KL:-us}; [ -n "$KV" ] && KL="$KL-$KV"
# Ab WayVNC 0.10 steht die Art der Adresse davor, vorher gab es dafür einen Schalter
if wayvnc --help 2>&1 | grep -q -- --unix-socket; then set -- -u "$D/vnc"; else set -- "unix:$D/vnc"; fi
wayvnc -C "$D/config" -S "$D/ctl" -k "$KL" -f 20 "$@" >"$D/log" 2>&1 </dev/null &
V=$!
i=0
while [ ! -S "$D/vnc" ]; do
  i=$((i + 1))
  kill -0 "$V" 2>/dev/null || fail START "$(tail -n 2 "$D/log" | tr '\n|' '  ')"
  [ $i -gt 100 ] && fail START "timeout"
  sleep 0.1
done
echo "OK|$D/vnc|$(awk '/^MemTotal/{print int($2/1024)}' /proc/meminfo)"
# Die App schickt regelmäßig ein Lebenszeichen. Schließt sie die Verbindung oder bleibt es 5 Minuten aus (WLAN weg), ist Schluss.
while [ -n "$(timeout 300 dd bs=1 count=1 2>/dev/null)" ]; do :; done
