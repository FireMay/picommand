# Dienste, Prozesse & Logs
## Dienste
[Dienste](action:services) sind Programme, die im Hintergrund laufen (z. B. SSH, Docker, Pi-hole). Du kannst sie starten, stoppen, neu starten und festlegen, ob sie beim Hochfahren starten.

### Eigener Autostart-Dienst
Oben auf **+** tippen, Name und Befehl eintragen (mit vollem Pfad, z. B. `/usr/bin/python3 /home/pi/skript.py`). PiCommand legt den Dienst an, startet ihn sofort und künftig bei jedem Hochfahren. Auf Wunsch wird er nach einem Absturz neu gestartet und wartet auf das Netzwerk.

## Prozesse
[Prozesse](action:processes) zeigt, was gerade läuft und wie viel CPU und Arbeitsspeicher es braucht. Hängende Programme lassen sich beenden.

## Logs
[Logs](action:logs) zeigt das Systemprotokoll – hilfreich, wenn ein Dienst nicht startet. Auch der [Pi-Doktor](action:doctor) weist auf abgestürzte Dienste hin.
