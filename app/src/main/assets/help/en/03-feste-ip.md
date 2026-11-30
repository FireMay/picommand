# Set up a fixed IP address
So the Pi is always reachable at the same address, give it a fixed IP.

## Recommended: reserve it in your router
This is the easiest and safest way because nothing is changed on the Pi. Look for "DHCP reservation" or "always assign the same IP" in your router's settings and select the Pi.

## Alternative on the Pi (Raspberry Pi OS Bookworm)
```
sudo nmtui
```
**Edit a connection** → your connection → set IPv4 to **Manual** → enter address, gateway (router IP) and DNS.

Careful: one typo and the Pi is no longer reachable. The router solution is therefore better.
