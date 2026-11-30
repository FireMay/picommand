# Update the system
Keep your Pi up to date – this closes security holes.

## With PiCommand
The bar at the top of the device menu shows whether updates are available. Tap it and then **Install all**. The update keeps running on the Pi in the background, even if the connection drops. At the end you see whether a reboot is needed.

## Manually in the terminal
```
sudo apt update
sudo apt full-upgrade
```
If a reboot is recommended:
```
sudo reboot
```

Tip: back up the SD card before big updates.
