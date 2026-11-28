<p align="center"><img src="logo.svg" width="128" alt="PiCommand"></p>

# PiCommand

**Control your Raspberry Pi over SSH – no ads, no subscription, no tracking.**
**Raspberry Pis per SSH steuern – ohne Werbung, ohne Abo, ohne Tracking.**

[Deutsch weiter unten](#deutsch)

<p align="center">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/01-geraete.png" width="200" alt="01-geraete">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/02-menue.png" width="200" alt="02-menue">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/03-monitor.png" width="200" alt="03-monitor">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/09-dateien.png" width="200" alt="09-dateien">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/04-dienste.png" width="200" alt="04-dienste">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/05-gpio.png" width="200" alt="05-gpio">
</p>


## Features

- **Network scan** – finds SSH devices on your Wi-Fi and flags likely Raspberry Pis
- **Multiple devices** – password or SSH key (RSA/ED25519), online status, credentials stored encrypted
- **Monitor** – CPU, temperature (with history), RAM, swap, storage, network, uptime, load
- **Terminal** – SSH shell with special keys (Tab, Ctrl+C, arrows …)
- **File manager** – browse, upload/download, rename, delete, create folders, text editor
- **Commands** – one-tap commands/scripts, optional sudo, confirmation and dashboard widgets
- **Processes** – sort by CPU/RAM, filter, terminate/kill
- **Services** – list systemd services, start/stop/restart, enable/disable autostart
- **Docker** – containers: start/stop/restart, logs, stats
- **Logs** – journalctl viewer with service/priority filter, search and live mode
- **Background monitoring** – notifications when a Pi goes offline, overheats, runs out of space or reports under-voltage, plus a home-screen widget
- **Security** – host key pinning (warns if a Pi's identity changes), in-app SSH key generation and setup, biometric app lock, encrypted backup/restore
- **GPIO** – on/off or pulse, custom pin names (`pinctrl` or `raspi-gpio`)
- **Camera** – photo and live mode (camera module or USB webcam), save to gallery
- **Sensors** – DS18B20, DHT11, DHT22, BMP180, BMP280, BME280, Sense HAT
- **Info** – model, OS, kernel, IP, serial, firmware, under-voltage/throttling
- **Pinout** – colour-coded 40-pin header
- **Reboot, shutdown, Wake-on-LAN**

## Support

PiCommand is free and stays free. If you like it, you can [buy me a coffee on Ko-fi](https://ko-fi.com/firemay95701). ☕

## Download

Get the latest APK from [Releases](../../releases).

## Requirements on the Pi

- SSH enabled (`sudo raspi-config` → Interface Options → SSH)
- Reboot/shutdown/sudo commands: store the password or use passwordless sudo
- GPIO: `pinctrl` (current Raspberry Pi OS) or `raspi-gpio`
- Camera: `rpicam-still`/`libcamera-still` or `fswebcam` (USB)
- Sensors: see hint in the sensor dialog; set a venv Python path if needed
- Docker (optional): user in the `docker` group, otherwise sudo is used

## Building

Every push to `main` builds a signed release APK via GitHub Actions.
Forks without the signing secrets get an APK signed with a debug key.

## License

[GNU GPL v3](LICENSE)

Raspberry Pi is a trademark of Raspberry Pi Ltd. PiCommand is an independent project and is not affiliated with or endorsed by Raspberry Pi Ltd.

---

## Deutsch

PiCommand ist eine kostenlose Android-App zum Fernsteuern von Raspberry Pis per SSH – inspiriert von RaspController, aber ohne Werbung und ohne Abo.

**Funktionen:** Netzwerk-Scan, mehrere Geräte, Monitor, Terminal, Dateimanager, Ein-Klick-Befehle, Prozesse, Dienste, Docker, Logs, Hintergrund-Überwachung mit Benachrichtigungen und Widget, Host-Schlüssel-Prüfung, SSH-Schlüssel per Knopfdruck, App-Sperre, verschlüsselte Sicherung, GPIO, Kamera, Sensoren, Geräte-Info, Pinout, Neustart/Herunterfahren und Wake-on-LAN.

**Unterstützen:** PiCommand ist kostenlos. Wenn dir die App gefällt, freue ich mich über einen [Kaffee auf Ko-fi](https://ko-fi.com/firemay95701).

**Download:** aktuelle APK unter [Releases](../../releases).

**Voraussetzungen auf dem Pi:** SSH aktiviert; für Neustart und sudo-Befehle Passwort im Gerät hinterlegen. Details siehe oben.

**Hinweise:** Das Terminal ist ein einfacher Emulator; Vollbild-Programme wie `nano` oder `htop` laufen nur eingeschränkt.

Raspberry Pi ist eine Marke von Raspberry Pi Ltd. PiCommand ist ein unabhängiges Projekt ohne Verbindung zu Raspberry Pi Ltd.
