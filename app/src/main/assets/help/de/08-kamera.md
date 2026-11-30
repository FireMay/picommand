# Kamera einrichten
## Raspberry-Pi-Kameramodul
1. Pi ausschalten, Flachbandkabel einstecken (Kontakte richtig herum, Lasche schließen).
2. In [config.txt](action:bootconfig) muss **Kamera automatisch erkennen** an sein (Standard bei neuem Raspberry Pi OS).
3. Neu starten und im [Terminal](action:terminal) testen:
```
rpicam-still -o test.jpg
```
(Ältere Systeme: `libcamera-still` oder `raspistill`.)

## USB-Webcam
```
sudo apt install fswebcam
```

Danach Bilder und Livebild unter [Kamera](action:camera).
