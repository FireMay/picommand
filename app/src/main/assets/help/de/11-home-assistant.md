# Home Assistant per MQTT anbinden
Der Pi meldet sich als eigenes Gerät in Home Assistant – mit Temperatur, Auslastung, Speicher, Updates und mehr.

## 1. In Home Assistant
1. **Einstellungen → Add-ons → Add-on-Store → Mosquitto broker** installieren und starten.
2. **Einstellungen → Personen → Benutzer** einen eigenen Benutzer für MQTT anlegen (z. B. „mqtt“).
3. **Einstellungen → Geräte & Dienste**: Die **MQTT**-Integration wird meist automatisch angeboten → Hinzufügen.

## 2. In PiCommand
1. Öffne [Home Assistant](action:homeassistant).
2. IP-Adresse von Home Assistant, Benutzer und Passwort eintragen.
3. **Verbindung testen**, dann **Einrichten**.

Das Gerät erscheint unter **Einstellungen → Geräte & Dienste → MQTT → Geräte**.

Tipp: Geht der Pi offline, werden die Werte nach einiger Zeit „nicht verfügbar“ – damit kannst du in HA eine Warn-Automation bauen.
