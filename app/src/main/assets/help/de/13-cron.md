# Zeitpläne (Cron)
Mit Cron führt der Pi Befehle automatisch zu festen Zeiten aus – z. B. ein Backup jede Nacht.

## Mit PiCommand
1. Öffne [Zeitpläne](action:cron).
2. **Neuer Zeitplan**: Befehl eintragen und auswählen, wann er laufen soll.
3. Mit ▶ kannst du den Befehl sofort testen.

## Tipps
- Ausgaben mitschreiben: am Ende des Befehls `>> /tmp/job.log 2>&1` anhängen.
- Immer vollständige Pfade verwenden, z. B. `/usr/bin/python3 /home/pi/skript.py`.
- Für Befehle mit Administratorrechten oben **root (sudo)** wählen.
- Mit [Meldungen vom Pi](help:14-meldungen) kann ein Zeitplan dir Bescheid geben, z. B. `picommand-notify "Backup fertig"`.
