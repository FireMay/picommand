# Meldungen vom Pi
Dein Pi kann dir selbst Nachrichten aufs Handy schicken – aus eigenen Skripten, Zeitplänen oder beim Hochfahren. PiCommand nutzt dafür den kostenlosen Dienst **ntfy**.

## Einrichten
1. Öffne [Meldungen](action:notify) und tippe auf **Einrichten**.
2. PiCommand installiert auf dem Pi den Befehl `picommand-notify`.
3. **Testmeldung senden** – die Meldung kommt bei der nächsten Abfrage.

## Benutzen
In eigenen Skripten oder [Zeitplänen](action:cron):
```
picommand-notify "Backup fertig"
picommand-notify "Pumpe läuft trocken!" "Garten" 5
```
Zweiter Wert = Titel, dritter = Wichtigkeit (1–5).

## Sofort statt verzögert
PiCommand ruft Meldungen beim Öffnen und bei der Hintergrundprüfung ab (bis zu 15 Minuten verzögert). Für **sofortige** Meldungen installiere zusätzlich die App **ntfy** und tippe auf **In ntfy abonnieren**.

Hinweis: Wer das Thema (den Namen) kennt, kann die Meldungen mitlesen. PiCommand erzeugt deshalb einen langen Zufallsnamen – gib ihn nicht weiter.
