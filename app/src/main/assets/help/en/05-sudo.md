# sudo and the password
Some actions need administrator rights, e.g. reboot, updates, starting services or editing config.txt. PiCommand uses **sudo** for this.

- On Raspberry Pi OS the first user can usually use sudo **without a password**.
- If not, enter the password in [Edit connection](action:edit). PiCommand passes it automatically.
- The password is stored encrypted on your phone. If a phone cannot do that, PiCommand does not store it at all and tells you.
- On the Pi it appears neither in the process list nor in the sudo log.

## Error "sudo: a password is required"
The password is missing or wrong. Check it in the connection settings.
