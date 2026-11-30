# Web interfaces via SSH tunnel
Many programs on the Pi have a web interface: Pi-hole, Portainer, Node-RED, Grafana and others. PiCommand opens them through an encrypted SSH tunnel – even if the port is not exposed on the network.

## How to
1. Open [Web UIs](action:web).
2. **Search services on the Pi** finds running web interfaces automatically.
3. Tap one – your browser opens the page.

The tunnel stays open as long as it is shown in the notification. You can close it there as well.

## Other devices through the Pi
You can also enter another device on the Pi's network as the target (e.g. 192.168.1.1 for the router).
