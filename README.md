# PiCommand

Eigene Android-App zum Fernsteuern von Raspberry Pis per SSH – ohne Werbung, ohne Abo.
Funktionsumfang orientiert sich an RaspController.

## Funktionen

- **Netzwerk-Scan** – findet Geräte mit SSH im WLAN und erkennt Raspberry Pis am Hostnamen/SSH-Kennung
- **Mehrere Geräte** – Passwort oder SSH-Schlüssel (RSA/ED25519), Online-Status, Zugangsdaten verschlüsselt gespeichert
- **Monitor** – CPU, Temperatur (mit Verlauf), RAM, Swap, SD-Karte, Netzwerk, Laufzeit, Last
- **Terminal** – SSH-Shell mit Sondertasten (Tab, Strg+C, Pfeile …)
- **Dateimanager** – durchsuchen, hoch-/herunterladen, umbenennen, löschen, Ordner anlegen, Texteditor, Eigenschaften
- **Befehle** – Ein-Klick-Befehle/Skripte, optional mit sudo, Rückfrage und als Widget im Monitor
- **Prozesse** – Liste nach CPU/RAM, Filter, Beenden/Erzwingen
- **GPIO** – Ein/Aus oder Impuls, Pins benennen (pinctrl oder raspi-gpio)
- **Kamera** – Foto und Live-Modus (Kameramodul oder USB-Webcam), in Galerie speichern
- **Sensoren** – DS18B20, DHT11, DHT22, BMP180, BMP280, BME280, Sense HAT
- **Info** – Modell, OS, Kernel, IP, Seriennummer, Firmware, Unterspannung/Drosselung
- **Pinout** – farbiger 40-Pin-Plan
- **Neustart, Herunterfahren, Wake-on-LAN**

## APK bauen (GitHub Actions)

1. Neues privates Repo anlegen (z. B. `picommand`) und den kompletten Inhalt dieses Ordners hochladen
   (wichtig: auch den versteckten Ordner `.github`).
2. Unter **Actions** startet „APK bauen“ automatisch (oder manuell per „Run workflow“).
3. Nach ca. 5 Minuten im Lauf unten unter **Artifacts** → `PiCommand-APK` herunterladen, entpacken, installieren.
4. Für ein Release mit APK-Download: Tag `v1.0.0` setzen.

Der Debug-Schlüssel liegt fest im Repo (`app/debug.keystore`), daher lassen sich neue Builds
einfach über die alte Version installieren.

## Voraussetzungen auf dem Pi

- SSH aktiviert (`sudo raspi-config` → Interface Options → SSH)
- Neustart/Herunterfahren/sudo-Befehle: Passwort im Gerät hinterlegen oder passwortloses sudo
- GPIO: `pinctrl` (aktuelles Raspberry Pi OS) oder `raspi-gpio`
- Kamera: `rpicam-still`/`libcamera-still` (Kameramodul) oder `fswebcam` (USB)
- Sensoren: siehe Hinweis im Sensor-Dialog. Bei Python-venv den Pfad unter „Python für Sensoren“ eintragen.

## Hinweise

- Der Host-Schlüssel des Pi wird nicht geprüft (wie bei vielen Heimnetz-Apps). Nur im eigenen Netz/VPN nutzen.
- Das Terminal ist ein einfacher Emulator: Shell-Befehle laufen gut, Vollbild-Programme wie `nano` oder `htop` nur eingeschränkt.
