# Getting started: prepare your Pi
PiCommand connects to your Pi via **SSH**. SSH must be enabled on the Pi.

No Pi yet? Have a look at the app in [demo mode](help:44-demo) first.

## New Pi (SD card not written yet)
Without a computer it works [right on your phone](help:26-neuer-pi). With a computer:
1. Install **Raspberry Pi Imager** on your computer.
2. Choose model, operating system (Raspberry Pi OS) and SD card.
3. When asked about settings, tap **Edit settings**:
- Set user name and password
- Enter your Wi-Fi (if no cable)
- **Services** tab: **Enable SSH** (with password)
4. Write, put the card into the Pi, power on, wait 1–2 minutes.

## Pi already running
With screen and keyboard on the Pi:
```
sudo raspi-config
```
Choose **Interface Options → SSH → Yes**.

## Add it to PiCommand
- Tap **Scan network** in the device list. Pis are highlighted.
- Or tap **Add Raspberry Pi**, then **My Pi is already running** and enter IP address, user and password.
- **Test connection** checks right away whether everything is correct.
