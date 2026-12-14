# Docker auf dem Pi
## Was ist Docker?
Docker startet Programme als fertige **Container**. Jeder Container bringt alles mit, was das Programm braucht. Du musst nichts einzeln einrichten, und die Programme kommen sich nicht in die Quere.

Beliebt auf dem Pi sind zum Beispiel Pi-hole, Home Assistant, Nextcloud, Zigbee2MQTT, Node-RED oder Jellyfin.

## Welcher Pi eignet sich?
- **Pi 4 und Pi 5:** sehr gut geeignet
- **Pi 3 und Pi Zero 2 W:** geht, aber nur mit wenigen, kleinen Containern
- **Pi Zero (erste Generation) und Pi 1:** nicht geeignet, Docker unterstützt diese Prozessoren nicht mehr offiziell

Am besten nutzt du ein 64-Bit-Raspberry-Pi-OS.

## Installieren
Am einfachsten öffnest du [Docker](action:docker) und tippst auf **Docker installieren**. PiCommand führt dann das offizielle Installationsskript aus und fügt deinen Benutzer der Gruppe „docker“ hinzu.

Von Hand im [Terminal](action:terminal):
```
curl -fsSL https://get.docker.com | sh
sudo usermod -aG docker $USER
```
Danach den Pi einmal neu starten.

## Erster Test
```
docker run --rm hello-world
```
Erscheint „Hello from Docker!“, ist alles bereit.

## Container mit Docker Compose
Die meisten Anleitungen nutzen eine Datei `docker-compose.yml`. Lege dafür einen Ordner an, speichere die Datei dort (z. B. mit [Dateien](action:files)) und starte im Terminal:
```
docker compose up -d
```
Danach siehst du den Container in PiCommand unter [Docker](action:docker).

## Neue Versionen
In [Docker](action:docker) prüft **Auf neue Versionen prüfen**, ob es für deine Container neuere Images gibt. Die laufenden Container bleiben dabei unverändert. Danach siehst du, welche Container veraltet sind, und kannst sie mit **Jetzt aktualisieren** auf die neue Version umstellen – auch Container aus Docker Compose. Einstellungen und Daten in eingebundenen Ordnern bleiben erhalten.

Fertige Programme wie Pi-hole oder Uptime Kuma lassen sich übrigens noch einfacher über den [App-Store](action:appstore) installieren.
