# Set up a camera
## Raspberry Pi camera module
1. Switch off the Pi, insert the ribbon cable (contacts the right way round, close the latch).
2. In [config.txt](action:bootconfig) **Auto-detect camera** must be on (default on current Raspberry Pi OS).
3. Reboot and test in the [Terminal](action:terminal):
```
rpicam-still -o test.jpg
```
(Older systems: `libcamera-still` or `raspistill`.)

## USB webcam
```
sudo apt install fswebcam
```

Then take photos and use the live view under [Camera](action:camera).
