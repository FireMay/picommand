# Wake-on-LAN
Mit Wake-on-LAN schaltet ein Netzwerk-Signal einen ausgeschalteten Computer ein.

**Wichtig:** Der Raspberry Pi selbst unterstützt das **nicht** – ein heruntergefahrener Pi lässt sich so nicht wieder einschalten. Dafür braucht es einen Stromtrenner, z. B. eine smarte Steckdose.

## Für PCs, NAS & Co.
PiCommand kann auch andere Linux-Geräte mit SSH verwalten. Bei diesen:
1. Wake-on-LAN im BIOS/UEFI des Geräts einschalten.
2. In [Verbindung bearbeiten](action:edit) die **MAC-Adresse** eintragen (am Gerät: `ip link`).
3. In der Geräteliste über ⋮ → **Aufwecken**.
