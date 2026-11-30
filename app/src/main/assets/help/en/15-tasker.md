# Control with Tasker
With Tasker (or MacroDroid, Automate …) PiCommand can run actions automatically – e.g. switch a GPIO when you get home or shut down the Pi at night.

## Set up
1. In PiCommand turn on **Settings → External control**.
2. In Tasker: new task → **+** → **Plugin → PiCommand**.
3. Choose device and action, save.

## Actions
- Run a saved command
- Run a custom command (Tasker variables like %DATE work)
- Switch a GPIO on/off
- Reboot, shut down, Wake-on-LAN
- Read status

## Use the result
After the action these variables are available in Tasker:
- **%pc_output** – output of the command
- **%pc_exit** – exit code (0 = OK)
- **%pc_temp**, **%pc_cpu**, **%pc_mem**, **%pc_disk** – for "Read status"

Security: only actions created in PiCommand itself are executed. If you turn external control off, none of them work any more.
