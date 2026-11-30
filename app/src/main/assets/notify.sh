#!/bin/sh
# PiCommand: Meldung ans Handy schicken (über ntfy)
# Aufruf:  picommand-notify "Text" ["Titel"] [Wichtigkeit 1-5]
CONF=/etc/picommand-notify.conf
[ -r "$CONF" ] || { echo "picommand-notify ist nicht eingerichtet" >&2; exit 1; }
. "$CONF"
MSG="${1:-Ping}"
TITLE="${2:-$(hostname)}"
PRIO="${3:-3}"
case "$PRIO" in [1-5]) ;; *) PRIO=3 ;; esac
# Text sicher für JSON aufbereiten (Backslash, Anführungszeichen, Zeilenumbrüche)
esc() { printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/\t/ /g' | awk 'NR>1{printf "\\n"} {printf "%s", $0}'; }
BODY="{\"topic\":\"$TOPIC\",\"title\":\"$(esc "$TITLE")\",\"message\":\"$(esc "$MSG")\",\"priority\":$PRIO,\"tags\":[\"computer\"]}"
curl -fsS -m 20 -H "Content-Type: application/json" -d "$BODY" "$SERVER" >/dev/null
