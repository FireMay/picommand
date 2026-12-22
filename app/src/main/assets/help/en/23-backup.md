# Backup
With [Backup](action:backup) you back up the most important folders of your Pi.

## To the phone
Choose what to back up (user folder, /etc, Docker data, own folders) and tap **Back up now**. The archive (.tar.gz) is saved on the phone. **Restore from phone** puts it back on the Pi.

## Automatically on a schedule
Enter a target folder on a USB drive or a mounted NAS share (see [Drives](action:drives)), choose daily or weekly and how many backups to keep. The Pi then backs up on its own – even when the phone is off.

## Whole SD card as image
Backs up the complete card as .img.gz. You can later write such a file to a new card with **Set up a new Pi** (main menu) or Raspberry Pi Imager – the Pi is then exactly as before.

## Who can read the backups?
Backups of `/etc` also contain password hashes and keys. PiCommand therefore creates them so that only root can read them on the Pi. FAT/exFAT sticks and NAS shares do not offer this protection: keep the stick safe and restrict access to the share.
