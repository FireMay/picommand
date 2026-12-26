# Erste Schritte: Pi vorbereiten
PiCommand verbindet sich per **SSH** mit deinem Pi. SSH muss auf dem Pi eingeschaltet sein.

Noch keinen Pi? Schau dir die App erst mal im [Demomodus](help:44-demo) an.

## Neuer Pi (SD-Karte noch nicht beschrieben)
Ohne PC geht es [direkt am Handy](help:26-neuer-pi). Mit PC so:
1. Installiere den **Raspberry Pi Imager** am PC.
2. Wähle Modell, Betriebssystem (Raspberry Pi OS) und SD-Karte.
3. Bei der Frage nach den Einstellungen auf **Bearbeiten** tippen:
- Benutzername und Passwort festlegen
- WLAN eintragen (falls kein Kabel)
- Reiter **Dienste**: **SSH aktivieren** (mit Passwort)
4. Schreiben, Karte in den Pi, einschalten, 1–2 Minuten warten.

## Pi läuft schon
Mit Bildschirm und Tastatur am Pi:
```
sudo raspi-config
```
Dort **Interface Options → SSH → Yes** wählen.

## In PiCommand hinzufügen
- Tippe in der Geräteliste auf **Netzwerk scannen**. Pis werden markiert.
- Oder **Raspberry Pi hinzufügen**, dann **Mein Pi läuft schon** und IP-Adresse, Benutzer und Passwort eintragen.
- Mit **Verbindung testen** prüfst du sofort, ob alles stimmt.
