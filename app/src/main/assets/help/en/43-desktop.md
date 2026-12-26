# Desktop on your phone
With [Desktop](action:desktop) you see the normal graphical interface of your Pi on your phone and control it with mouse and keyboard. The Pi does not need a monitor.

## Requirements
- **Raspberry Pi OS with desktop**, version 12 (Bookworm) or later. It does not work with Raspberry Pi OS Lite or LibreELEC.
- The desktop runs as the same user PiCommand is connected with.

## Controls
- **Move your finger** – move the mouse pointer, like on a touchpad
- **Tap** – left click, tap twice for a double click
- **Long press and release** or **tap with two fingers** – right click
- **Long press and drag** – move windows or select text
- **Two fingers up or down** – scroll
- **Pinch** – zoom in and out. When zoomed in, the picture moves along with the mouse
- **Tap with three fingers** – show or hide the keyboard

In full screen, the buttons are behind the small arrow on the left edge.

In the menu at the top right you can switch to **Tap directly**. Then you click exactly where your finger is.

## Copying text
- **Type text from the phone** – types the phone's clipboard on the Pi
- **Get copied text from the Pi** – puts the text last copied on the Pi into the phone's clipboard

## Good to know
- On a Pi with little memory (for example Pi Zero 2 W) better not open a browser.
- Desktop mode is too slow for videos and games. Sound is not transmitted.
- Without a monitor on the Pi you can **fit the resolution to the phone** in the menu. PiCommand restores the old one when you close the desktop.

## Security
Picture and input go entirely through the encrypted SSH connection. PiCommand does not open a network port for it. As soon as you close the desktop, the transmission on the Pi ends too.
