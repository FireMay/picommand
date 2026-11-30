# Die IP-Adresse des Pi finden
## Mit PiCommand
Tippe in der Geräteliste auf **Netzwerk scannen**. Die App findet alle Geräte mit SSH im WLAN und markiert Raspberry Pis.

## Im Router
Bei der FRITZ!Box: **fritz.box** im Browser öffnen → **Heimnetz → Netzwerk**. Dort steht der Pi meist als „raspberrypi“.

## Am Pi selbst
```
hostname -I
```
Die erste Zahl ist die IP-Adresse, z. B. 192.168.178.50.

## Gerätename statt IP
Statt der IP kannst du oft auch den Namen eingeben, z. B. **raspberrypi.local**. Das funktioniert aber nicht auf jedem Handy. Eine feste IP ist zuverlässiger (siehe „Feste IP-Adresse“).
