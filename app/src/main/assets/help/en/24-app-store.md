# App store
In the [app store](action:appstore) you install popular programs with one tap, e.g. Pi-hole, Home Assistant, Mosquitto, Zigbee2MQTT, Node-RED, Jellyfin or Nextcloud.

## How it works
- All programs run as **Docker containers**. If Docker is missing, PiCommand offers to install it.
- Installed to `/opt/picommand-apps/<name>`. Programs start automatically after a reboot.
- The web interface then also appears under [Web UIs](action:web) – that works on the go as well.
- Used ports are checked first (e.g. Pi-hole and AdGuard both need port 53).

## Update and remove
Get new versions via [Docker](action:docker) → "Check for new versions". **Remove** stops the program; optionally the data is deleted too.
