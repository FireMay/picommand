# System aktualisieren
Halte deinen Pi aktuell – das schließt Sicherheitslücken.

## Mit PiCommand
Im Gerätemenü zeigt die Leiste oben, ob Updates verfügbar sind. Tippe darauf und dann auf **Alle installieren**. Das Update läuft auf dem Pi im Hintergrund weiter, auch wenn die Verbindung abbricht. Am Ende siehst du, ob ein Neustart nötig ist.

## Von Hand im Terminal
```
sudo apt update
sudo apt full-upgrade
```
Wird ein Neustart empfohlen:
```
sudo reboot
```

Tipp: Vor großen Updates eine Sicherung der SD-Karte machen.
