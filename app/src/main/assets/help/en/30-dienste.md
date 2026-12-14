# Services, processes & logs
## Services
[Services](action:services) are programs running in the background (e.g. SSH, Docker, Pi-hole). You can start, stop and restart them and choose whether they start at boot.

### Own autostart service
Tap **+** at the top, enter name and command (with full path, e.g. `/usr/bin/python3 /home/pi/script.py`). PiCommand creates the service, starts it right away and on every boot. Optionally it is restarted after a crash and waits for the network.

## Processes
[Processes](action:processes) shows what is running and how much CPU and memory it uses. Hanging programs can be stopped.

## Logs
[Logs](action:logs) shows the system journal – helpful when a service does not start. The [Pi Doctor](action:doctor) also points out crashed services.
