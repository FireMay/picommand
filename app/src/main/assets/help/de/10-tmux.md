# tmux: Terminal, das nichts vergisst
Normalerweise beendet ein Verbindungsabbruch alle Programme im Terminal. Mit **tmux** laufen sie auf dem Pi weiter – PiCommand verbindet sich danach automatisch wieder in dieselbe Sitzung.

## Einrichten
1. Im [Terminal](action:terminal):
```
sudo apt install tmux
```
2. In [Verbindung bearbeiten](action:edit) den Haken bei **Terminal in tmux starten** setzen.

## Nützliche Tasten (Strg+B, danach …)
- **[** – zurückblättern (mit **q** beenden)
- **c** – neues Fenster, **n** – nächstes Fenster
- **d** – Sitzung verlassen, sie läuft weiter
