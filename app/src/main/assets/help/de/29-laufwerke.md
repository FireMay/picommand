# Laufwerke (USB)
Unter [Laufwerke](action:drives) siehst du alle USB-Sticks, Festplatten und SD-Karten-Partitionen.

## Einbinden
- **Einbinden** macht ein Laufwerk unter `/mnt/<Name>` verfügbar
- **Aushängen** vor dem Abziehen – sonst können Daten verloren gehen
- Systemlaufwerke (SD-Karte mit dem System) sind gesperrt

## Beim Start einbinden
Der Schalter trägt das Laufwerk dauerhaft ein (in `/etc/fstab`, vorher wird eine Sicherung angelegt). Fehlt das Laufwerk einmal, startet der Pi trotzdem normal.

Tipp: Eingebundene Laufwerke eignen sich als Ziel für das [Backup](action:backup) oder als [Freigabe im Netz](action:samba).
