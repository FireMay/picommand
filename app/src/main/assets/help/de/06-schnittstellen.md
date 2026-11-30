# I²C, SPI, 1-Wire und UART aktivieren
Viele Sensoren und Displays brauchen eine dieser Schnittstellen. Standardmäßig sind sie aus.

## Mit PiCommand
1. Öffne [config.txt](action:bootconfig).
2. Den passenden Schalter einschalten:
- **I²C** – z. B. BME280, BMP280, OLED-Displays
- **SPI** – z. B. SPI-Displays, Analog-Digital-Wandler
- **1-Wire** – DS18B20-Temperatursensoren
- **UART** – GPS- oder Zigbee-Module
3. Speichern und den Pi neu starten.

## Prüfen, ob es geklappt hat
Im [Terminal](action:terminal):
```
ls /dev/i2c*          # I²C
ls /dev/spidev*       # SPI
ls /sys/bus/w1/devices # 1-Wire
```
Geräte am I²C-Bus anzeigen (vorher `sudo apt install i2c-tools`):
```
i2cdetect -y 1
```
