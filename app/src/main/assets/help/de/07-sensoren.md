# Sensoren anschließen
**Achtung:** Die GPIO-Pins vertragen nur **3,3 V**. Sensoren mit 3,3 V versorgen, nicht mit 5 V (außer das Modul ist ausdrücklich dafür gebaut). Den Pi beim Verkabeln ausschalten. Die Pinbelegung findest du unter [Pinout](action:pinout).

## DS18B20 (Temperatur, 1-Wire)
- VDD → Pin 1 (3,3 V)
- GND → Pin 6
- Daten → Pin 7 (GPIO 4)
- **4,7-kΩ-Widerstand** zwischen Daten und 3,3 V (bei fertigen Modulen meist schon drauf)
- 1-Wire aktivieren (siehe „I²C, SPI, 1-Wire …“)

## DHT11 / DHT22 (Temperatur und Luftfeuchte)
- VCC → 3,3 V, GND → GND, Daten → z. B. GPIO 4
- Benötigt eine Python-Bibliothek. Bei neuem Raspberry Pi OS am besten in einer eigenen Umgebung:
```
python3 -m venv ~/venv
~/venv/bin/pip install adafruit-circuitpython-dht
sudo apt install libgpiod2
```
- Dann in [Verbindung bearbeiten](action:edit) bei „Python für Sensoren“ eintragen: `/home/BENUTZER/venv/bin/python`

## BMP280 / BME280 (Luftdruck, Temperatur, Feuchte – I²C)
- VCC → 3,3 V, GND → GND, SDA → Pin 3 (GPIO 2), SCL → Pin 5 (GPIO 3)
- I²C aktivieren, Adresse ist meist **0x76** oder **0x77** (`i2cdetect -y 1`)
- Bibliothek: `~/venv/bin/pip install adafruit-circuitpython-bme280` (bzw. `-bmp280`)

Danach unter [Sensoren](action:sensors) hinzufügen.
