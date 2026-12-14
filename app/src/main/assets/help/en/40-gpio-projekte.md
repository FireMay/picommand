# GPIO projects
In [GPIO](action:gpio), the tool icon at the top opens ready-made templates:
- **Button runs a command** – e.g. shut down the Pi with a button
- **Motion sensor reports** – message to the phone (via [Messages](action:notify)) or own command
- **Fan by temperature** – via transistor or relay, switching off 5 °C lower
- **Status LED** – lights up while the Pi is running
- **LED test** – blinks 5 times to check the wiring

PiCommand shows for each template which pins to use and sets it up as a service – it keeps running after a reboot. Remove them under **Set up**.

Important: never connect motors or fans directly to a GPIO pin – always via transistor or relay. The [pinout](action:pinout) helps with wiring.
