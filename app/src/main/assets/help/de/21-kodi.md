# Kodi & LibreELEC
## Was PiCommand erkennt
Läuft auf dem Pi **LibreELEC** oder ist **Kodi** installiert, erkennt PiCommand das beim Öffnen des Geräts. Dann erscheint die Kachel **Kodi**. Bei LibreELEC werden Funktionen ausgeblendet, die dort nicht laufen (z. B. Docker, Sensoren, Pi-Updates).

## Anmelden bei LibreELEC
- Benutzer: **root**
- Passwort ab Werk: **libreelec** – bitte ändern! Im [Terminal](action:terminal):
```
passwd
```
Danach das neue Passwort unter Verbindung bearbeiten eintragen.

## Kodi-Steuerung einschalten
Für Bibliothek, Texteingabe und Nachrichten braucht Kodi seinen Webserver:
1. In Kodi: **Einstellungen → Dienste → Steuerung**
2. **Steuerung über HTTP erlauben** einschalten
3. Benutzername und Passwort festlegen (Port meist 8080)
4. In PiCommand in der [Kodi](action:kodi)-Kachel über das Zahnrad eintragen

Log, Vorschaubilder, Backup und Einstellungsdateien funktionieren auch ohne.

## Kodi-Log
Liegt bei LibreELEC unter `/storage/.kodi/temp/kodi.log`. In der Kodi-Kachel kannst du es ansehen, nur Fehler anzeigen, durchsuchen, herunterladen oder teilen – praktisch für Fragen im Forum. Achtung: Im Log können Pfade und Adressen stehen, also vor dem Posten kurz drüberschauen.

## Versteckte Ordner
Der Ordner `.kodi` beginnt mit einem Punkt und ist deshalb versteckt. In [Dateien](action:files) über das Menü **Versteckte anzeigen** einschalten – PiCommand merkt sich das pro Gerät. Häufige Orte kannst du dort als **Lesezeichen** speichern.

## config.txt bei LibreELEC
Liegt unter `/flash/config.txt` und ist normalerweise schreibgeschützt. Der [config.txt](action:bootconfig)-Editor macht sie zum Speichern kurz beschreibbar und schützt sie danach wieder.
