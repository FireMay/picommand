# Find the Pi's IP address
## With PiCommand
Tap **Scan network** in the device list. The app finds all SSH devices on your Wi-Fi and highlights Raspberry Pis.

## In your router
Most routers list connected devices on their web page (often under "Home network" or "DHCP clients"). The Pi usually appears as "raspberrypi".

## On the Pi itself
```
hostname -I
```
The first number is the IP address, e.g. 192.168.1.50.

## Host name instead of IP
You can often enter the name instead, e.g. **raspberrypi.local**. This does not work on every phone, though. A fixed IP is more reliable (see "Fixed IP address").
