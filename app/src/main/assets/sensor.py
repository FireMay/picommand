import sys, json, time

typ = sys.argv[1]
pin = int(sys.argv[2])
addr = int(sys.argv[3], 16)
out = {}

try:
    if typ in ("DHT11", "DHT22"):
        try:
            import board, adafruit_dht
            cls = adafruit_dht.DHT22 if typ == "DHT22" else adafruit_dht.DHT11
            dev = cls(getattr(board, "D%d" % pin), use_pulseio=False)
            last = None
            for _ in range(6):
                try:
                    t = dev.temperature
                    h = dev.humidity
                    if t is not None:
                        out = {"temperature": t, "humidity": h}
                        break
                except RuntimeError as e:
                    last = str(e)
                time.sleep(2)
            dev.exit()
            if not out:
                out = {"error": "Keine Messung: %s" % (last or "Timeout")}
        except ImportError:
            import Adafruit_DHT
            s = Adafruit_DHT.DHT22 if typ == "DHT22" else Adafruit_DHT.DHT11
            h, t = Adafruit_DHT.read_retry(s, pin)
            out = {"temperature": t, "humidity": h}

    elif typ == "BME280":
        import board
        try:
            from adafruit_bme280 import basic as bme
        except ImportError:
            import adafruit_bme280 as bme
        s = bme.Adafruit_BME280_I2C(board.I2C(), address=addr)
        out = {"temperature": s.temperature, "humidity": s.relative_humidity,
               "pressure": s.pressure, "altitude": s.altitude}

    elif typ == "BMP280":
        import board, adafruit_bmp280
        s = adafruit_bmp280.Adafruit_BMP280_I2C(board.I2C(), address=addr)
        out = {"temperature": s.temperature, "pressure": s.pressure, "altitude": s.altitude}

    elif typ == "BMP180":
        try:
            import Adafruit_BMP.BMP085 as BMP085
            s = BMP085.BMP085()
            out = {"temperature": s.read_temperature(), "pressure": s.read_pressure() / 100.0,
                   "altitude": s.read_altitude()}
        except ImportError:
            import bmp180
            s = bmp180.BMP180()
            out = {"temperature": s.temperature, "pressure": s.pressure / 100.0, "altitude": s.altitude}

    elif typ == "SENSE_HAT":
        from sense_hat import SenseHat
        s = SenseHat()
        out = {"temperature": s.get_temperature(), "humidity": s.get_humidity(),
               "pressure": s.get_pressure()}
    else:
        out = {"error": "Unbekannter Sensortyp %s" % typ}

except ImportError as e:
    out = {"error": "Python-Bibliothek fehlt: %s" % getattr(e, "name", e), "missing": True}
except Exception as e:
    out = {"error": str(e)}

print(json.dumps(out))
