<p align="center"><img src="logo.svg" width="128" alt="PiCommand"></p>

<h1 align="center">PiCommand</h1>

<p align="center">
<b>Control your Raspberry Pi from your Android phone – free, no ads, no subscription, no tracking.</b><br>
<b>Raspberry Pis vom Android-Handy steuern – kostenlos, ohne Werbung, ohne Abo, ohne Tracking.</b>
</p>

<p align="center">
  <a href="https://github.com/FireMay/picommand/releases/latest/download/PiCommand.apk"><img src="https://img.shields.io/badge/Download-APK-6CC24A?style=for-the-badge&logo=android&logoColor=white" alt="Download APK"></a>
  <a href="https://github.com/FireMay/picommand/releases/latest"><img src="https://img.shields.io/github/v/release/FireMay/picommand?style=for-the-badge&label=Version&color=555" alt="Version"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-555?style=for-the-badge" alt="GPLv3"></a>
</p>

<p align="center"><a href="#deutsch">🇩🇪 Deutsch weiter unten</a></p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01-geraete.png" width="200" alt="Devices">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02-menue.png" width="200" alt="Device menu">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03-monitor.png" width="200" alt="Monitor">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/04-pi-doktor.png" width="200" alt="Pi Doctor">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05-firewall.png" width="200" alt="Firewall">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/06-gpio-projekte.png" width="200" alt="GPIO projects">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/07-befehl-erklaert.png" width="200" alt="Command explainer">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/08-meldungs-verlauf.png" width="200" alt="Alert history">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/09-uebersicht.png" width="200" alt="Overview">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/10-neuer-pi.png" width="200" alt="Set up a new Pi">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/11-backup.png" width="200" alt="Backup">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/12-dateien.png" width="200" alt="Files">
</p>

## Why PiCommand?

I liked RaspController, but not the ads and the subscription. So I built my own app: everything in one place, free, open source, and it stays that way. No account, no cloud – the app talks directly to your Pi over SSH.

## Highlights

- **Desktop** – see and control the Pi's normal graphical interface on your phone, with mouse, keyboard and zoom. No monitor needed, runs entirely through SSH without opening a port (Raspberry Pi OS with desktop, Bookworm or later)
- **AI access (MCP)** – connect your Pi to Claude, ChatGPT, Gemini CLI, local AI (LM Studio, Open WebUI) or coding tools and just ask "How is my Pi doing?" – read-only, with secret key and access log
- **Set up a new Pi from your phone (beta)** – write Raspberry Pi OS to an SD card via a USB card reader, with Wi-Fi, user and SSH key already configured. Insert, power on, done.
- **Pi Doctor** – checks temperature, power supply, storage, crashed services, updates and security, and fixes common problems with one tap
- **App Store** – install Pi-hole, Uptime Kuma, Node-RED, Jellyfin and more with one tap (Docker)
- **Pi as NAS** – share folders and USB drives on your home network (Samba)
- **Firewall & Fail2ban** – guided setup that never locks you out
- **GPIO projects** – ready-made templates: button runs command, motion sensor alerts your phone, fan by temperature, status LED
- **"What does this command do?"** – explains terminal commands in plain words and warns about dangerous ones
- **Backups** – to your phone, automatically to a USB drive or NAS, or the whole SD card as an image
- **Remote access** – Tailscale setup in the app
- **Kodi / LibreELEC** – log viewer, cache, backup & restore, settings files

## All features

**Devices & overview**
- Network scan finds Pis on your Wi-Fi
- All Pis at a glance; run a command on several Pis at once
- Password or SSH key (generated in the app), credentials stored encrypted, host key pinning
- Share devices to a second phone via QR code
- Customize the tile menu per device

**Monitoring**
- CPU, temperature, RAM, swap, storage, network, load, uptime
- Background monitoring with notifications (offline, heat, full storage, under-voltage) and alert history
- Home-screen widget
- Messages from the Pi to your phone: `picommand-notify "text"`

**Working on the Pi**
- Full terminal (nano, htop, mc …), keeps running in the background, optional tmux
- File manager with editor (line numbers), bookmarks, trash, upload/download, share from any app to the Pi
- One-tap commands and dashboard
- Processes, services (incl. own autostart services), logs, cron scheduler
- Docker: containers, logs, stats, update to new image versions
- System updates with live log
- USB drives: mount, unmount, mount at boot
- config.txt editor with switches for I²C, SPI, UART, 1-Wire, LEDs
- Web interfaces through an SSH tunnel

**Network**
- Ping, DNS, traceroute, port check, open ports, interfaces, speed test
- Wake-on-LAN

**Hardware**
- GPIO switching and projects, colour-coded pinout
- Camera (camera module or USB webcam)
- Sensors: DS18B20, DHT11/22, BMP180/280, BME280, Sense HAT incl. LED matrix

**Smart home & automation**
- Home Assistant via MQTT discovery
- Tasker / MacroDroid / Automate plugin

**App**
- Built-in help with 40+ guides (English and German)
- App lock (fingerprint/face/PIN), encrypted backup of all devices
- In-app update notice with changelog
- English and German

## Download

Get the APK from [Releases](https://github.com/FireMay/picommand/releases/latest) and install it. The app tells you when a new version is out.

Requires Android 10 or newer.

## Requirements on the Pi

- SSH enabled (`sudo raspi-config` → Interface Options → SSH) – or set up the Pi directly with PiCommand
- For reboot, updates and other admin actions: store the password in the app or use passwordless sudo
- Everything else (Docker, Samba, firewall, sensors …) can be installed from within the app

## Feedback

Found a bug or have an idea? Use **Feedback / report a bug** in the app or open an [issue](https://github.com/FireMay/picommand/issues).

## Security

PiCommand was built with AI assistance. The code is open, runs automated tests before every release and has not been independently audited. How it handles credentials, and how to report a vulnerability: [SECURITY.md](SECURITY.md).

## Translations

UI texts are written in German in the code; translations are JSON files in
[`app/src/main/assets/lang/`](app/src/main/assets/lang/) (`"German text": "translation"`, `{}` = placeholder).
To add a language, copy `en.json`, translate the values and add the language code to `I18n.LANGUAGES`. Pull requests welcome!

## Support

PiCommand is free and stays free. If you like it, you can [buy me a coffee on Ko-fi](https://ko-fi.com/firemay95701). ☕
A ⭐ on GitHub helps too – it makes the app easier to find.

## Building

Every push to `main` builds a signed release APK via GitHub Actions.
Forks without the signing secrets get an APK signed with a debug key.

## License

[GNU GPL v3](LICENSE) · Nils Oldenburg · Nordlogic

Raspberry Pi is a trademark of Raspberry Pi Ltd. PiCommand is an independent project and is not affiliated with or endorsed by Raspberry Pi Ltd.

---

## Deutsch

PiCommand ist eine kostenlose Android-App, mit der du deine Raspberry Pis vom Handy aus steuerst – ohne Werbung, ohne Abo, ohne Tracking, ohne Konto und ohne Cloud. Die App verbindet sich direkt per SSH mit deinem Pi.

**[➜ APK herunterladen](https://github.com/FireMay/picommand/releases/latest/download/PiCommand.apk)** · ab Android 10 · die App meldet neue Versionen selbst

<p align="center">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/01-geraete.png" width="200" alt="Geräte">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/02-menue.png" width="200" alt="Gerätemenü">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/03-monitor.png" width="200" alt="Monitor">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/04-pi-doktor.png" width="200" alt="Pi-Doktor">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/05-firewall.png" width="200" alt="Firewall">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/06-gpio-projekte.png" width="200" alt="GPIO-Projekte">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/07-befehl-erklaert.png" width="200" alt="Befehls-Erklärer">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/08-meldungs-verlauf.png" width="200" alt="Meldungs-Verlauf">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/09-uebersicht.png" width="200" alt="Übersicht">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/10-neuer-pi.png" width="200" alt="Neuen Pi einrichten">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/11-backup.png" width="200" alt="Backup">
  <img src="fastlane/metadata/android/de-DE/images/phoneScreenshots/12-dateien.png" width="200" alt="Dateien">
</p>

### Warum PiCommand?

Ich mochte RaspController, aber nicht die Werbung und das Abo. Also habe ich meine eigene App gebaut: alles an einem Ort, kostenlos, quelloffen – und das bleibt so.

### Das Besondere

- **Desktop** – die normale Oberfläche des Pi auf dem Handy sehen und bedienen, mit Maus, Tastatur und Zoom. Ohne Monitor am Pi, komplett durch SSH und ohne offenen Port (Raspberry Pi OS mit Desktop, ab Bookworm)
- **KI-Zugang (MCP)** – den Pi mit Claude, ChatGPT, Gemini CLI, lokaler KI (LM Studio, Open WebUI) oder Programmier-Tools verbinden und einfach fragen: „Wie geht es meinem Pi?“ – nur lesend, mit geheimem Schlüssel und Protokoll
- **Neuen Pi vom Handy aus einrichten (Beta)** – Raspberry Pi OS per USB-Kartenleser auf die SD-Karte schreiben, WLAN, Benutzer und SSH-Schlüssel sind gleich eingerichtet. Karte rein, Strom an, fertig.
- **Pi-Doktor** – prüft Temperatur, Netzteil, Speicher, abgestürzte Dienste, Updates und Sicherheit und behebt typische Probleme per Knopfdruck
- **App-Store** – Pi-hole, Uptime Kuma, Node-RED, Jellyfin und mehr mit einem Tipp installieren (Docker)
- **Pi als NAS** – Ordner und USB-Laufwerke im Heimnetz freigeben (Samba)
- **Firewall & Fail2ban** – mit Assistent, der dich nie aussperrt
- **GPIO-Projekte** – fertige Vorlagen: Taster startet Befehl, Bewegungsmelder meldet sich aufs Handy, Lüfter nach Temperatur, Status-LED
- **„Was macht dieser Befehl?“** – erklärt Terminal-Befehle in einfachen Worten und warnt vor gefährlichen
- **Backup** – aufs Handy, automatisch auf USB-Laufwerk oder NAS, oder die ganze SD-Karte als Image
- **Fernzugriff** – Tailscale direkt in der App einrichten
- **Kodi / LibreELEC** – Log, Cache, Backup und Wiederherstellung, Einstellungsdateien

### Alle Funktionen

**Geräte & Übersicht:** Netzwerk-Scan, alle Pis auf einen Blick, Befehle auf mehreren Pis gleichzeitig, Passwort oder SSH-Schlüssel (in der App erzeugt), verschlüsselte Zugangsdaten, Host-Schlüssel-Prüfung, Geräte per QR-Code aufs zweite Handy, Kachelmenü anpassbar

**Überwachung:** CPU, Temperatur, RAM, Swap, Speicher, Netzwerk, Last, Laufzeit; Hintergrund-Überwachung mit Benachrichtigungen (offline, Hitze, Speicher voll, Unterspannung) und Meldungs-Verlauf; Widget; Nachrichten vom Pi aufs Handy

**Arbeiten auf dem Pi:** vollwertiges Terminal (läuft im Hintergrund weiter, optional tmux), Dateimanager mit Editor, Lesezeichen und Papierkorb, Teilen auf den Pi, Ein-Klick-Befehle, Prozesse, Dienste (auch eigene Autostart-Dienste), Logs, Cron-Planer, Docker mit Update auf neue Versionen, System-Updates, USB-Laufwerke einbinden, config.txt-Editor, Weboberflächen per SSH-Tunnel

**Netzwerk:** Ping, DNS, Traceroute, Port-Prüfung, offene Ports, Geschwindigkeitstest, Wake-on-LAN

**Hardware:** GPIO und GPIO-Projekte, Pinbelegung, Kamera, Sensoren (DS18B20, DHT11/22, BMP180/280, BME280, Sense HAT mit LED-Matrix)

**Smart Home:** Home Assistant per MQTT, Tasker-/MacroDroid-Plugin

**App:** über 40 Anleitungen eingebaut, App-Sperre, verschlüsselte Sicherung aller Geräte, Update-Hinweis mit Änderungen, Deutsch und Englisch

### Voraussetzungen auf dem Pi

SSH muss aktiv sein – oder du richtest den Pi gleich mit PiCommand ein. Für Neustart, Updates und Admin-Aufgaben das Passwort in der App hinterlegen. Alles Weitere (Docker, Samba, Firewall, Sensoren …) lässt sich direkt aus der App installieren.

### Fehler gefunden oder eine Idee?

In der App unter **Feedback / Fehler melden** oder hier als [Issue](https://github.com/FireMay/picommand/issues).

### Sicherheit

PiCommand ist mit KI-Unterstützung entstanden. Der Code ist offen, wird vor jeder Version automatisch getestet und wurde nicht unabhängig geprüft. Wie die App mit Zugangsdaten umgeht und wie du eine Schwachstelle meldest: [SECURITY.md](SECURITY.md).

### Unterstützen

PiCommand ist kostenlos und bleibt es. Wenn dir die App gefällt, freue ich mich über einen [Kaffee auf Ko-fi](https://ko-fi.com/firemay95701) ☕ – oder einfach über einen ⭐ hier auf GitHub, damit andere die App leichter finden.

Raspberry Pi ist eine Marke von Raspberry Pi Ltd. PiCommand ist ein unabhängiges Projekt ohne Verbindung zu Raspberry Pi Ltd.
