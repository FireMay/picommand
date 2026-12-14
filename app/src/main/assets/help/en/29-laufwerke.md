# Drives (USB)
Under [Drives](action:drives) you see all USB sticks, hard drives and SD card partitions.

## Mount
- **Mount** makes a drive available under `/mnt/<name>`
- **Unmount** before unplugging – otherwise data can be lost
- System drives (the SD card with the system) are locked

## Mount at boot
The switch adds the drive permanently (to `/etc/fstab`, a backup is made first). If the drive is missing once, the Pi still boots normally.

Tip: mounted drives are a good target for [Backup](action:backup) or a [network share](action:samba).
