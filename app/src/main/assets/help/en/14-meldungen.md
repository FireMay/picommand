# Messages from the Pi
Your Pi can send messages to your phone itself – from your own scripts, schedules or at boot. PiCommand uses the free service **ntfy** for this.

## Set up
1. Open [Messages](action:notify) and tap **Set up**.
2. PiCommand installs the command `picommand-notify` on the Pi.
3. **Send test message** – it arrives with the next check.

## Usage
In your own scripts or [schedules](action:cron):
```
picommand-notify "Backup done"
picommand-notify "Pump running dry!" "Garden" 5
```
Second value = title, third = priority (1–5).

## Instant instead of delayed
PiCommand fetches messages when you open it and during the background check (up to 15 minutes delay). For **instant** messages also install the **ntfy** app and tap **Subscribe in ntfy**.

Note: anyone who knows the topic (the name) can read the messages. PiCommand therefore creates a long random name – don't share it.
