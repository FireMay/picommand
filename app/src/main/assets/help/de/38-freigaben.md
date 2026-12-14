# Pi als NAS (Freigaben)
Mit [Freigaben](action:samba) wird ein Ordner oder USB-Laufwerk im Heimnetz sichtbar – am PC, Mac, Handy oder Fernseher wie ein Netzlaufwerk.

## Einrichten
1. **Samba installieren** (einmalig)
2. **Passwort festlegen** – damit meldest du dich beim Verbinden an (Benutzername = dein Pi-Benutzer)
3. Oben auf **+**, Namen und Ordner wählen, z. B. ein [Laufwerk](action:drives) unter /mnt

## Verbinden
- **Windows:** im Explorer `\\pi-adresse\Name` eingeben
- **Mac:** Finder → Gehe zu → Mit Server verbinden → `smb://pi-adresse/Name`
- **Android:** Dateimanager mit Netzwerkzugriff (z. B. „Dateien“ oder Solid Explorer) → SMB

Die genauen Adressen zeigt PiCommand bei jeder Freigabe an. Beim Entfernen einer Freigabe bleiben die Dateien erhalten.
