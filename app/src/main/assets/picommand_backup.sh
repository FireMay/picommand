#!/bin/sh
# PiCommand-Skript 2 (Nummer bei jeder Änderung erhöhen)
# Erstellt ein .tar.gz der eingestellten Ordner. Liest /etc/picommand-backup.conf (PATHS, TARGET, KEEP); optional Ziel als 1. Argument.
. /etc/picommand-backup.conf || exit 1
T="${1:-$TARGET}"
[ -n "$T" ] || { echo "Kein Ziel"; exit 1; }
mkdir -p "$T" || exit 1
# Sicherungen enthalten Passwörter und Schlüssel: nur root darf sie lesen (auch die älteren)
umask 077
chmod 600 "$T"/$(hostname)-*.tar.gz "$T"/$(hostname)-image-*.img.gz 2>/dev/null
ERR=$(mktemp) || exit 1
trap 'rm -f "$ERR"' EXIT
f="$T/$(hostname)-$(date +%Y-%m-%d_%H%M).tar.gz"
cd / || exit 1
tar -czpf "$f.part" --exclude='*/.cache' --exclude='*/.picommand-trash' --exclude='*/.picommand-tmp' $PATHS 2>"$ERR"
rc=$?
# tar meldet 1, wenn sich Dateien während der Sicherung geändert haben – das ist ok
if [ $rc -le 1 ] && [ -s "$f.part" ]; then mv "$f.part" "$f"; else rm -f "$f.part"; cat "$ERR"; exit 1; fi
if [ -z "$1" ] && [ "${KEEP:-0}" -gt 0 ]; then
  ls -1t "$T"/$(hostname)-*.tar.gz 2>/dev/null | tail -n +$((KEEP+1)) | while IFS= read -r x; do rm -f -- "$x"; done
fi
echo "$f"
