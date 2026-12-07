# Kodi & LibreELEC
## What PiCommand detects
If the Pi runs **LibreELEC** or has **Kodi** installed, PiCommand detects it when you open the device and shows the **Kodi** tile. On LibreELEC, features that don't work there are hidden (e.g. Docker, sensors, Pi updates).

## Logging in to LibreELEC
- User: **root**
- Factory password: **libreelec** – please change it! In the [Terminal](action:terminal):
```
passwd
```
Then enter the new password under Edit connection.

## Enable Kodi control
Library, text input and messages need Kodi's web server:
1. In Kodi: **Settings → Services → Control**
2. Enable **Allow remote control via HTTP**
3. Set a username and password (port usually 8080)
4. Enter them in PiCommand in the [Kodi](action:kodi) tile via the gear icon

Log, thumbnails, backup and settings files work without it.

## Kodi log
On LibreELEC it's at `/storage/.kodi/temp/kodi.log`. In the Kodi tile you can view it, show only errors, search, download or share it – handy for forum questions. Note: the log can contain paths and addresses, so take a quick look before posting.

## Hidden folders
The `.kodi` folder starts with a dot and is therefore hidden. In [Files](action:files) turn on **Show hidden** in the menu – PiCommand remembers this per device. You can save frequent places there as **bookmarks**.

## config.txt on LibreELEC
It's at `/flash/config.txt` and normally read-only. The [config.txt](action:bootconfig) editor makes it writable briefly for saving and protects it again afterwards.
