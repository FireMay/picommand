# Weboberflächen über SSH-Tunnel
Viele Programme auf dem Pi haben eine Weboberfläche: Pi-hole, Portainer, Node-RED, Grafana und andere. PiCommand öffnet sie über einen verschlüsselten SSH-Tunnel – auch wenn der Port im Netzwerk gar nicht freigegeben ist.

## So geht's
1. Öffne [Web-UIs](action:web).
2. **Dienste auf dem Pi suchen** findet laufende Weboberflächen automatisch.
3. Antippen – der Browser öffnet sich mit der Seite.

Der Tunnel bleibt offen, solange er in der Benachrichtigung angezeigt wird. Dort kannst du ihn auch schließen.

## Andere Geräte über den Pi
Als Ziel kannst du auch ein anderes Gerät im Netz des Pi angeben (z. B. 192.168.178.1 für den Router).
