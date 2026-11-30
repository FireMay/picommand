# Troubleshooting
## "Login failed"
- Check user name and password – case matters ("pi" is not "Pi").
- Different keyboard (e.g. on tablets)? Invisible special characters can interfere. The easiest fix is to transfer the device from your phone via **QR code**.

## "Pi not reachable"
- Is the Pi switched on and on the same Wi-Fi as your phone?
- Has the IP changed? **Scan network** and set up a fixed IP if needed.
- Is SSH enabled? (see "Getting started")

## "Host key has changed"
Normal after reinstalling the Pi: reset the key in [Edit connection](action:edit). If you did not reinstall anything, do not connect – another device could be pretending to be your Pi.

## Undervoltage ⚡
The power supply delivers too little power. Consequences: crashes, corrupted SD cards. Use a good power supply (official one: 5 V/3 A, Pi 5: 5 V/5 A) and a short, thick cable.

## Sensor returns no values
Check the wiring, is the interface enabled? Python library installed and the correct Python path entered in the connection settings?
