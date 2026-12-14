# GPIO-Projekte
In [GPIO](action:gpio) oben über das Werkzeug-Symbol findest du fertige Vorlagen:
- **Taster startet Befehl** – z. B. Pi per Knopfdruck herunterfahren
- **Bewegungsmelder meldet sich** – Nachricht aufs Handy (über [Meldungen](action:notify)) oder eigener Befehl
- **Lüfter nach Temperatur** – über Transistor oder Relais, mit 5 °C Abstand beim Ausschalten
- **Status-LED** – leuchtet, solange der Pi läuft
- **LED-Test** – blinkt 5-mal zum Prüfen der Verkabelung

PiCommand zeigt bei jeder Vorlage, an welche Pins was kommt, und richtet sie als Dienst ein – sie laufen nach einem Neustart automatisch weiter. Unter **Eingerichtet** lassen sie sich wieder entfernen.

Wichtig: Nie Motoren oder Lüfter direkt an einen GPIO-Pin anschließen – immer über Transistor oder Relais. Die [Pinbelegung](action:pinout) hilft beim Verkabeln.
