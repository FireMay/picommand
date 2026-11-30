# Steuerung mit Tasker
Mit Tasker (oder MacroDroid, Automate …) kann PiCommand automatisch Aktionen ausführen – z. B. beim Nachhausekommen ein GPIO schalten oder nachts den Pi herunterfahren.

## Einrichten
1. In PiCommand unter **Einstellungen → Externe Steuerung** einschalten.
2. In Tasker: neuer Task → **+** → **Plugin → PiCommand**.
3. Gerät und Aktion wählen, speichern.

## Aktionen
- Gespeicherten Befehl ausführen
- Eigenen Befehl ausführen (Tasker-Variablen wie %DATE gehen)
- GPIO ein-/ausschalten
- Neustart, Herunterfahren, Wake-on-LAN
- Status abfragen

## Ergebnis weiterverwenden
Nach der Aktion stehen in Tasker diese Variablen bereit:
- **%pc_output** – Ausgabe des Befehls
- **%pc_exit** – Rückgabewert (0 = OK)
- **%pc_temp**, **%pc_cpu**, **%pc_mem**, **%pc_disk** – bei „Status abfragen“

Sicherheit: Nur Aufträge, die in PiCommand selbst angelegt wurden, werden ausgeführt. Schaltest du die externe Steuerung aus, funktioniert keiner mehr.
