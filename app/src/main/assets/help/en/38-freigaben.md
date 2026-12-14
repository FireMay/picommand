# Pi as NAS (shares)
With [Shares](action:samba) a folder or USB drive becomes visible on your home network – on PC, Mac, phone or TV like a network drive.

## Setup
1. **Install Samba** (once)
2. **Set password** – you use it to log in when connecting (user name = your Pi user)
3. Tap **+** at the top, choose name and folder, e.g. a [drive](action:drives) under /mnt

## Connect
- **Windows:** enter `\\pi-address\Name` in Explorer
- **Mac:** Finder → Go → Connect to Server → `smb://pi-address/Name`
- **Android:** a file manager with network access → SMB

PiCommand shows the exact addresses for each share. Removing a share keeps the files.
