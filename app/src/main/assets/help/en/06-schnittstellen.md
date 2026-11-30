# Enable I²C, SPI, 1-Wire and UART
Many sensors and displays need one of these interfaces. They are off by default.

## With PiCommand
1. Open [config.txt](action:bootconfig).
2. Turn on the matching switch:
- **I²C** – e.g. BME280, BMP280, OLED displays
- **SPI** – e.g. SPI displays, analog-to-digital converters
- **1-Wire** – DS18B20 temperature sensors
- **UART** – GPS or Zigbee modules
3. Save and reboot the Pi.

## Check that it worked
In the [Terminal](action:terminal):
```
ls /dev/i2c*          # I²C
ls /dev/spidev*       # SPI
ls /sys/bus/w1/devices # 1-Wire
```
Show devices on the I²C bus (first `sudo apt install i2c-tools`):
```
i2cdetect -y 1
```
