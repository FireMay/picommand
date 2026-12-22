# Backup
Mit [Backup](action:backup) sicherst du die wichtigsten Ordner deines Pi.

## Aufs Handy
Wähle, was gesichert wird (Benutzerordner, /etc, Docker-Daten, eigene Ordner) und tippe auf **Jetzt sichern**. Das Archiv (.tar.gz) landet auf dem Handy. Mit **Vom Handy zurückspielen** kommt es wieder auf den Pi.

## Automatisch nach Zeitplan
Gib einen Zielordner auf einem USB-Laufwerk oder einer eingebundenen NAS-Freigabe an (siehe [Laufwerke](action:drives)), wähle täglich oder wöchentlich und wie viele Sicherungen behalten werden. Der Pi sichert dann selbst – auch wenn das Handy aus ist.

## Ganze SD-Karte als Image
Sichert die komplette Karte als .img.gz. So eine Datei kannst du später mit **Neuen Pi einrichten** (Hauptmenü) oder dem Raspberry Pi Imager auf eine neue Karte schreiben – der Pi ist dann wieder genau wie vorher.

## Wer kann die Sicherungen lesen?
Sicherungen von `/etc` enthalten auch Passwort-Hashes und Schlüssel. PiCommand legt sie deshalb so an, dass auf dem Pi nur root sie lesen kann. Auf FAT-/exFAT-Sticks und NAS-Freigaben gibt es diesen Schutz nicht: Bewahre den Stick sicher auf und beschränke den Zugriff auf die Freigabe.
