# Wake-on-LAN
Wake-on-LAN switches on a powered-off computer with a network signal.

**Important:** the Raspberry Pi itself does **not** support this – a Pi that has been shut down cannot be switched on this way. You need a power switch for that, e.g. a smart plug.

## For PCs, NAS & co.
PiCommand can also manage other Linux devices with SSH. For those:
1. Enable Wake-on-LAN in the device's BIOS/UEFI.
2. Enter the **MAC address** in [Edit connection](action:edit) (on the device: `ip link`).
3. In the device list use ⋮ → **Wake up**.
