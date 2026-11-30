# Erste Schritte: Pi vorbereiten
PiCommand verbindet sich per **SSH** mit deinem Pi. SSH muss auf dem Pi eingeschaltet sein.

## Neuer Pi (SD-Karte noch nicht beschrieben)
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
- Oder **Raspberry Pi hinzufügen** und IP-Adresse, Benutzer und Passwort eintragen.
- Mit **Verbindung testen** prüfst du sofort, ob alles stimmt.
