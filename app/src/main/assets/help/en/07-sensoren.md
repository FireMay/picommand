# Connect sensors
**Warning:** GPIO pins only tolerate **3.3 V**. Power sensors with 3.3 V, not 5 V (unless the module is explicitly made for it). Switch off the Pi while wiring. See [Pinout](action:pinout) for the pin layout.

## DS18B20 (temperature, 1-Wire)
- VDD → pin 1 (3.3 V)
- GND → pin 6
- Data → pin 7 (GPIO 4)
- **4.7 kΩ resistor** between data and 3.3 V (usually already on ready-made modules)
- Enable 1-Wire (see "Enable I²C, SPI, 1-Wire …")

## DHT11 / DHT22 (temperature and humidity)
- VCC → 3.3 V, GND → GND, data → e.g. GPIO 4
- Needs a Python library. On current Raspberry Pi OS preferably in its own environment:
```
python3 -m venv ~/venv
~/venv/bin/pip install adafruit-circuitpython-dht
sudo apt install libgpiod2
```
- Then enter in [Edit connection](action:edit) under "Python for sensors": `/home/USER/venv/bin/python`

## BMP280 / BME280 (pressure, temperature, humidity – I²C)
- VCC → 3.3 V, GND → GND, SDA → pin 3 (GPIO 2), SCL → pin 5 (GPIO 3)
- Enable I²C, the address is usually **0x76** or **0x77** (`i2cdetect -y 1`)
- Library: `~/venv/bin/pip install adafruit-circuitpython-bme280` (or `-bmp280`)

Then add it under [Sensors](action:sensors).
