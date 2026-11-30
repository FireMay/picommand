# Connect Home Assistant via MQTT
The Pi registers as its own device in Home Assistant – with temperature, load, storage, updates and more.

## 1. In Home Assistant
1. **Settings → Add-ons → Add-on store → Mosquitto broker**: install and start.
2. **Settings → People → Users**: create a separate user for MQTT (e.g. "mqtt").
3. **Settings → Devices & services**: the **MQTT** integration is usually offered automatically → Add.

## 2. In PiCommand
1. Open [Home Assistant](action:homeassistant).
2. Enter the IP address of Home Assistant, user and password.
3. **Test connection**, then **Set up**.

The device appears under **Settings → Devices & services → MQTT → Devices**.

Tip: if the Pi goes offline, its values become "unavailable" after a while – use that for an alert automation in HA.
