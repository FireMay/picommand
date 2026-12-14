# Pi Doctor
The [Pi Doctor](action:doctor) checks your Pi in a few seconds and shows the result as a traffic light:
- **Green** – all good
- **Yellow** – hint, worth a look
- **Red** – problem, please fix

## What is checked
- Power supply (undervoltage) and throttling
- Temperature, disk space, memory and swap
- Crashed services
- SD card read/write errors
- Pending updates and reboot after updates
- Time sync, size of the system journal
- SSH: root login with password

## Repair
Where possible there is a button, e.g. **Clean up**, **Install updates** or **Repair**. PiCommand asks before every repair. Undervoltage or heat cannot be fixed by software – you get tips instead (power supply, cooling).
