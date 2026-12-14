# Firewall & Fail2ban
Unter [Firewall](action:firewall) schützt du den Pi in zwei Schritten.

## Firewall (ufw)
Die Firewall lässt nur Verbindungen zu, die du erlaubst.
1. **Firewall installieren** (einmalig)
2. **Firewall einrichten** – SSH bleibt immer erlaubt, damit du dich nicht aussperrst
3. Die gefundenen Dienste (z. B. Pi-hole, Home Assistant) anhaken, die erreichbar bleiben sollen
4. Optional **Nur aus dem Heimnetz und Tailscale** – dann kommt von außen niemand an diese Dienste

Einzelne Regeln lassen sich später löschen; **Ausschalten** macht alles wieder offen.

Hinweis: Docker-Container mit freigegebenen Ports umgehen die Firewall.

## Fail2ban
Sperrt Adressen, die mehrfach falsche SSH-Passwörter probieren (10 Minuten nach 5 Fehlversuchen). Gesperrte Adressen siehst du in PiCommand und kannst sie wieder entsperren.
