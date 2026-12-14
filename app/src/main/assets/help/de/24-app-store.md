# App-Store
Im [App-Store](action:appstore) installierst du beliebte Programme mit einem Tipp, z. B. Pi-hole, Home Assistant, Mosquitto, Zigbee2MQTT, Node-RED, Jellyfin oder Nextcloud.

## So funktioniert es
- Alle Programme laufen als **Docker-Container**. Fehlt Docker, bietet PiCommand die Installation an.
- Installiert wird nach `/opt/picommand-apps/<name>`. Die Programme starten nach einem Neustart automatisch.
- Die Weboberfläche erscheint danach auch unter [Web-UIs](action:web) – das klappt auch unterwegs.
- Belegte Ports werden vorher geprüft (z. B. Pi-hole und AdGuard brauchen beide Port 53).

## Aktualisieren und Entfernen
Neue Versionen holst du über [Docker](action:docker) → „Auf neue Versionen prüfen“. **Entfernen** stoppt das Programm; auf Wunsch werden auch die Daten gelöscht.
