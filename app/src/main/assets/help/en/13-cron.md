# Schedules (cron)
With cron the Pi runs commands automatically at fixed times – e.g. a backup every night.

## With PiCommand
1. Open [Schedules](action:cron).
2. **New schedule**: enter the command and choose when it should run.
3. Use ▶ to test the command right away.

## Tips
- Log the output: append `>> /tmp/job.log 2>&1` to the command.
- Always use full paths, e.g. `/usr/bin/python3 /home/pi/script.py`.
- For commands needing admin rights choose **root (sudo)** at the top.
- With [Messages from the Pi](help:14-meldungen) a schedule can notify you, e.g. `picommand-notify "Backup done"`.
